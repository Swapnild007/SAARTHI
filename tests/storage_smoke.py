"""Real browser database tests: migration, persistence, retrieval, approval and deletion."""
import subprocess,sys,time,urllib.request
from playwright.sync_api import sync_playwright,expect
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8767"])
try:
    for _ in range(80):
        try:
            urllib.request.urlopen("http://127.0.0.1:8767/api/health",timeout=1)
            break
        except OSError:time.sleep(.2)
    else:raise RuntimeError("server failed")
    with sync_playwright() as p:
        browser=p.chromium.launch()
        context=browser.new_context(service_workers="block",viewport={"width":390,"height":844})
        page=context.new_page()
        page.add_init_script("""if(!localStorage.getItem('storage-fixture')){localStorage.setItem('storage-fixture','1');localStorage.setItem('saarthi.krishna.v1',JSON.stringify({threads:[],memories:[],projects:[],ragEnabled:true,ragDocuments:[{id:'legacy',title:'Legacy note',text:'Legacy quorvix value is 219.',approved:false}]}))}""")
        page.goto("http://127.0.0.1:8767/")
        page.locator("#skipIntro").click()
        assert page.evaluate("SaarthiRag.ready")
        assert page.evaluate("SaarthiKnowledgeStore.list().then(x=>x.length)")==1
        assert page.evaluate("JSON.parse(localStorage.getItem('saarthi.krishna.v1')).ragDocuments===undefined")
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x[0].text)")=="Legacy quorvix value is 219."
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix',{cloud:true}).then(x=>x.length)")==0
        page.evaluate("SaarthiKnowledgeStore.approve('legacy',true)")
        assert page.evaluate("SaarthiRag.context('quorvix').then(x=>x.length)")==1
        page.evaluate("""async()=>{for(let i=0;i<100;i++)await SaarthiKnowledgeStore.add({id:'test-'+i,title:'Synthetic source '+i,text:'Reference '+i+' '+('science mathematics '.repeat(300))+' distinctterm'+i,approved:false})}""")
        assert page.evaluate("SaarthiKnowledgeStore.list().then(x=>x.length)")==101
        assert page.evaluate("SaarthiKnowledgeStore.search('distinctterm99').then(x=>x[0].docId)")=="test-99"
        assert page.evaluate("SaarthiKnowledgeStore.backup().then(x=>x.reduce((n,d)=>n+d.text.length,0))")>500000
        assert page.evaluate("""async()=>{try{await SaarthiKnowledgeStore.add({id:'dup',title:'Duplicate',text:'Legacy quorvix value is 219.',approved:false});return false}catch(e){return /already exists/.test(e.message)}}""")
        page.reload()
        assert page.evaluate("SaarthiRag.ready")
        assert page.evaluate("SaarthiKnowledgeStore.list().then(x=>x.length)")==101
        page.evaluate("nav('Knowledge')")
        expect(page.locator("#ragDocuments .rag-source")).to_have_count(20)
        page.locator("#ragNext").click()
        expect(page.locator("#ragPage")).to_contain_text("Page 2")
        page.locator("#ragFilter").fill("Legacy note")
        expect(page.locator("#ragDocuments .rag-source")).to_have_count(1)
        page.evaluate("SaarthiKnowledgeStore.remove('legacy')")
        assert page.evaluate("SaarthiKnowledgeStore.search('quorvix').then(x=>x.length)")==0
        page.evaluate("SaarthiRag.clear()")
        assert page.evaluate("SaarthiKnowledgeStore.list().then(x=>x.length)")==0
        context.close()
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
