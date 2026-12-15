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
            def fixture_chat(route):
                import json
                payload=route.request.post_data_json
                assert payload["stream"] is True
                if "escalation target" in payload["message"]:
                    assert len(payload["rag"])==1 and payload["rag"][0]["title"]=="Fixture policy"
                else:
                    assert payload["rag"]==[]
                events=[{"type":"plan","intent":"Chat","steps":["Select model","Generate answer","Validate stream"]},{"type":"attempt","provider":"openrouter","model":"openrouter/free"},{"type":"delta","text":"Test "},{"type":"delta","text":"response"},{"type":"done","reply":"Test response","provider":"openrouter","model":"fixture-model","intent":"Chat","sources":[],"rag":{"passages":[{"id":"R1",**p,"cited":False} for p in payload["rag"]],"citation_status":"no_markers"} if payload["rag"] else None}]
                route.fulfill(status=200,content_type="application/x-ndjson",body="\n".join(json.dumps(x) for x in events)+"\n")
            page.route("**/api/chat",fixture_chat)
            page.goto("http://127.0.0.1:8765/")
            expect(page.locator("#intro")).to_be_visible()
            expect(page.locator("#introTitle")).to_have_text("Welcome to SAARTHI",timeout=5000)
            page.locator("#introNext").click()
            expect(page.locator("#introTitle")).to_have_text("Remember what matters")
            page.locator("#introNext").click()
            page.locator("#introNext").click()
            expect(page.locator("#intro")).not_to_be_visible()
            expect(page.locator("#chatComposer #prompt")).to_be_visible()
            expect(page.locator("#chatWelcome")).to_be_visible()
            expect(page.locator("#home")).to_have_count(0)
            expect(page.locator("#celestialWorkspaceGrid")).to_have_count(0)
            expect(page.locator("#nav")).to_have_count(0)
            expect(page.locator("#bottomNav button")).to_have_count(3)
            assert page.locator("#bottomNav button").all_text_contents()==["Chat","Workspace","Settings"]
            expect(page.locator("#status")).to_be_visible()
            page.evaluate("document.fonts.ready")
            assert page.evaluate("async()=>{const f=await document.fonts.load('16px Saarthi Devanagari','ज्ञान');return f.length>0&&document.fonts.check('16px Saarthi Devanagari','ज्ञान')}")
            assert page.locator("#send").evaluate("(e)=>e.getBoundingClientRect().bottom") <= viewport["height"]
            assert page.locator("#prompt").evaluate("(e)=>e.getBoundingClientRect().width") > 200
            for control in ["#composerCommand","#senseAttach","#send"]:
                assert page.locator(control).evaluate("(e)=>e.getBoundingClientRect().width")>=48,control
            assert page.locator("#chatArtwork").evaluate("(img)=>img.complete&&img.naturalWidth>0")
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            assert page.locator("#composer").evaluate("(e)=>getComputedStyle(e).backdropFilter")=="blur(20px)"
            page.locator("#prompt").fill("a draft")
            assert page.locator("#composer").get_attribute("data-draft")=="true"
            page.locator("#prompt").fill("")
            assert page.locator("#composer").get_attribute("data-draft")=="false"
            expect(page.locator("#celestialCanvas")).to_have_count(0)
            assert page.locator("#chatArtwork").get_attribute("src")=="/assets/brand-emblem.webp"
            assert page.locator("html").get_attribute("data-appearance")=="light"
            assert page.locator("body").evaluate("(e)=>getComputedStyle(e).backgroundColor")=="rgb(245, 246, 247)"
            assert page.locator(".brand-presence").evaluate("(e)=>getComputedStyle(e).animationName")=="none"
            page.emulate_media(reduced_motion="no-preference")
            assert page.locator(".brand-presence").evaluate("(e)=>getComputedStyle(e).animationName")=="porcelain-arrival"
            page.emulate_media(reduced_motion="reduce")
            page.locator("#themeToggle").click()
            assert page.locator("html").get_attribute("data-appearance")=="dark"
            assert page.locator("body").evaluate("(e)=>getComputedStyle(e).backgroundColor")=="rgb(21, 25, 28)"
            page.reload()
            assert page.locator("html").get_attribute("data-appearance")=="dark"
            page.locator("#themeToggle").click()
            assert page.locator("html").get_attribute("data-appearance")=="light"
            page.locator('#bottomNav button[data-mode="Workspace"]').click()
            expect(page.locator("#workspace")).to_be_visible()
            page.locator('#workspaceTabs button[data-mode="Planning"]').click()
            expect(page.locator("#planning")).to_be_visible()
            page.locator('#workspaceTabs button[data-mode="Code"]').click()
            expect(page.locator("#code")).to_be_visible()
            page.locator('#bottomNav button[data-mode="Settings"]').click()
            page.locator("#manageMemory").click()
            expect(page.locator("#memory")).to_be_visible()
            page.locator("#openKnowledge").click()
            expect(page.locator("#knowledge")).to_be_visible()
            page.locator("#ragImport summary").click()
            page.locator("#ragName").fill("Fixture policy")
            page.locator("#ragText").fill("The fictional escalation target is 17 minutes. Escalate via the approved route.")
            page.locator("#ragApprove").check()
            page.locator("#ragForm button").click()
            expect(page.locator("#ragDocuments")).to_contain_text("Fixture policy")
            page.locator("#ragQuery").fill("escalation target")
            page.locator("#ragSearch").click()
            expect(page.locator("#ragResults")).to_contain_text("17 minutes")
            page.locator("#ragEnabled").check()
            assert page.evaluate("SaarthiRag.context('escalation target')[0].text").startswith("The fictional")
            assert page.evaluate("SaarthiRag.context('unmatched xyz').length")==0
            page.locator("#contextBackButton").click()
            expect(page.locator("#memory")).to_be_visible()
            page.locator("#contextBackButton").click()
            expect(page.locator("#settings")).to_be_visible()
            for screen in ["Memory","Research","Planning","Code","Workspace","Knowledge","Settings"]:
                page.evaluate("(name)=>nav(name)",screen)
                head=page.locator("section.workspace:not([hidden])").locator(".studio-head,.knowledge-header")
                expect(head).to_be_visible()
                assert head.evaluate("(e)=>getComputedStyle(e).borderBottomStyle")=="solid"
                assert head.evaluate("(e)=>getComputedStyle(e).borderTopWidth")=="0px"
                assert head.evaluate("(e)=>getComputedStyle(e).backgroundColor")=="rgba(0, 0, 0, 0)"
                assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"),screen
            page.evaluate("nav('Chat')")
            expect(page.locator("#chatWelcome")).to_be_visible()
            expect(page.locator(".conversation-head")).not_to_be_visible()
            expect(page.locator("#suggestions button")).to_have_count(2)
            expect(page.locator(".brand-presence #chatArtwork")).to_be_visible()
            expect(page.locator("#suggestions .starter-icon")).to_have_count(2)
            expect(page.locator("#celestialProviderNotice")).to_be_visible()
            page.locator("#celestialProviderDismiss").click()
            expect(page.locator("#celestialProviderNotice")).not_to_be_visible()
            expect(page.locator("#status")).to_be_visible()
            assert page.locator("#send").evaluate("(e)=>e.getBoundingClientRect().bottom") <= viewport["height"]
            page.evaluate("nav('Chat')")
            if viewport["width"] < 721:
                page.locator("#menu").click()
                expect(page.locator("#sidebar")).to_have_class("open")
                expect(page.locator("#drawerBackdrop")).to_be_visible()
                assert page.locator("#bottomNav").evaluate("(e)=>getComputedStyle(e).borderRadius")=="23px"
                assert page.locator("#sidebar").evaluate("(e)=>getComputedStyle(e).backdropFilter")=="blur(24px)"
                page.locator("#drawerClose").click()
                expect(page.locator("#drawerBackdrop")).not_to_be_visible()
                assert not page.locator("#main").evaluate("(node)=>node.inert")
            page.locator("#composerCommand").click()
            expect(page.locator("#commandDialog")).to_be_visible()
            page.locator("#commandSearch").fill("Research references")
            page.locator("#commandResults button").click()
            expect(page.locator("#research")).to_be_visible()
            page.locator("#contextBackButton").click()
            expect(page.locator("#conversation")).to_be_visible()
            page.locator("#senseAttach").click()
            expect(page.locator("#senseDialog")).to_be_visible()
            page.locator("#senseFile").set_input_files({"name":"sample.txt","mimeType":"text/plain","buffer":b"Local evidence"})
            expect(page.locator("#sensePreview")).to_contain_text("Local evidence")
            page.locator("#senseInsert").click()
            expect(page.locator("#prompt")).to_have_value(__import__("re").compile("Local evidence"))
            page.locator("#prompt").fill("draft survives refresh")
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible()
            expect(page.locator("#prompt")).to_have_value("draft survives refresh")
            page.locator("#prompt").fill("What is the escalation target?")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("Test response")
            expect(page.locator(".assistant-author")).to_contain_text("SAARTHI")
            expect(page.locator(".assistant-author")).to_contain_text("fixture-model")
            expect(page.locator(".rag-evidence summary")).to_contain_text("1 retrieved passages")
            expect(page.locator(".bodh-stream")).to_have_count(0)
            expect(page.locator("#chatComposer #prompt")).to_be_visible()
            assert page.locator("#chatComposer").evaluate("(e)=>getComputedStyle(e).position")=="sticky"
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            expect(page.locator("#jumpLatest")).to_have_count(1)
            page.locator("#threadActions").click()
            page.locator("#renameThread").fill("Renamed conversation")
            page.get_by_role("button",name="Save title").click()
            expect(page.locator("#threadTitle")).to_have_text("Renamed conversation")
            page.locator("#threadActions").click()
            page.get_by_role("button",name="Pin conversation",exact=True).click()
            expect(page.locator("#history")).to_contain_text("Pinned")
            page.locator('#bottomNav button[data-mode="Workspace"]').click()
            page.locator('#bottomNav button[data-mode="Chat"]').click()
            expect(page.locator("#threadTitle")).to_have_text("Renamed conversation")
            expect(page.locator(".message.assistant")).to_contain_text("Test response")
            page.evaluate("nav('Chat')")
            if viewport["width"] < 721: page.locator("#menu").click()
            expect(page.locator("#history")).to_contain_text("Renamed conversation")
            page.locator("#history button").first.click()
            expect(page.locator(".message.assistant")).to_contain_text("Test response")
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible(timeout=5000)
            page.locator('#bottomNav button[data-mode="Settings"]').click()
            page.locator("#manageMemory").click()
            page.locator("#memoryInput").fill("Test memory")
            page.locator("#saveMemory").click()
            expect(page.locator("#memoryList")).to_contain_text("Test memory")
            page.locator("#memoryList").get_by_role("button",name="Edit",exact=True).click()
            page.locator("#memoryInput").fill("Edited memory")
            page.locator("#saveMemory").click()
            expect(page.locator("#memoryList")).to_contain_text("Edited memory")
            page.evaluate("nav('Planning')")
            page.locator("#planGoal").fill("Test plan")
            page.locator("#planForm button").click()
            page.get_by_role("textbox",name="New milestone").fill("Build")
            page.locator(".plan-card").get_by_role("button",name="Add",exact=True).click()
            page.get_by_role("checkbox",name="Build").check()
            expect(page.locator(".plan-card")).to_contain_text("1 / 1 COMPLETE")
            page.evaluate("nav('Code')")
            page.locator("#codeEditor").fill("print(123)")
            page.evaluate("nav('Research')")
            page.route("**/api/research",lambda route:route.fulfill(status=200,content_type="application/json",body='{"ok":true,"sources":[{"title":"Test article","extract":"Example evidence","url":"https://en.wikipedia.org/wiki/Test"}]}'))
            page.locator("#researchQuery").fill("test")
            page.locator("#researchSearch").click()
            expect(page.locator("#researchResults")).to_contain_text("Example evidence")
            page.evaluate("nav('Workspace')")
            page.locator("#projectName").fill("My project")
            page.locator("#projectNote").fill("Notes")
            page.locator("#saveProject").click()
            expect(page.locator("#projects")).to_contain_text("My project")
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible(timeout=5000)
            page.evaluate("nav('Code')")
            expect(page.locator("#codeEditor")).to_have_value("print(123)")
            page.evaluate("nav('Settings')")
            page.locator("#artworkFile").set_input_files({"name":"art.png","mimeType":"image/png","buffer":__import__("base64").b64decode("iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAIAAAD8GO2jAAAALUlEQVR4nGM8MduNgZaAiaamj1owasGoBaMWjFowasGoBaMWjFowasGoBVQEAK+rAengZsDtAAAAAElFTkSuQmCC")})
            expect(page.locator("#artworkStatus")).to_contain_text("Personal artwork saved")
            assert page.locator("html").get_attribute("data-custom-art")=="true"
            assert page.locator("#chatArtwork").get_attribute("src").startswith("data:image/png;")
            page.locator("#resetArtwork").click()
            assert page.locator("html").get_attribute("data-custom-art") is None
            assert page.locator("#chatArtwork").get_attribute("src").endswith("/assets/brand-emblem.webp")
            page.locator("#senseCheck").click()
            # Exercise actual WebCrypto vault on both viewports, without real provider credentials.
            fake_key="sk-or-v1-"+"b"*64
            page.locator("#bodhOR").fill(fake_key)
            page.locator("#bodhApply").click()
            expect(page.locator("#bodhProviderStatus")).to_contain_text("Session keys active")
            expect(page.locator("#bodhOR")).to_have_value("")
            page.locator("#bodhProviders details summary").click()
            page.locator("#bodhPass").fill("test-passphrase-123")
            page.locator("#bodhSave").click()
            expect(page.locator("#bodhProviderStatus")).to_contain_text("Encrypted vault saved")
            assert page.evaluate("(key)=>!JSON.stringify(localStorage).includes(key)",fake_key)
            page.reload()
            page.evaluate("nav('Settings')")
            page.locator("#bodhProviders details summary").click()
            page.locator("#bodhPass").fill("incorrect-passphrase")
            page.locator("#bodhUnlock").click()
            expect(page.locator("#bodhProviderStatus")).to_contain_text("Vault unlock failed")
            page.locator("#bodhPass").fill("test-passphrase-123")
            page.locator("#bodhUnlock").click()
            expect(page.locator("#bodhProviderStatus")).to_contain_text("Session keys active")
            page.locator("#bodhClear").click()
            expect(page.locator("#bodhProviderStatus")).to_contain_text("Session and saved keys cleared")
            assert page.evaluate("localStorage.getItem('saarthi.bodh.encrypted.v1')===null")
            page.locator("#senseCheck").click()
            expect(page.locator("#senseDiagnostics")).to_contain_text("Backend")
            expect(page.locator("#senseDiagnostics")).to_contain_text("AI provider")
            page.locator("#languagePref").select_option("mr")
            page.locator("#tonePref").select_option("professional")
            page.locator("#motionPref").select_option("off")
            assert page.locator("html").get_attribute("data-motion")=="off"
            page.evaluate("nav('Chat')")
            calls=[]
            page.on("request",lambda r:calls.append(r.url) if r.url.endswith("/api/chat") else None)
            page.locator("#prompt").fill("/calc 12*(5+3)")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("96")
            expect(page.locator(".local-origin")).to_contain_text("NO AI REQUEST")
            assert not calls,calls
            page.locator("#composerCommand").click()
            expect(page.locator("#commandDialog")).to_be_visible()
            page.locator("#commandSearch").fill("Calculator")
            expect(page.locator("#commandResults button")).to_have_count(1)
            page.locator("#closeCommand").click()
            page.evaluate("nav('Chat')")
            page.locator("#prompt").fill("/find Edited")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("Edited memory")
            assert not calls,calls
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible(timeout=5000)
            page.evaluate("nav('Settings')")
            expect(page.locator("#languagePref")).to_have_value("mr")
            assert page.evaluate("window.SaarthiBrain.calculate('2+3*4')")=="14"
            assert "Respond in natural Marathi" in page.evaluate("window.SaarthiBrain.prepare('test').message")
            page.evaluate("nav('Knowledge')")
            page.locator("#factForm").locator("xpath=..").evaluate("(node)=>node.open=true")
            page.locator("#factSubject").fill("SAARTHI")
            page.locator("#factObject").fill("Personal assistant")
            page.locator("#factEvidence").fill("User-defined purpose")
            page.locator("#factForm button").click()
            expect(page.locator("#knowledgeDetail")).to_contain_text("User-defined purpose")
            page.locator("#knowledgeQuery").fill("SAARTHI")
            expect(page.locator("#knowledgeResults")).to_contain_text("SAARTHI")
            page.evaluate("nav('Chat')")
            page.locator("#prompt").fill("What is 18 times 7?")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("126")
            assert not calls,calls
            page.evaluate("nav('Chat')")
            page.once("dialog",lambda d:d.accept())
            page.locator("#prompt").fill("/plan Senses milestone | Read | Verify")
            page.locator("#send").click()
            expect(page.locator(".message.assistant")).to_contain_text("Created plan")
            page.evaluate("nav('Planning')")
            expect(page.locator("#plans")).to_contain_text("Senses milestone")
            assert not calls,calls
            page.reload()
            expect(page.locator("#intro")).not_to_be_visible(timeout=5000)
            page.evaluate("nav('Knowledge')")
            expect(page.locator("#knowledgeResults")).to_contain_text("Personal assistant")
            assert not errors,errors
            context.close()
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
