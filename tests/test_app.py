import os
import unittest
from unittest.mock import patch
from fastapi.testclient import TestClient
import app

class Tests(unittest.TestCase):
    def setUp(self):
        app.hits.clear()
        self.client=TestClient(app.app)
    def test_home(self):
        r=self.client.get("/")
        self.assertEqual(r.status_code,200)
        self.assertIn("Think clearly",r.text)
        self.assertEqual(self.client.get("/assets/krishna.webp").status_code,200)
        self.assertIn('id="intro"',r.text)
        self.assertIn('id="bottomNav"',r.text)
        self.assertEqual(self.client.get("/assets/intro.js").status_code,200)
    def test_health_without_database(self):
        with patch.dict(os.environ,{"OPENROUTER_API_KEY":"sk-or-v1-"+"a"*64},clear=True):
            r=self.client.get("/api/health").json()
            self.assertTrue(r["configured"])
            self.assertFalse(r["database_required"])
    def test_free_contract(self):
        body=app.request_body(app.Chat(message="hello"))
        self.assertEqual(body["model"],"openrouter/free")
        self.assertEqual(body["provider"]["max_price"],{"prompt":0,"completion":0})
        self.assertNotIn("tools",body)
        self.assertEqual(app.parse_reply({"choices":[{"message":{"content":"hello"}}],"usage":{"cost":0}}),"hello")
        with self.assertRaises(ValueError):
            app.parse_reply({"choices":[{"message":{"content":"hello"}}],"usage":{"cost":1}})
    def test_missing_key_and_denial(self):
        with patch.dict(os.environ,{},clear=True):
            self.assertEqual(self.client.post("/api/chat",json={"message":"hello"}).status_code,503)
            self.assertEqual(self.client.post("/api/chat",json={"message":"hello"},headers={"Origin":"https://foreign.invalid"}).status_code,403)
            self.assertEqual(self.client.post("/api/chat",json={"message":"hello","conversation":[{"role":"system","content":"bad"}]}).status_code,422)
    def test_successful_provider_fixture(self):
        from unittest.mock import AsyncMock
        async def chunks():
            yield b'{"choices":[{"message":{"content":"Hello from fixture"}}],"usage":{"cost":0}}'
        class Response:
            status_code=200
            is_success=True
            aiter_bytes=staticmethod(chunks)
            async def __aenter__(self):return self
            async def __aexit__(self,*args):pass
        class Client:
            async def __aenter__(self):return self
            async def __aexit__(self,*args):pass
            def stream(self,method,url,headers,json):
                assert url==app.ENDPOINT
                assert json["model"]=="openrouter/free"
                return Response()
        with patch.dict(os.environ,{"OPENROUTER_API_KEY":"sk-or-v1-"+"a"*64},clear=True),patch.object(app.httpx,"AsyncClient",return_value=Client()):
            r=self.client.post("/api/chat",json={"message":"hello"})
            self.assertEqual(r.json(),{"ok":True,"reply":"Hello from fixture"})

    def test_research_endpoint_and_evidence(self):
        from unittest.mock import AsyncMock
        sources=[{"title":"Test","extract":"Reference excerpt","url":"https://en.wikipedia.org/wiki/Test"}]
        with patch.object(app,"lookup_sources",new=AsyncMock(return_value=sources)):
            r=self.client.post("/api/research",json={"query":"Test"})
            self.assertEqual(r.json()["sources"],sources)
        body=app.request_body(app.Chat(message="Test",mode="Research"),sources)
        self.assertIn("Reference excerpt",str(body))
        self.assertEqual(body["model"],"openrouter/free")
