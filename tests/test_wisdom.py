import json
import unittest
from unittest.mock import AsyncMock, patch

import httpx
from fastapi.testclient import TestClient

import app
import wisdom


class WisdomTests(unittest.TestCase):
    def setUp(self):
        app.hits.clear()

    def test_routing(self):
        self.assertEqual(wisdom.route("Bhagavad Gita 2:47"), ("get_verse", {"locus":"bg:2.47"}))
        self.assertEqual(wisdom.route("Response preference: English.\n\n/verse bg:2.47"), ("get_verse", {"locus":"bg:2.47"}))
        self.assertEqual(wisdom.route("/sutra Arjuna | Shiva"), ("find_sutra_path", {"from":"Arjuna","to":"Shiva"}))
        self.assertEqual(wisdom.route("/wisdom"), ("help", {}))
        self.assertIsNone(wisdom.route("Write a Python application about Krishna"))

    def test_api_without_provider_key(self):
        evidence={"reply":"Source verse", "sources":[{"title":"Verse","url":"https://visvarupa.vercel.app/read/bg/2/47","extract":"Evidence"}]}
        with patch.object(app,"provider_key",return_value=""), patch.object(wisdom,"retrieve",new=AsyncMock(return_value=evidence)) as m:
            r=TestClient(app.app).post("/api/chat",json={"message":"/verse bg:2.47","memory":["private"],"conversation":[{"role":"user","content":"private history"}]})
            self.assertEqual(r.json(),{"ok":True,**evidence})
            m.assert_awaited_once_with("get_verse",{"locus":"bg:2.47"})

    def test_api_failure(self):
        with patch.object(wisdom,"retrieve",new=AsyncMock(side_effect=httpx.ConnectError("offline"))):
            r=TestClient(app.app).post("/api/chat",json={"message":"/verse bg:2.47"})
            self.assertEqual(r.status_code,502)
            self.assertFalse(r.json()["ok"])


class ProtocolTests(unittest.IsolatedAsyncioTestCase):
    async def test_all_six_tools(self):
        for name,keys in wisdom.TOOLS.items():
            calls=[]
            args={k:"example" for k in keys}
            def handler(req):
                self.assertEqual(str(req.url),wisdom.ENDPOINT)
                self.assertNotIn("authorization",req.headers)
                p=json.loads(req.content)
                calls.append(p["method"])
                if p["method"]=="initialize":
                    result={"protocolVersion":"2025-11-25","serverInfo":{"name":"visvarupa"},"capabilities":{"tools":{}}}
                elif p["method"]=="notifications/initialized":
                    self.assertNotIn("id",p)
                    return httpx.Response(202)
                elif p["method"]=="tools/list":
                    result={"tools":[{"name":name,"annotations":{"readOnlyHint":True},"inputSchema":{"type":"object","required":list(keys),"properties":{k:{"type":"string"} for k in keys}}}]}
                else:
                    self.assertEqual(p["params"],{"name":name,"arguments":args})
                    result={"content":[{"type":"text","text":"Verse [reference](https://visvarupa.vercel.app/reader/bg/2/47)"}]}
                return httpx.Response(200,json={"jsonrpc":"2.0","id":p["id"],"result":result})
            result=await wisdom.retrieve(name,args,httpx.MockTransport(handler))
            self.assertEqual(calls,["initialize","notifications/initialized","tools/list","tools/call"])
            self.assertIn("Verse",result["reply"])
            self.assertEqual(len(result["sources"]),1)

    async def test_protocol_failure(self):
        def handler(req):
            return httpx.Response(200,json={"jsonrpc":"2.0","id":999,"result":{}})
        with self.assertRaises(wisdom.WisdomError):
            await wisdom.retrieve("get_verse",{"locus":"bg:2.47"},httpx.MockTransport(handler))
        with self.assertRaises(wisdom.WisdomError):
            await wisdom.retrieve("delete",{},httpx.MockTransport(handler))
