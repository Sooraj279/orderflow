"""CI acceptance test for a fresh Compose stack. Captures both desktop and mobile."""
import re
from playwright.sync_api import sync_playwright, expect


with sync_playwright() as runtime:
    browser = runtime.chromium.launch(channel="chrome")
    page = browser.new_page(viewport={"width": 1440, "height": 1050})
    page.set_default_timeout(12000)
    page.goto("http://127.0.0.1:8080")
    expect(page.get_by_text("In sync", exact=True)).to_be_visible(timeout=12000)

    def click(label):
        page.get_by_role("button", name=re.compile(label)).click()

    click("Pause projector")
    expect(page.get_by_text("Paused", exact=True)).to_be_visible()
    for product in ("Espresso", "Matcha", "Flat white"):
        click(product)
        click("Place order")
        expect(page.get_by_role("status")).to_contain_text("accepted")
    expect(page.get_by_text("No projected orders yet")).to_be_visible()
    click("Resume projector")
    expect(page.locator("tbody tr")).to_have_count(3, timeout=12000)
    page.get_by_role("button", name="Cancel", exact=True).first.click()
    expect(page.get_by_text("Cancelled", exact=True)).to_be_visible()
    expect(page.get_by_text("In sync", exact=True)).to_be_visible()
    for width, name in [(1440, "desktop"), (390, "mobile")]:
        page.set_viewport_size({"width": width, "height": 1050})
        assert page.locator("body").bounding_box()["width"] <= width
        assert page.evaluate("document.documentElement.scrollWidth") <= width
        assert page.locator(".table").evaluate("(el) => el.scrollWidth <= el.clientWidth")
        page.screenshot(path=name + ".png", full_page=True)
    browser.close()
