"""Routing integration using an explicit worker fixture; NOT real model inference."""
import subprocess,sys,time,urllib.request
from playwright.sync_api import sync_playwright,expect
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8769"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen("http://127.0.0.1:8769/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed")
    with sync_playwright() as p:
        browser=p.chromium.launch()
        context=browser.new_context(service_workers="block",viewport={"width":390,"height":844})
        page=context.new_page()
        errors=[];cloud=[]
        page.on("pageerror",lambda e:errors.append(str(e)))
        page.on("request",lambda r:cloud.append(r.url) if "/api/chat" in r.url else None)
        page.route("**/local-model-worker.js?*",lambda route:route.fulfill(content_type="application/javascript",body="""self.onmessage=e=>{const m=e.data;if(m.type==='load')self.postMessage({id:m.id,type:'loaded',model:'fixture'});else if(m.type==='generate'){const content=m.messages.at(-1).content;self.postMessage({id:m.id,type:'delta',text:'Fixture generated '});self.postMessage({id:m.id,type:'done',reply:content.includes('violet 731')?'Fixture generated violet 731 [R1]':'Fixture generated new text',model:'fixture'})}}"""))
        page.goto("http://127.0.0.1:8769/")
        page.locator("#skipIntro").click()
        assert page.evaluate("SaarthiRag.ready")
        page.evaluate("SaarthiKnowledgeStore.add({id:'local-private',title:'Private local note',text:'Zorvex code violet 731',approved:false})")
        page.evaluate("state.ragEnabled=true;save()")
        page.evaluate("nav('Settings')")
        page.locator("#localRoute").select_option("device")
        page.locator("#localPower").select_option("eco")
        expect(page.locator("#localResource")).to_contain_text("96 output tokens")
        page.evaluate("nav('Chat')")
        page.locator("#prompt").fill("Tell me a new story")
        page.locator("#send").click()
        expect(page.locator("#error")).to_contain_text("No cloud request")
        page.evaluate("nav('Settings')")
        page.locator("#localLoad").click()
        expect(page.locator("#localStatus")).to_contain_text("Model loaded")
        page.evaluate("nav('Chat')")
        page.locator("#prompt").fill("What is Zorvex?")
        page.locator("#send").click()
        expect(page.locator(".message.assistant").last).to_contain_text("Fixture generated violet 731")
        expect(page.locator(".rag-evidence")).to_contain_text("retrieved passages")
        assert page.evaluate("document.documentElement.dataset.localComputing===undefined")
        assert "96" in page.locator("#localMetrics").text_content()
        page.locator("#prompt").fill("Another new question immediately")
        page.locator("#send").click()
        expect(page.locator("#error")).to_contain_text("Resource cooldown")
        assert not cloud,cloud
        assert page.evaluate("thread().messages.every(m=>m.privateDevice===true)")
        page.evaluate("nav('Settings')")
        expect(page.locator("#localUnload")).to_be_enabled()
        page.locator("#localRoute").select_option("cloud")
        page.evaluate("resumeChat()")
        captured=[]
        def cloud_fixture(route):
            captured.append(route.request.post_data_json)
            route.fulfill(status=503,content_type="application/json",body='{"ok":false,"detail":"fixture stopped"}')
        page.route("**/api/chat",cloud_fixture)
        page.locator("#prompt").fill("A cloud-only followup")
        page.locator("#send").click()
        expect(page.locator("#error")).to_contain_text("fixture stopped")
        assert captured and captured[0]["conversation"]==[],captured
        assert not errors,errors
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
