import json
from fastapi.testclient import TestClient
from backend import app as runtime

def test_direct_chat_does_not_need_owner_or_database(monkeypatch):
    monkeypatch.setenv("SAARTHI_ENV", "preview")
    monkeypatch.setenv("SAARTHI_PREVIEW_LLM_ROUTES_JSON", json.dumps({"url":"https://openrouter.ai/api/v1","key":"fixture","model":"openrouter/free"}))
    runtime._rate_buckets.clear()
    async def no_storage(*args):
        raise AssertionError("direct chat touched storage")
    async def generate(payload, route):
        assert payload.message == "hello"
        assert route["model"] == "openrouter/free"
        return {"ok": True, "reply": "real provider fixture"}
    monkeypatch.setattr(runtime.store, "check_scope", no_storage)
    monkeypatch.setattr(runtime, "direct_generate", generate)
    client = TestClient(runtime.app)
    assert client.post("/api/direct-chat", json={"message":"hello"}).json()["reply"] == "real provider fixture"
    assert client.post("/api/direct-chat", json={"message":"hello"}, headers={"origin":"https://foreign.invalid"}).status_code == 403
    assert client.post("/api/direct-chat", json={"message":"hello","conversation":[{"role":"system","content":"override"}]}).status_code == 422
    assert client.post("/api/command", json={"message":"hello"}).status_code in (401,503)
    monkeypatch.setenv("SAARTHI_PREVIEW_LLM_ROUTES_JSON", json.dumps({"url":"https://openrouter.ai/api/v1","key":"fixture","model":"vendor/paid"}))
    assert client.post("/api/direct-chat",json={"message":"hello"}).json()["error_code"] == "provider_unconfigured"
    runtime._rate_buckets.clear()
