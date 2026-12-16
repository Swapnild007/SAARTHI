import json
import os
from pathlib import Path
import subprocess
import tempfile
import threading
import unittest
from http.server import HTTPServer, BaseHTTPRequestHandler
from unittest.mock import patch

from assets import yantra_cli as agent


def answer(name, old, new):
    return {"edits": [{"path": name, "old_string": old, "new_string": new}]}


class Companion(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve()
        subprocess.run(["git", "init", "-q"], cwd=self.root, check=True)
        self.src = {"add.py": "def add(x): return x-1", "test.py": "from add import add\nassert add(2)==3\n",
                    "lib/a.js": "module.exports = 1;\r\n"}
        agent.write_copy(self.root, self.src)

    def test_patch(self):
        updated = {**self.src, "add.py": "def add(x): return x+1", "lib/a.js": "module.exports = 2;\r\n"}
        delta = agent.diff(self.src, updated)
        agent.apply(self.root, self.src, delta)
        self.assertEqual(agent.read_files(self.root, list(self.src)), updated)
        with self.assertRaises(ValueError):
            agent.apply(self.root, self.src, delta)

    def test_python_js(self):
        self.assertTrue(agent.check(self.src, "test.py"))
        self.assertFalse(agent.check({"a.js":"module.exports = 2", "run.js":"if(require('./a')!==2)process.exit(1)"}, "run.js"))
        for name in ["bad.py", "bad.js", "bad.json"]:
            self.assertTrue(agent.check({name:"{"}))

    def test_scope(self):
        (self.root / "link.py").symlink_to(self.root / "add.py")
        for name in ("../add.py", "link.py", ".git/secret.py", "/tmp/file.py"):
            with self.assertRaises(ValueError):
                agent.read_files(self.root, [name])
        with self.assertRaises(ValueError):
            agent.propose(self.src, answer("other.py", "x", "y"))
        with self.assertRaises(ValueError):
            agent.propose(self.src, answer("add.py", "x", "y"))

    def run_agent(self, replies, approvals):
        previous = Path.cwd()
        try:
            os.chdir(self.root)
            with patch("sys.argv", ["agent", "--test", "test.py", "--task", "add one", *self.src]), \
                    patch.object(agent, "ask", side_effect=replies) as ask, \
                    patch("builtins.input", side_effect=approvals), patch("time.sleep"):
                return agent.main(), ask.call_args_list
        finally:
            os.chdir(previous)

    def test_repair_loop(self):
        result, calls = self.run_agent([answer("add.py","x-1","x+2"),answer("add.py","x+2","x+1")],
                                       ["RUN","RUN","APPLY"])
        self.assertEqual(result, 0)
        self.assertIn("AssertionError",calls[1].args[2])
        self.assertFalse(agent.check(agent.read_files(self.root,list(self.src)),"test.py"))

    def test_no_approval(self):
        result, _ = self.run_agent([answer("add.py","x-1","x+1")],["RUN","NO"])
        self.assertEqual(result, 1)
        self.assertEqual(agent.read_files(self.root,list(self.src)),self.src)

    def test_readonly_test(self):
        result, _ = self.run_agent([answer("test.py","assert","print"),answer("test.py","assert","print")],[])
        self.assertEqual(result, 1)
        self.assertEqual(agent.read_files(self.root,list(self.src)),self.src)

    def test_local_protocol(self):
        response = answer("add.py","x-1","x+1")
        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                self.server.payload = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                self.send_response(200)
                self.end_headers()
                self.wfile.write(json.dumps({"choices":[{"finish_reason":"stop","message":{"content":json.dumps(response)}}]}).encode())
        with HTTPServer(("127.0.0.1",0),Handler) as server:
            thread = threading.Thread(target=server.handle_request,daemon=True)
            thread.start()
            self.assertEqual(agent.ask("fix",self.src,port=server.server_port),response)
            thread.join(2)
            self.assertEqual(server.payload["model"],"yantra")
