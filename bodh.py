"""BODH: bounded, cost-aware streaming orchestration. No arbitrary endpoints or model tools."""
import asyncio
import json
import os
import re
from dataclasses import dataclass, field
from decimal import Decimal, InvalidOperation
from typing import Literal

import httpx
import rag
from pydantic import BaseModel, Field, SecretStr

Provider = Literal["openrouter", "groq", "gemini"]
ROUTES = {
    "openrouter": "https://openrouter.ai/api/v1",
    "groq": "https://api.groq.com/openai/v1",
    "gemini": "https://generativelanguage.googleapis.com/v1beta/openai",
}
ALLOWED = {
    "openrouter": ("openrouter/free",),
    "groq": ("openai/gpt-oss-20b", "openai/gpt-oss-120b"),
    "gemini": ("gemini-3.1-flash-lite", "gemini-3.5-flash-lite"),
}
MAX_BYTES = 1000000
MAX_TEXT = 24000
MAX_ATTEMPTS = 3


class Credentials(BaseModel):
    openrouter: SecretStr = SecretStr("")
    groq: SecretStr = SecretStr("")
    gemini: SecretStr = SecretStr("")
    groq_free: bool = False
    gemini_free: bool = False


class Routing(BaseModel):
    provider: Literal["auto", "openrouter", "groq", "gemini"] = "auto"
    fallback: bool = True
    groq_model: Literal["auto", "openai/gpt-oss-20b", "openai/gpt-oss-120b"] = "auto"
    gemini_model: Literal["auto", "gemini-3.1-flash-lite", "gemini-3.5-flash-lite"] = "auto"


class Options(BaseModel):
    credentials: Credentials = Field(default_factory=Credentials)
    routing: Routing = Field(default_factory=Routing)


@dataclass(frozen=True)
class Route:
    provider: str
    model: str
    key: str = field(repr=False)


class Failure(Exception):
    def __init__(self, code, message, retry=True):
        super().__init__(message)
        self.code = code
        self.retry = retry


def valid_key(provider, value):
    patterns = {
        "openrouter": r"sk-or-v1-[0-9a-fA-F]{64}",
        "groq": r"gsk_[A-Za-z0-9_-]{20,200}",
        "gemini": r"AIza[A-Za-z0-9_-]{20,100}",
    }
    return isinstance(value, str) and bool(re.fullmatch(patterns[provider], value))


def configured(options, server_openrouter=""):
    """Direct providers are opt-in; their account tier cannot be checked by this app."""
    creds = options.credentials
    values = {}
    for name in ROUTES:
        supplied = getattr(creds, name).get_secret_value().strip()
        if supplied:
            permitted = name == "openrouter" or getattr(creds, name + "_free")
            key = supplied
        else:
            permitted = name == "openrouter" or os.getenv("SAARTHI_" + name.upper() + "_FREE_ACCOUNT") == "1"
            key = server_openrouter if name == "openrouter" else os.getenv(name.upper() + "_API_KEY", "").strip()
        if permitted and valid_key(name, key):
            values[name] = key
    return values


def intent(message, requested="Chat"):
    if requested != "Chat":
        return requested
    text = message
    if text.startswith("Response preference: ") and "\n\n" in text:
        text = text.split("\n\n", 1)[1]
    # Explicit or strongly signaled requests only. Don't send general prompts to reference search.
    text = text.strip().lower()
    if re.match(r"^(?:/research\b|research\b|find sources\b|find references\b)", text):
        return "Research"
    if re.match(r"^(?:/code\b|(?:write|debug|fix|review|explain|generate)\s+(?:a\s+|the\s+|this\s+)?(?:python|javascript|typescript|sql|code|program|script)\b)", text):
        return "Code"
    if re.match(r"^(?:/plan\b|(?:create|make|build|draft)\s+(?:a\s+|an\s+)?(?:plan|roadmap|schedule|checklist)\b)", text):
        return "Planning"
    return "Chat"


def candidates(options, mode, server_openrouter=""):
    keys = configured(options, server_openrouter)
    pref = options.routing
    order = ["groq", "openrouter", "gemini"] if mode == "Chat" else ["openrouter", "groq", "gemini"]
    if pref.provider != "auto":
        order = [pref.provider] + [x for x in order if x != pref.provider] if pref.fallback else [pref.provider]
    elif not pref.fallback:
        order = [x for x in order if x in keys][:1]
    models = {
        "openrouter": "openrouter/free",
        "groq": pref.groq_model if pref.groq_model != "auto" else ("openai/gpt-oss-20b" if mode == "Chat" else "openai/gpt-oss-120b"),
        "gemini": pref.gemini_model if pref.gemini_model != "auto" else "gemini-3.1-flash-lite",
    }
    return [Route(p, models[p], keys[p]) for p in order if p in keys][:MAX_ATTEMPTS]


def request_for(route, base):
    if route.model not in ALLOWED[route.provider]:
        raise Failure("policy", "Model is outside the allowed free-route policy.", False)
    data = {"model": route.model, "messages": base["messages"], "max_tokens": 1500, "stream": True}
    if route.provider == "openrouter":
        data.update(provider={"max_price": {"prompt": 0, "completion": 0}, "allow_fallbacks": True},
                    stream_options={"include_usage": True}, usage={"include": True})
    return data


def check_cost(data, provider):
    if provider != "openrouter":
        return
    usage = data.get("usage")
    if isinstance(usage, dict) and usage.get("cost") is not None:
        try:
            value = Decimal(str(usage["cost"]))
        except (InvalidOperation, ValueError, TypeError):
            raise Failure("policy", "Invalid cost metadata.", False)
        if not value.is_finite() or value != 0:
            raise Failure("policy", "Response rejected by zero-price policy.", False)


def status_failure(code):
    if code == 429:
        return Failure("quota", "Provider free quota or rate limit reached.")
    if code in (401, 403):
        return Failure("credential", "Provider rejected the credentials or model access.")
    if code == 402:
        return Failure("billing", "Provider requires credits or billing; route skipped.")
    if code == 404:
        return Failure("model", "Selected model is unavailable.")
    return Failure("upstream", "Provider request failed.")


async def events(response):
    """Bounded SSE decoder; ignores comments and handles split UTF-8 and frames."""
    buffer = b""
    size = 0
    async for chunk in response.aiter_bytes():
        size += len(chunk)
        if size > MAX_BYTES:
            raise Failure("limit", "Provider response exceeded the size limit.")
        buffer += chunk
        while b"\n" in buffer:
            line, buffer = buffer.split(b"\n", 1)
            line = line.rstrip(b"\r")
            if not line.startswith(b"data:"):
                continue
            raw = line[5:].strip()
            if raw == b"[DONE]":
                yield None
                return
            try:
                data = json.loads(raw)
            except (ValueError, UnicodeError):
                raise Failure("protocol", "Provider sent an invalid stream.")
            if not isinstance(data, dict):
                raise Failure("protocol", "Provider sent an invalid stream.")
            yield data
    if buffer.strip():
        raise Failure("incomplete", "Provider stream ended mid-frame.")


async def tokens(client, route, base):
    body = request_for(route, base)
    url = ROUTES[route.provider] + "/chat/completions"
    async with client.stream("POST", url, json=body, headers={"Authorization": "Bearer " + route.key, "Accept": "text/event-stream"}) as response:
        if not response.is_success:
            raise status_failure(response.status_code)
        finished = False
        done = False
        model = route.model
        count = 0
        for_chunk_cost = False
        async for data in events(response):
            if data is None:
                done = True
                break
            if data.get("error"):
                raise Failure("upstream", "Provider returned a stream error.")
            check_cost(data, route.provider)
            if isinstance(data.get("usage"), dict) and data["usage"].get("cost") is not None:
                for_chunk_cost = True
            if isinstance(data.get("model"), str):
                model = data["model"][:140]
            choices = data.get("choices", [])
            if not isinstance(choices, list):
                raise Failure("protocol", "Invalid provider choices.")
            if not choices:
                continue
            choice = choices[0]
            if not isinstance(choice, dict):
                raise Failure("protocol", "Invalid provider choice.")
            delta = choice.get("delta") or {}
            if not isinstance(delta, dict) or delta.get("tool_calls") or delta.get("function_call"):
                raise Failure("policy", "Unapproved model tool request blocked.", False)
            part = delta.get("content")
            if part is not None and not isinstance(part, str):
                raise Failure("protocol", "Unsupported model output.")
            if part:
                count += len(part)
                if count > MAX_TEXT:
                    raise Failure("limit", "Response exceeded the text limit.", False)
                yield {"type": "delta", "text": part}
            reason = choice.get("finish_reason")
            if reason:
                if reason != "stop":
                    raise Failure("incomplete" if reason == "length" else "upstream", "Model did not finish the response.", False)
                finished = True
        if not finished or not done or count == 0:
            raise Failure("incomplete", "Provider did not deliver a complete response.")
        yield {"type": "complete", "model": model, "cost_reported": for_chunk_cost}


async def stream(payload, server_openrouter, request_body, lookup_sources, wisdom, transport=None):
    action = wisdom.route(payload.message)
    mode = intent(payload.message, payload.mode)
    yield {"type": "plan", "intent": "Wisdom" if action else mode,
           "steps": ["Retrieve cited evidence", "Validate returned evidence"] if action else
           (["Retrieve public references", "Generate answer", "Validate stream"] if mode == "Research" else ["Select model", "Generate answer", "Validate stream"])}
    if action:
        try:
            async with asyncio.timeout(16):
                result = await wisdom.retrieve(*action)
            if not isinstance(result.get("reply"), str) or not result["reply"].strip():
                raise ValueError("empty wisdom evidence")
            yield {"type": "done", **result, "provider": "visvarupa", "model": "read-only MCP", "intent": "Wisdom"}
        except (TimeoutError, httpx.HTTPError, ValueError, TypeError, AttributeError, wisdom.WisdomError):
            yield {"type": "error", "code": "wisdom", "detail": "Viśvarūpa could not return verified evidence. Try again."}
        return
    routes = candidates(payload, mode, server_openrouter)
    if not routes:
        yield {"type": "error", "code": "setup", "detail": "No eligible AI provider. Open Settings to configure a free route."}
        return
    sources = []
    if mode == "Research":
        try:
            # Only explicit research requests are sent to the public reference service.
            query = payload.message.split("\n\n", 1)[-1] if payload.message.startswith("Response preference: ") else payload.message
            sources = await lookup_sources(query[:180])
        except (TimeoutError, httpx.HTTPError, ValueError, TypeError, AttributeError):
            pass
    if getattr(payload,"rag",[]):
        yield {"type":"retrieval","count":len(payload.rag)}
    base = request_body(payload.model_copy(update={"mode": mode}), sources)
    last = None
    try:
        async with asyncio.timeout(40), httpx.AsyncClient(timeout=httpx.Timeout(12, connect=5), follow_redirects=False, transport=transport) as client:
            for route in routes:
                yield {"type": "attempt", "provider": route.provider, "model": route.model}
                parts = []
                complete = None
                try:
                    async with asyncio.timeout(20):
                        async for event in tokens(client, route, base):
                            if event["type"] == "delta":
                                parts.append(event["text"])
                                yield event
                            else:
                                complete = event
                    answer = "".join(parts)
                    if not answer.strip() or not complete:
                        raise Failure("incomplete", "Empty or incomplete response.")
                    yield {"type": "done", "reply": answer, "provider": route.provider,
                           "model": complete["model"], "intent": mode, "sources": sources,
                           "cost_policy": "zero-price-route" if route.provider == "openrouter" else "user-confirmed-free-account",
                           "cost_reported": complete["cost_reported"],
                           "rag": rag.evidence(getattr(payload,"rag",[]),answer)}
                    return
                except Failure as exc:
                    last = exc
                except (TimeoutError, httpx.HTTPError, ValueError, TypeError, AttributeError):
                    last = Failure("network", "Provider connection interrupted.")
                # Never splice partial output from multiple models; no retry on policy failures.
                if parts or not last.retry:
                    break
                yield {"type": "route_failed", "provider": route.provider, "code": last.code}
    except TimeoutError:
        last = Failure("timeout", "AI request exceeded its total time budget.")
    yield {"type": "error", "code": last.code if last else "unavailable",
           "detail": str(last) if last else "All eligible AI routes are unavailable."}


async def discover(options, server_openrouter="", transport=None):
    keys = configured(options, server_openrouter)
    async with httpx.AsyncClient(timeout=6, follow_redirects=False, transport=transport) as client:
        async def probe(name):
            if name not in keys:
                return {"provider": name, "state": "not_configured", "models": []}
            try:
                async with asyncio.timeout(8), client.stream("GET", ROUTES[name] + "/models", headers={"Authorization": "Bearer " + keys[name]}) as response:
                    if not response.is_success:
                        e = status_failure(response.status_code)
                        return {"provider": name, "state": e.code, "models": []}
                    parts, size = [], 0
                    async for chunk in response.aiter_bytes():
                        size += len(chunk)
                        if size > MAX_BYTES * 4:
                            raise ValueError("too large")
                        parts.append(chunk)
                data = json.loads(b"".join(parts))
                entries = data.get("data", [])
                models = sorted({x.get("id") for x in entries if isinstance(x, dict) and x.get("id") in ALLOWED[name]})
                if name == "openrouter" and "openrouter/free" not in models:
                    # The special router is not guaranteed to appear in model lists.
                    return {"provider": name, "state": "catalog_reachable", "models": [], "note": "Free router inference not verified"}
                return {"provider": name, "state": "catalog_reachable" if models else "no_eligible_models", "models": models}
            except (TimeoutError, httpx.HTTPError, ValueError, TypeError, AttributeError):
                return {"provider": name, "state": "unavailable", "models": []}
        return await asyncio.gather(*(probe(p) for p in ROUTES))
