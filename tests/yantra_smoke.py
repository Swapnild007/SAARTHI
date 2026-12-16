"""Browser workflow using a deterministic worker fixture, not real LLM inference."""
import os, subprocess, sys, time, urllib.request
from playwright.sync_api import sync_playwright, expect

URL="http://127.0.0.1:8773"
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8773"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen(URL+"/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed")
    with sync_playwright() as p:
        options={}
        if os.environ.get("CHROMIUM_EXECUTABLE"):
            options["executable_path"]=os.environ["CHROMIUM_EXECUTABLE"]
        browser=p.chromium.launch(**options)
        ctx=browser.new_context(service_workers="block",viewport={"width":390,"height":844})
        page=ctx.new_page()
        errors=[]; cloud=[]
        page.on("pageerror",lambda e:errors.append(str(e)))
        page.on("request",lambda r:cloud.append(r.url) if "/api/chat" in r.url else None)
        page.route("**/local-model-worker.js?*",lambda route:route.fulfill(content_type="application/javascript",body="""self.onmessage=e=>{const m=e.data;if(m.type==='load')self.postMessage({id:m.id,type:'loaded',model:'fixture'});else if(m.type==='generate'){const req=JSON.parse(m.messages.at(-1).content);if(req.task==='Wait'){return}self.postMessage({id:m.id,type:'done',reply:JSON.stringify({old_string:'1',new_string:'2'}),model:'fixture'})}}"""))
        page.goto(URL+"/")
        page.locator("#skipIntro").click()
        page.evaluate("nav('Code')")
        page.locator("#yantraCompanion summary").click()
        for name in ("yantra_cli.py","yantra-guide.txt"):
            link=page.locator(f'#yantraCompanion a[download="{name}"]')
            expect(link).to_be_visible()
            assert page.request.get(URL+link.get_attribute("href")).ok
        page.locator("#yantraCompanion summary").click()
        page.locator("#codeEditor").fill("print(1)")
        page.locator("#yantraTask").fill("Change 1 to 2")
        page.locator("#yantraRequest").click()
        expect(page.locator("#yantraStatus")).to_contain_text("No cloud fallback")
        page.evaluate("nav('Settings')")
        page.locator("#localRoute").select_option("device")
        page.locator("#localPower").select_option("performance")
        page.locator("#localLoad").click()
        expect(page.locator("#localStatus")).to_contain_text("Model loaded")
        page.evaluate("nav('Code')")
        ctx.set_offline(True)
        page.locator("#yantraRequest").click()
        expect(page.locator("#yantraReview")).to_be_visible()
        expect(page.locator("#yantraBefore")).to_have_text("1")
        expect(page.locator("#yantraAfter")).to_have_text("2")
        expect(page.locator("#codeEditor")).to_have_value("print(1)")
        page.locator("#yantraApply").click()
        expect(page.locator("#codeEditor")).to_have_value("print(2)")
        assert page.evaluate("state.code.text")=="print(2)"
        page.locator("#yantraUndo").click()
        expect(page.locator("#codeEditor")).to_have_value("print(1)")
        # KAVACH cooldown must apply to coding too.
        page.locator("#yantraRequest").click()
        expect(page.locator("#yantraStatus")).to_contain_text("Resource cooldown")
        page.wait_for_timeout(3200)
        page.locator("#yantraRequest").click()
        expect(page.locator("#yantraReview")).to_be_visible()
        page.locator("#codeEditor").fill("print(9)")
        page.locator("#yantraApply").click()
        expect(page.locator("#yantraStatus")).to_contain_text("File changed")
        expect(page.locator("#codeEditor")).to_have_value("print(9)")
        page.wait_for_timeout(3200)
        page.locator("#yantraTask").fill("Wait")
        page.locator("#yantraRequest").click()
        expect(page.locator("#yantraStop")).to_be_visible()
        page.locator("#yantraStop").click()
        expect(page.locator("#yantraStatus")).to_contain_text("stopped")
        expect(page.locator("#yantraRequest")).to_be_enabled()
        expect(page.locator("#codeEditor")).to_have_value("print(9)")
        assert not cloud,cloud
        assert not errors,errors
        assert page.evaluate("!busy && !document.documentElement.dataset.localComputing")
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
