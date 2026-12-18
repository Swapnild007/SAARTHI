"""Exercise the local panel against an actual MCP stdio process, not the desktop."""
import importlib.util
import json
from pathlib import Path
import re
import sys
import tempfile
import unittest

from fastapi.testclient import TestClient
from backend.desktop_control import create_desktop_app

FAKE_SERVER = """
from mcp.server.fastmcp import FastMCP
server = FastMCP("fixture")
state = {"phase": "idle"}
@server.tool()
def run_task(text: str, mode: str = "act", wait: bool = True) -> dict:
    state.update(task="fixture-1", phase="working", summary=text, mode=mode, steps=["Prepared"], note=str(wait))
    return dict(state)
@server.tool()
def task_status() -> dict:
    return dict(state)
@server.tool()
def stop() -> dict:
    state["phase"] = "stopped"
    return dict(state)
@server.tool()
def act(code: str) -> dict:
    raise AssertionError("raw code tool must never be called")
server.run()
"""

@unittest.skipUnless(importlib.util.find_spec("mcp") and sys.platform != "win32", "Optional MCP POSIX fixture")
class DesktopControlTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        executable = Path(self.tmp.name) / "fake-mcp"
        executable.write_text("#!" + sys.executable + "\n" + FAKE_SERVER)
        executable.chmod(0o700)
        self.client = TestClient(create_desktop_app(str(executable)), base_url="http://127.0.0.1:8765")
        self.client.__enter__()
        self.addCleanup(self.tmp.cleanup)
        self.addCleanup(self.client.__exit__, None, None, None)
        page = self.client.get("/")
        self.assertEqual(page.status_code, 200)
        self.token = re.search(r"const token='([^']+)'", page.text).group(1)
        self.headers = {"origin": "http://127.0.0.1:8765", "X-Saarthi-Local-Token": self.token}
        self.assertIn("frame-ancestors 'none'", page.headers["content-security-policy"])

    def post(self, op, data=None, headers=None):
        return self.client.post("/api/" + op, json=data or {}, headers=self.headers if headers is None else headers)

    def test_handoff_dry_run_status_and_stop(self):
        self.assertEqual(self.post("status").json()["phase"], "idle")
        result = self.post("run", {"text": "Organize a test document"})
        self.assertEqual(result.status_code, 200, result.text)
        self.assertEqual(result.json()["mode"], "dry")
        self.assertEqual(result.json()["note"], "False")
        self.assertEqual(self.post("status").json()["task"], "fixture-1")
        self.assertEqual(self.post("stop").json()["phase"], "stopped")

    def test_act_requires_confirmation_and_guide_is_supported(self):
        self.assertEqual(self.post("run", {"text": "test", "mode": "act"}).status_code, 400)
        self.assertEqual(self.post("status").json()["phase"], "idle")
        self.assertEqual(self.post("run", {"text": "test", "mode": "guide"}).json()["mode"], "guide")
        self.assertEqual(self.post("run", {"text": "test", "mode": "act", "confirm_act": True}).json()["mode"], "act")

    def test_cross_origin_and_missing_token_are_blocked(self):
        self.assertEqual(self.post("run", {"text": "test"}, headers={}).status_code, 403)
        self.assertEqual(self.post("run", {"text": "test"}, headers={**self.headers,"origin":"https://example.com"}).status_code, 403)
        self.assertEqual(self.post("status", headers={"origin": self.headers["origin"]}).status_code, 403)
        self.assertEqual(self.client.get("/", headers={"host":"evil.example"}).status_code, 403)
        self.assertEqual(self.post("status").json()["phase"], "idle")

    def test_invalid_modes_and_raw_code_rejected(self):
        self.assertEqual(self.post("run", {"text": "test", "mode": "teleport"}).status_code, 400)
        self.assertEqual(self.post("run", {"text": "  "}).status_code, 400)
        self.assertEqual(self.post("run", {"text": "test", "code": "arbitrary"}).status_code, 422)
        self.assertEqual(self.post("act", {"code":"arbitrary"}).status_code, 404)
        self.assertEqual(self.post("status").json()["phase"], "idle")


if __name__ == "__main__":
    unittest.main()
