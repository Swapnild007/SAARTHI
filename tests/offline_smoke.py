"""Exercise a real cached offline reload; no mocked service worker or provider."""
import subprocess,sys,time,urllib.request
from playwright.sync_api import sync_playwright,expect
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8766"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen("http://127.0.0.1:8766/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed to start")
    with sync_playwright() as p:
        browser=p.chromium.launch()
        context=browser.new_context(viewport={"width":390,"height":844},reduced_motion="reduce")
        page=context.new_page()
        errors=[]
        page.on("pageerror",lambda e:errors.append(str(e)))
        page.goto("http://127.0.0.1:8766/")
        page.locator("#skipIntro").click()
        expect(page.locator("html")).to_have_attribute("data-offline-ready","true",timeout=30000)
        page.wait_for_function("navigator.serviceWorker.controller !== null")
        page.evaluate("nav('Knowledge')")
        page.locator("#ragImport summary").click()
        page.locator("#ragName").fill("Private offline note")
        page.locator("#ragText").fill("Zorvex reference code is violet 731.")
        page.locator("#ragForm button").click()
        expect(page.locator("#ragDocuments")).to_contain_text("Private offline note")
        assert page.evaluate("SaarthiRag.context('Zorvex').then(x=>x.length)")==0
        context.set_offline(True)
        page.reload(wait_until="domcontentloaded")
        expect(page.locator("#chatComposer #prompt")).to_be_visible()
        expect(page.locator("#status")).to_contain_text("Offline knowledge")
        for question,answer in [("Who is u","Swapnil"),("What is Zorvex?","violet 731"),("What is BM25?","BM25 ranks"),("zzzzunknownxyz","No matching local passages")]:
            page.locator("#prompt").fill(question)
            page.locator("#send").click()
            expect(page.locator(".message.assistant").last).to_contain_text(answer)
        assert not errors,errors
        context.close()
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
