"""Optional real hardware acceptance; downloads model artifacts explicitly. Run on a WebGPU-capable machine.
Start SAARTHI locally on port 8000 first. No mocked model output."""
from playwright.sync_api import sync_playwright,expect
with sync_playwright() as p:
    browser=p.chromium.launch(headless=False)
    context=browser.new_context()
    page=context.new_page()
    page.on("dialog",lambda d:d.accept())
    cloud=[]
    page.on("request",lambda r:cloud.append(r.url) if "/api/chat" in r.url else None)
    page.goto("http://127.0.0.1:8000/")
    page.locator("#skipIntro").click()
    expect(page.locator("html")).to_have_attribute("data-offline-ready","true",timeout=60000)
    page.evaluate("nav('Settings')")
    page.locator("#localInstall").click()
    expect(page.locator("#localStatus")).to_contain_text("Model loaded",timeout=900000)
    context.set_offline(True)
    page.reload(wait_until="domcontentloaded")
    page.evaluate("nav('Settings')")
    page.locator("#localLoad").click()
    expect(page.locator("#localStatus")).to_contain_text("Model loaded",timeout=180000)
    page.evaluate("nav('Chat')")
    page.locator("#prompt").fill("Write a short original story about a green lantern and a bird.")
    page.locator("#send").click()
    expect(page.locator(".message.assistant").last).to_contain_text("Device AI",timeout=180000)
    assert len(page.locator(".rich-answer").last.inner_text().strip())>10
    assert not cloud,cloud
    print("REAL OFFLINE MODEL GENERATED:",page.locator(".rich-answer").last.inner_text())
    browser.close()
