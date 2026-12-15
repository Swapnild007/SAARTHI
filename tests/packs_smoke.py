"""Real browser: pack import, atomic update/rollback, privacy, backup and offline reload."""
import json,subprocess,sys,time,urllib.request
from playwright.sync_api import sync_playwright,expect
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8768"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen("http://127.0.0.1:8768/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed")
    with sync_playwright() as p:
        browser=p.chromium.launch()
        context=browser.new_context(viewport={"width":390,"height":844},reduced_motion="reduce")
        page=context.new_page()
        page.on("dialog",lambda dialog:dialog.accept())
        page.goto("http://127.0.0.1:8768/")
        page.locator("#skipIntro").click()
        expect(page.locator("html")).to_have_attribute("data-offline-ready","true",timeout=30000)
        page.wait_for_function("navigator.serviceWorker.controller !== null")
        assert page.evaluate("SaarthiRag.ready")
        def fixture(version=1,text="Quorvix astronomy value 182."):
            return {"format":"saarthi-knowledge-pack","schema":1,"id":"fixture","title":"Science fixture","version":version,"documents":[{"id":"astronomy","title":"Astronomy fixture","text":text,"approved":True,"attribution":{"author":"Fixture author","license":"CC0-1.0","source":"Synthetic test"}}]}
        page.evaluate("nav('Knowledge')")
        page.locator("#packManager summary").click()
        page.locator("#packFile").set_input_files({"name":"fixture.json","mimeType":"application/json","buffer":json.dumps(fixture()).encode()})
        expect(page.locator("#packInstall")).to_be_enabled()
        page.locator("#packInstall").click()
        expect(page.locator("#packList")).to_contain_text("Science fixture")
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x[0].attribution.author)")=="Fixture author"
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix',{cloud:true}).then(x=>x.length)")==0
        page.evaluate("SaarthiKnowledgeStore.approve('pack:fixture:astronomy',true)")
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix',{cloud:true}).then(x=>x.length)")==1
        page.evaluate("(p)=>SaarthiKnowledgeStore.ingest(p)",fixture(2,"Quorvix astronomy value 299."))
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x[0].text)")=="Quorvix astronomy value 299."
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix',{cloud:true}).then(x=>x.length)")==0
        assert page.evaluate("async p=>{try{await SaarthiKnowledgeStore.ingest(p);return false}catch{return true}}",fixture())
        page.evaluate("SaarthiKnowledgeStore.add({id:'other',title:'Other',text:'duplicate body',approved:false})")
        assert page.evaluate("async p=>{try{await SaarthiKnowledgeStore.ingest(p);return false}catch{return true}}",fixture(3,"duplicate body"))
        assert page.evaluate("SaarthiKnowledgeStore.packs().then(x=>x[0].version)")==2
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x[0].text)")=="Quorvix astronomy value 299."
        backup=page.evaluate("SaarthiKnowledgeStore.backup()")
        assert page.evaluate("(p)=>SaarthiKnowledgeStore.ingest(p).then(x=>x.skipped)",{"format":"saarthi-knowledge-backup","version":1,"documents":backup})==2
        context.set_offline(True)
        page.reload(wait_until="domcontentloaded")
        expect(page.locator("#prompt")).to_be_visible()
        page.locator("#prompt").fill("/kb quorvix")
        page.locator("#send").click()
        expect(page.locator(".message.assistant").last).to_contain_text("299")
        expect(page.locator(".message.assistant").last).to_contain_text("Fixture author")
        page.evaluate("SaarthiKnowledgeStore.removePack('fixture')")
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x.length)")==0
        result=page.evaluate("(p)=>SaarthiKnowledgeStore.ingest(p)",{"format":"saarthi-knowledge-backup","version":1,"documents":backup})
        assert result["added"]==1 and result["skipped"]==1
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix',{cloud:true}).then(x=>x.length)")==0
        page.evaluate("SaarthiRag.clear()")
        assert page.evaluate("SaarthiKnowledgeStore.packs().then(x=>x.length)")==0
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
