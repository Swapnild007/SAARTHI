"""Render the exact UI in Chromium; no provider calls or external user data."""
import base64, json, subprocess, sys, time, urllib.request
from playwright.sync_api import sync_playwright
server=subprocess.Popen([sys.executable,"-m","uvicorn","app:app","--host","127.0.0.1","--port","8765"])
try:
    for _ in range(60):
        try:
            urllib.request.urlopen("http://127.0.0.1:8765/api/health",timeout=1)
            break
        except OSError:
            time.sleep(.2)
    with sync_playwright() as p:
        browser=p.chromium.launch()
        for label,viewport in [("mobile",{"width":390,"height":844}),("desktop",{"width":1280,"height":800})]:
            context=browser.new_context(viewport=viewport,reduced_motion="reduce",device_scale_factor=1)
            page=context.new_page()
            page.goto("http://127.0.0.1:8765/")
            page.locator("#skipIntro").click()
            page.evaluate("document.fonts.ready")
            for screen in ["Home","Chat","Code","Research","Settings"]:
                page.evaluate("(name)=>nav(name)",screen)
                if screen=="Chat":
                    page.evaluate("window.SaarthiBrain.localReply('/calc 12*8','## Calculation\\n12 × 8 = **96**')")
                page.evaluate("document.activeElement.blur()")
                page.evaluate("window.scrollTo(0,0)")
                page.wait_for_timeout(300)
                bounds=page.evaluate("""() => {
                    const rect=id=>{const e=document.querySelector(id);if(!e||!e.getClientRects().length)return null;const r=e.getBoundingClientRect();return {x:Math.round(r.x),y:Math.round(r.y),w:Math.round(r.width),h:Math.round(r.height),bottom:Math.round(r.bottom)}};
                    return {viewport:innerHeight,overflow:document.documentElement.scrollWidth>innerWidth,prompt:rect('#prompt'),send:rect('#send'),hero:rect('.hero'),nav:rect('#bottomNav')};
                }""")
                key=label+"-"+screen.lower()
                print("REVIEW_METRICS "+key+" "+json.dumps(bounds),flush=True)
                raw=page.screenshot(type="jpeg",quality=40,animations="disabled")
                encoded=base64.b64encode(raw).decode()
                for i in range(0,len(encoded),6000):
                    print("REVIEW_IMAGE "+key+" "+str(i//6000)+" "+encoded[i:i+6000],flush=True)
            context.close()
        browser.close()
finally:
    server.terminate()
    server.wait(timeout=10)
