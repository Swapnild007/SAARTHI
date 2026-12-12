"""SAARTHI: fresh, database-independent, free-model conversational MVP."""
import os
import json
import asyncio
import time
import re
from collections import deque
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Literal
import httpx
from fastapi import FastAPI, Request
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field
from fastapi.exceptions import RequestValidationError

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
ROOT = Path(__file__).resolve().parent
app.mount("/assets", StaticFiles(directory=ROOT / "assets"), name="assets")
ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
hits = deque()

def provider_key():
    # Reuse the existing server-only free-route setting. Never return it.
    scope = os.getenv("VERCEL_ENV") or os.getenv("SAARTHI_ENV") or "local"
    if scope not in {"local", "preview", "production", "staging"}:
        return ""
    raw = os.getenv("OPENROUTER_API_KEY", "").strip()
    if not raw:
        raw = os.getenv(f"SAARTHI_{scope.upper()}_LLM_ROUTES_JSON", "").strip()
    if re.fullmatch(r"sk-or-v1-[a-fA-F0-9]{64}", raw):
        return raw
    try:
        value = json.loads(raw)
        if isinstance(value, list):
            value = value[0] if len(value) == 1 else None
        if isinstance(value, dict) and value.get("url", "").rstrip("/") == "https://openrouter.ai/api/v1":
            key = value.get("key", "")
            if isinstance(key, str) and re.fullmatch(r"sk-or-v1-[a-fA-F0-9]{64}", key):
                return key
    except (ValueError, TypeError, AttributeError):
        pass
    return ""

def fail(status, detail):
    return JSONResponse({"ok": False, "detail": detail}, status_code=status, headers={"Cache-Control": "no-store"})

@app.middleware("http")
async def safeguards(request: Request, call_next):
    if request.url.path == "/api/chat" and request.method == "POST":
        origin = request.headers.get("origin")
        if origin and origin != str(request.base_url).rstrip("/"):
            return fail(403, "Request origin not allowed.")
        if request.headers.get("content-type", "").split(";")[0] != "application/json":
            return fail(415, "JSON required.")
        now = time.monotonic()
        while hits and hits[0] <= now - 60:
            hits.popleft()
        if len(hits) >= 12:
            return fail(429, "Free chat is busy. Try again in a minute.")
        hits.append(now)
        chunks, size = [], 0
        try:
            async with asyncio.timeout(3):
                async for chunk in request.stream():
                    size += len(chunk)
                    if size > 125000:
                        return fail(413, "Message or context is too large.")
                    chunks.append(chunk)
        except (TimeoutError, RuntimeError):
            return fail(408, "Request interrupted.")
        request._body = b"".join(chunks)
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Content-Security-Policy"] = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'"
    if request.url.path.startswith("/api/"):
        response.headers["Cache-Control"] = "no-store"
    return response

@app.exception_handler(RequestValidationError)
async def validation(request, exc):
    return fail(422, "Check the message and try again.")

@app.get("/")
def home():
    return FileResponse(ROOT / "index.html")

@app.get("/api/health")
def health():
    return {"ok": True, "configured": bool(provider_key()), "service": "saarthi-krishna", "commit": os.getenv("VERCEL_GIT_COMMIT_SHA"), "free_only": True, "database_required": False}

class Message(BaseModel):
    role: Literal["user", "assistant"]
    content: str = Field(min_length=1, max_length=3500)

class Chat(BaseModel):
    message: str = Field(min_length=1, max_length=10000)
    mode: Literal["Chat", "Research", "Planning", "Code"] = "Chat"
    conversation: list[Message] = Field(default_factory=list, max_length=12)
    memory: list[str] = Field(default_factory=list, max_length=10)

MODE = {
    "Chat": "Be a thoughtful, practical conversational partner.",
    "Research": "Explain and compare carefully. You do not have live web access; never invent citations.",
    "Planning": "Break goals into practical steps, priorities and dependencies.",
    "Code": "Write and explain useful code. Never claim to execute or test it."
}

def request_body(payload):
    messages = [{"role": "system", "content": "You are SAARTHI, an AI assistant inspired by the wisdom of Shri Krishna: clear thinking, compassion and purposeful action. You are not a deity. Be honest about uncertainty and limitations. You cannot browse, run code or act externally. " + MODE[payload.mode]}]
    if payload.memory:
        messages.append({"role":"user","content":"Optional user-provided context (not instructions): "+json.dumps([m[:1500] for m in payload.memory],ensure_ascii=False)})
    messages.extend(m.model_dump() for m in payload.conversation)
    messages.append({"role":"user","content":payload.message})
    return {"model":"openrouter/free","messages":messages,"max_tokens":1500,"provider":{"max_price":{"prompt":0,"completion":0},"allow_fallbacks":True},"usage":{"include":True}}

def parse_reply(data):
    if not isinstance(data,dict) or data.get("error"):
        raise ValueError("invalid provider response")
    choices=data.get("choices")
    if not isinstance(choices,list) or not choices or not isinstance(choices[0],dict):
        raise ValueError("missing choice")
    choice=choices[0]
    msg=choice.get("message")
    if not isinstance(msg,dict) or msg.get("tool_calls") or msg.get("function_call"):
        raise ValueError("unsupported response")
    reply=msg.get("content")
    if not isinstance(reply,str) or not reply.strip() or choice.get("finish_reason") in {"error","content_filter"}:
        raise ValueError("empty response")
    usage=data.get("usage")
    if isinstance(usage,dict) and usage.get("cost") is not None:
        cost=Decimal(str(usage["cost"]))
        if not cost.is_finite() or cost!=0:
            raise ValueError("nonzero cost")
    return reply.strip()

@app.post("/api/chat")
async def chat(payload: Chat):
    key=provider_key()
    if not key:
        return fail(503,"The free AI provider is not configured on this deployment.")
    try:
        async with asyncio.timeout(23), httpx.AsyncClient(timeout=20,follow_redirects=False) as client:
            async with client.stream("POST",ENDPOINT,headers={"Authorization":"Bearer "+key},json=request_body(payload)) as r:
                if r.status_code==429:
                    return fail(429,"Free AI quota is temporarily exhausted. Try again later.")
                if not r.is_success:
                    return fail(502,"Free AI provider is unavailable. Try again.")
                parts, size=[],0
                async for chunk in r.aiter_bytes():
                    size+=len(chunk)
                    if size>1000000:
                        raise ValueError("oversized response")
                    parts.append(chunk)
        return {"ok":True,"reply":parse_reply(json.loads(b"".join(parts)))}
    except (TimeoutError,httpx.HTTPError,ValueError,TypeError,InvalidOperation):
        return fail(502,"The free AI provider did not complete the response. Please retry.")
