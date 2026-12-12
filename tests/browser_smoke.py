"""Test the served UI with real Chromium, using an isolated response fixture."""
import subprocess,sys,time,urllib.request
from playwright.sync_api import sync_playwright, expect
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8765"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen("http://127.0.0.1:8765/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed to start")
    with sync_playwright() as p:
        browser=p.chromium.launch()
        for viewport in [{"width":390,"height":844},{"width":1440,"height":900}]:
            context=browser.new_context(viewport=viewport,reduced_motion="reduce")
            page=context.new_page()
            errors=[]
            page.on("pageerror",lambda e:errors.append(str(e)))
            page.route("**/api/chat",lambda route:route.fulfill(status=200,content_type="application/json",body='{"ok":true,"reply":"Test response"}'))
            page.goto("http://127.0.0.1:8765/")
            expect(page.locator("#intro")).to_be_visible()
            expect(page.locator("#introTitle")).to_have_text("Welcome to SAARTHI",timeout=5000)
            page.locator("#introNext").click()
            expect(page.locator("#introTitle")).to_have_text("Remember what matters")
            page.locator("#introNext").click()
            page.locator("#introNext").click()
            expect(page.locator("#intro")).not_to_be_visible()
            expect(page.locator("#homeComposer #prompt")).to_be_visible()
            assert page.locator(".art img").evaluate("(img)=>img.complete&&img.naturalWidth>0")
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            expect(page.locator("#capabilities button")).to_have_count(6)
            page.locator("#prompt").fill("Hello SAARTHI")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("Test response")
            expect(page.locator("#chatComposer #prompt")).to_be_visible()
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible(timeout=5000)
            assert not errors,errors
            context.close()
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
