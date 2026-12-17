"""Local-only SAARTHI Desktop Control, using openSkydive's handoff MCP interface.

Do not mount this app in the public SAARTHI API. Run it on a trusted desktop
as a separate process; all MCP calls are initiated by the person at its local UI.
"""
from __future__ import annotations

import argparse
import asyncio
from contextlib import asynccontextmanager
from datetime import timedelta
import json
import os
from pathlib import Path
import secrets
import shutil
import sys
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import HTMLResponse
from pydantic import BaseModel, Field, ConfigDict

TOOLS = frozenset({"run_task", "task_status", "stop"})
MODES = frozenset({"dry", "guide", "act"})
DEFAULT_PORT = 8765
PAGE = Path(__file__).with_name("desktop_control.html")


def installed_command() -> str:
    if sys.platform == "win32":
        known = Path(os.environ.get("LOCALAPPDATA", str(Path.home() / "AppData/Local"))) / "openSkydive/openskydive.exe"
    elif sys.platform == "darwin":
        known = Path("/Applications/openSkydive.app/Contents/MacOS/openskydive")
    else:
        known = Path("/usr/bin/openskydive")
    return str(known) if known.is_file() else (shutil.which("openskydive") or str(known))


class DesktopError(RuntimeError):
    pass


class DesktopBridge:
    def __init__(self, session: Any):
        self.session = session
        self.lock = asyncio.Lock()

    async def verify(self) -> None:
        listing = await self.session.list_tools()
        names = {tool.name for tool in listing.tools}
        if not TOOLS <= names:
            raise DesktopError("Installed openSkydive does not expose the required handoff tools.")

    async def _call(self, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        if name not in TOOLS:
            raise DesktopError("Unsupported desktop tool.")
        async with self.lock:
            try:
                result = await self.session.call_tool(name, arguments, read_timeout_seconds=timedelta(seconds=20))
            except Exception as exc:
                raise DesktopError("Desktop MCP request failed or timed out. Check the openSkydive overlay before retrying.") from exc
        # The upstream returns dicts via structuredContent or JSON text blocks.
        # Never forward screenshot/image resources or automatically run returned text.
        if result.isError:
            raise DesktopError("openSkydive rejected the request. Check that the app is running, MCP is enabled, and no other task is active.")
        data = getattr(result, "structuredContent", None)
        if not isinstance(data, dict):
            for block in result.content:
                if getattr(block, "type", "") != "text":
                    continue
                try:
                    data = json.loads(block.text)
                except (ValueError, TypeError):
                    continue
                if isinstance(data, dict):
                    break
        if not isinstance(data, dict):
            raise DesktopError("Unexpected response. Check the overlay before retrying.")
        # Keep outputs bounded and limited to human-facing task state.
        clean = {}
        for key in ("task", "phase", "outcome", "summary", "failure", "note", "waiting_for", "mode"):
            value = data.get(key)
            if isinstance(value, str):
                clean[key] = value[:4000]
        if isinstance(data.get("steps"), list):
            clean["steps"] = [step[:500] for step in data["steps"][:100] if isinstance(step, str)]
        if not clean:
            raise DesktopError("No task state was returned. Check the overlay.")
        return clean

    async def run(self, text: str, mode: str = "dry", confirm_act: bool = False) -> dict[str, Any]:
        text = text.strip()
        if not text or len(text) > 4000:
            raise ValueError("Enter a task between 1 and 4000 characters.")
        if mode not in MODES:
            raise ValueError("Choose Dry run, Guide, or Act.")
        if mode == "act" and confirm_act is not True:
            raise ValueError("Act requires explicit confirmation in the local panel.")
        return await self._call("run_task", {"text": text, "mode": mode, "wait": False})

    async def status(self) -> dict[str, Any]:
        return await self._call("task_status", {})

    async def stop(self) -> dict[str, Any]:
        return await self._call("stop", {})


class RunRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    text: str = Field(min_length=1, max_length=4000)
    mode: str = "dry"
    confirm_act: bool = False


def create_desktop_app(command: str, *, checkout: bool = False, port: int = DEFAULT_PORT) -> FastAPI:
    """Create a separate loopback app, never imported or mounted by backend.app."""
    token = secrets.token_urlsafe(32)
    origin = f"http://127.0.0.1:{port}"
    host = f"127.0.0.1:{port}"

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        from mcp import ClientSession, StdioServerParameters
        from mcp.client.stdio import stdio_client

        args = ["--tools", "handoff"] if checkout else ["--mcp", "--tools", "handoff"]
        params = StdioServerParameters(command=command, args=args)
        async with stdio_client(params) as (read, write):
            async with ClientSession(read, write, read_timeout_seconds=timedelta(seconds=20)) as session:
                await asyncio.wait_for(session.initialize(), timeout=20)
                bridge = DesktopBridge(session)
                await asyncio.wait_for(bridge.verify(), timeout=20)
                app.state.bridge = bridge
                yield

    app = FastAPI(title="SAARTHI Desktop Control", lifespan=lifespan,
                  docs_url=None, redoc_url=None, openapi_url=None)

    @app.middleware("http")
    async def local_only(request: Request, call_next):
        # Host checking blocks DNS rebinding; reject cross-origin API calls.
        from starlette.responses import JSONResponse
        if request.headers.get("host") != host:
            return JSONResponse({"detail": "Local desktop control only."}, status_code=403)
        if request.url.path.startswith("/api/"):
            if request.method != "POST" or request.headers.get("origin") != origin:
                return JSONResponse({"detail": "Use the local Desktop Control panel."}, status_code=403)
            if not secrets.compare_digest(request.headers.get("x-saarthi-local-token", ""), token):
                return JSONResponse({"detail": "Local session token required."}, status_code=403)
            if not request.headers.get("content-type", "").startswith("application/json"):
                return JSONResponse({"detail": "JSON required."}, status_code=415)
        response = await call_next(request)
        response.headers.update({
            "Cache-Control": "no-store",
            "X-Content-Type-Options": "nosniff",
            "X-Frame-Options": "DENY",
            "Referrer-Policy": "no-referrer",
            "Content-Security-Policy": f"default-src 'none'; script-src 'nonce-{token}'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'",
        })
        return response

    @app.get("/", response_class=HTMLResponse)
    async def panel():
        return PAGE.read_text(encoding="utf-8").replace("__SESSION_NONCE__", token)

    async def invoke(operation, *args):
        try:
            return await operation(*args)
        except ValueError as exc:
            raise HTTPException(400, str(exc)) from None
        except DesktopError as exc:
            raise HTTPException(503, str(exc)) from None

    @app.post("/api/run")
    async def run(body: RunRequest):
        return await invoke(app.state.bridge.run, body.text, body.mode, body.confirm_act)

    @app.post("/api/status")
    async def status():
        return await invoke(app.state.bridge.status)

    @app.post("/api/stop")
    async def stop():
        return await invoke(app.state.bridge.stop)

    return app


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--command", default=installed_command(), help="Absolute path to an installed openSkydive executable")
    parser.add_argument("--checkout", action="store_true", help="Use the checkout's openskydive-mcp executable instead of the installed app")
    args = parser.parse_args()
    command = Path(args.command).expanduser()
    if not command.is_absolute() or not command.is_file():
        parser.error("Install openSkydive first, then pass the absolute executable path via --command.")
    try:
        import mcp  # noqa: F401
        import uvicorn
    except ImportError:
        parser.error("Install the optional desktop requirements: python -m pip install -r requirements-desktop.txt")
    print(f"SAARTHI Desktop Control: http://127.0.0.1:{DEFAULT_PORT}", flush=True)
    print("Open openSkydive, enable MCP, use a local model, and select Ask before every click or keystroke.", flush=True)
    uvicorn.run(create_desktop_app(str(command), checkout=args.checkout), host="127.0.0.1", port=DEFAULT_PORT,
                access_log=False, proxy_headers=False)


if __name__ == "__main__":
    main()
