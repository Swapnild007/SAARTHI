import json
import os
import unittest
from unittest.mock import AsyncMock, patch

import httpx
from fastapi.testclient import TestClient

import app
import bodh
import wisdom

OR = "sk-or-v1-" + "a"*64
GROQ = "gsk_" + "x"*40
GEMINI = "AIza" + "y"*35

def sse(*values):
    return b"".join(b"data: "+json.dumps(v).encode()+b"\n\n" for v in values)+b"data: [DONE]\n\n"

def completed(text="hello", cost=0):
    return sse({"model":"fixture","choices":[{"delta":{"content":text},"finish_reason":None}]},
               {"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"cost":cost}})

class BODHTests(unittest.IsolatedAsyncioTestCase):
    def payload(self, **kw):
        return app.Chat(message="hello", stream=True, credentials=bodh.Credentials(openrouter=OR,groq=GROQ,groq_free=True,gemini=GEMINI,gemini_free=True), **kw)

    async def collect(self, payload, handler):
        return [v async for v in bodh.stream(payload,"",app.request_body,AsyncMock(return_value=[]),wisdom,httpx.MockTransport(handler))]

    async def test_fallback_before_output(self):
        seen=[]
        def handler(req):
            seen.append(req.url.host)
            body=json.loads(req.content)
            self.assertTrue(body["stream"])
            if req.url.host=="api.groq.com":
                return httpx.Response(429)
            self.assertEqual(req.headers["authorization"],"Bearer "+OR)
            self.assertEqual(body["provider"]["max_price"],{"prompt":0,"completion":0})
            return httpx.Response(200,content=completed())
        events=await self.collect(self.payload(),handler)
        self.assertEqual(seen,["api.groq.com","openrouter.ai"])
        self.assertEqual(events[-1]["reply"],"hello")
        self.assertEqual(events[-1]["provider"],"openrouter")
        self.assertIn("route_failed",[x["type"] for x in events])

    async def test_no_fallback_after_partial(self):
        seen=[]
        def handler(req):
            seen.append(req.url.host)
            return httpx.Response(200,content=b'data: {"choices":[{"delta":{"content":"partial"}}]}\n\n')
        events=await self.collect(self.payload(),handler)
        self.assertEqual(len(seen),1)
        self.assertEqual(events[-1]["type"],"error")
        self.assertNotIn("done",[x["type"] for x in events])

    async def test_cost_policy(self):
        events=await self.collect(self.payload(routing=bodh.Routing(provider="openrouter",fallback=False)),lambda r:httpx.Response(200,content=completed(cost=1)))
        self.assertEqual(events[-1]["code"],"policy")
        self.assertNotIn("done",[x["type"] for x in events])

    async def test_unapproved_tool(self):
        events=await self.collect(self.payload(),lambda r:httpx.Response(200,content=sse({"choices":[{"delta":{"tool_calls":[{}]}}]})))
        self.assertEqual(events[-1]["code"],"policy")

    async def test_discovery_no_secret(self):
        def handler(req):
            self.assertEqual(req.method,"GET")
            return httpx.Response(200,json={"data":[{"id":"openrouter/free"},{"id":"openai/gpt-oss-20b"},{"id":"gemini-3.1-flash-lite"},{"id":"paid-model"}]})
        result=await bodh.discover(self.payload(),"",httpx.MockTransport(handler))
        self.assertEqual(len(result),3)
        self.assertNotIn("paid-model",str(result))
        self.assertNotIn(OR,str(result))

    def test_intent_and_guardrails(self):
        self.assertEqual(bodh.intent("Write Python code"),"Code")
        self.assertEqual(bodh.intent("research demand forecasting"),"Research")
        self.assertEqual(bodh.intent("Explain research methods"),"Chat")
        self.assertEqual(bodh.intent("Create a roadmap"),"Planning")
        with patch.dict(os.environ,{},clear=True):
            no=bodh.Options(credentials=bodh.Credentials(groq=GROQ,gemini=GEMINI))
            self.assertEqual(bodh.candidates(no,"Chat"),[])
            self.assertEqual([r.provider for r in bodh.candidates(self.payload(),"Code")],["openrouter","groq","gemini"])
            self.assertNotIn(GROQ,repr(bodh.candidates(self.payload(),"Chat")))

    async def test_wisdom_no_provider(self):
        p=app.Chat(message="/wisdom",stream=True)
        events=[v async for v in bodh.stream(p,"",app.request_body,AsyncMock(),wisdom)]
        self.assertEqual(events[-1]["provider"],"visvarupa")

class BODHApiTests(unittest.TestCase):
    def setUp(self):
        app.hits.clear()
    def test_stream_endpoint_missing_keys(self):
        with patch.dict(os.environ,{},clear=True):
            r=TestClient(app.app).post("/api/chat",json={"message":"hello","stream":True})
            self.assertIn("application/x-ndjson",r.headers["content-type"])
            events=[json.loads(x) for x in r.text.splitlines()]
            self.assertEqual(events[-1]["code"],"setup")
            self.assertEqual(events[-1]["type"],"error")
    def test_no_credential_echo(self):
        key="not-a-key"
        with patch.dict(os.environ,{},clear=True):
            r=TestClient(app.app).post("/api/chat",json={"message":"hello","stream":True,"credentials":{"openrouter":key}})
            self.assertNotIn(key,r.text)
