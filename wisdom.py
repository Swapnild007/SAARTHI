"""Read-only Viśvarūpa MCP adapter for SAARTHI. No model key or private context."""
import asyncio
import json
import re
from urllib.parse import urlsplit

import httpx

ENDPOINT = "https://visvarupa.vercel.app/api/mcp"
TOOLS = {
    "search_canon": ("query",),
    "get_verse": ("locus",),
    "get_entity_network": ("entity_id",),
    "compare_concept": ("concept",),
    "trace_karma_chain": ("query_or_id",),
    "find_sutra_path": ("from", "to"),
}
COMMANDS = {
    "wisdom": "search_canon", "verse": "get_verse",
    "entity": "get_entity_network", "concept": "compare_concept",
    "karma": "trace_karma_chain", "sutra": "find_sutra_path",
}
LOCUS = re.compile(r"(?:bg|ys|mbh|vr|up|rv|dm|ag|ks):[a-z0-9.:-]{1,80}", re.I)


def route(message):
    """Return an explicit knowledge action, or None for ordinary conversation."""
    text = message.strip()
    if text.startswith("Response preference: ") and "\n\n" in text:
        text = text.split("\n\n", 1)[1].strip()
    if text.lower() == "/wisdom":
        return ("help", {})
    match = re.fullmatch(r"/(wisdom|verse|entity|concept|karma|sutra)(?:\s+([\s\S]*))?", text, re.I)
    if match:
        name = COMMANDS[match[1].lower()]
        values = (match[2] or "").split("|") if name == "find_sutra_path" else [match[2] or ""]
        values = [v.strip() for v in values]
        if len(values) != len(TOOLS[name]) or any(not v or len(v) > 300 for v in values):
            return ("help", {})
        return name, dict(zip(TOOLS[name], values))
    if LOCUS.fullmatch(text):
        return "get_verse", {"locus": text.lower()}
    verse = re.fullmatch(r"(?:show|retrieve|get|quote|read)?\s*(?:the\s+)?(?:bhagavad\s*gita|bhagavad\s*gītā|gita|गीता|भगवद्गीता)\s+(?:(?:chapter|अध्याय)\s+)?(\d{1,2})\s*(?::|\.|,\s*(?:verse\s+)?|\s+(?:verse|श्लोक)\s+)\s*(\d{1,3})[?।]?", text, re.I)
    if verse:
        return "get_verse", {"locus": f"bg:{verse[1]}.{verse[2]}"}
    return None


HELP = ("## Viśvarūpa · Wisdom Engine\n"
        "Retrieve cited scripture evidence directly, without an AI model.\n"
        "- /verse bg:2.47 — original verse and available translation\n"
        "- /wisdom dharma — search the sacred texts\n"
        "- /entity Krishna — cited entity relationships\n"
        "- /concept Atman — compare a concept across texts\n"
        "- /karma Karna curse — trace a textual chain\n"
        "- /sutra Arjuna | Shiva — find a connection\n"
        "Only the selected query is sent to Viśvarūpa. Avoid confidential information.")


class WisdomError(Exception):
    pass


def source_links(text):
    sources = []
    seen = set()
    for url in re.findall(r"https://visvarupa\.vercel\.app/[^\s)<>\x22\x27]+", text):
        parsed = urlsplit(url)
        if parsed.netloc != "visvarupa.vercel.app" or url in seen:
            continue
        seen.add(url)
        sources.append({"title": "Viśvarūpa · canonical reference", "url": url,
                        "extract": "Scriptural evidence supplied by Viśvarūpa."})
        if len(sources) == 5:
            break
    return sources


async def retrieve(name, args, transport=None):
    if name == "help":
        return {"reply": HELP, "sources": []}
    if name not in TOOLS or set(args) != set(TOOLS[name]) or any(
        not isinstance(v, str) or not v.strip() or len(v) > 300 for v in args.values()
    ):
        raise WisdomError("Invalid wisdom query. Enter /wisdom for guidance.")
    seq = 0
    version = None
    async with asyncio.timeout(16), httpx.AsyncClient(timeout=7, follow_redirects=False, transport=transport) as client:
        async def rpc(method, params=None, notification=False):
            nonlocal seq
            seq += 1
            message = {"jsonrpc": "2.0", "method": method, "params": params or {}}
            if not notification:
                message["id"] = seq
            headers = {"Accept": "application/json, text/event-stream"}
            if version:
                headers["MCP-Protocol-Version"] = version
            async with client.stream("POST", ENDPOINT, json=message, headers=headers) as response:
                response.raise_for_status()
                if notification:
                    return
                parts, size = [], 0
                async for chunk in response.aiter_bytes():
                    size += len(chunk)
                    if size > 1000000:
                        raise WisdomError("Wisdom response too large. Use a more specific query.")
                    parts.append(chunk)
            data = json.loads(b"".join(parts))
            if not isinstance(data, dict) or data.get("jsonrpc") != "2.0" or data.get("id") != seq or data.get("error") or not isinstance(data.get("result"), dict):
                raise WisdomError("Viśvarūpa returned an invalid or unsuccessful MCP response.")
            return data["result"]
        init = await rpc("initialize", {"protocolVersion": "2025-11-25", "capabilities": {},
                                        "clientInfo": {"name": "SAARTHI", "version": "1.0"}})
        version = init.get("protocolVersion")
        if version not in ("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05") or init.get("serverInfo", {}).get("name") != "visvarupa" or "tools" not in init.get("capabilities", {}):
            raise WisdomError("Unexpected Viśvarūpa server or protocol.")
        await rpc("notifications/initialized", notification=True)
        catalog = await rpc("tools/list")
        entries = catalog.get("tools", [])
        if not isinstance(entries, list):
            raise WisdomError("Invalid tool catalog.")
        found = [t for t in entries if isinstance(t, dict) and t.get("name") == name]
        if len(found) != 1:
            raise WisdomError("Requested wisdom tool is unavailable.")
        tool = found[0]
        schema = tool.get("inputSchema", {})
        if tool.get("annotations", {}).get("readOnlyHint") is not True or schema.get("type") != "object" or set(schema.get("required", [])) != set(args) or any(schema.get("properties", {}).get(k, {}).get("type") != "string" for k in args):
            raise WisdomError("Wisdom tool contract changed. No request was executed.")
        result = await rpc("tools/call", {"name": name, "arguments": args})
        content = result.get("content")
        if not isinstance(content, list):
            raise WisdomError("No readable wisdom evidence returned.")
        text = "\n\n".join(c["text"] for c in content if isinstance(c, dict) and c.get("type") == "text" and isinstance(c.get("text"), str))
        if result.get("isError"):
            raise WisdomError(text[:500] or "Viśvarūpa could not find that reference.")
        if not text.strip():
            raise WisdomError("No readable wisdom evidence returned.")
        if len(text) > 30000:
            text = text[:30000] + "\n\n[Output shortened; use a more specific reference.]"
        return {"reply": "## Viśvarūpa · Retrieved evidence\n\n" + text,
                "sources": source_links(text)}
