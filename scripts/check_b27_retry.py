from pathlib import Path
import json
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
film = "movie:lf-official-sintel"
example = {"schema": 1, "items": [{"id": film, "title": "Sintel", "type": "movies",
    "boundRoutes": {"s1:e1": 1}}],
    "publisherIds": [film], "featured": [film],
    "rails": [{"id": "publisher", "title": "Official", "ids": [film]}]}

with sync_playwright() as p:
    browser = p.chromium.launch(channel="chrome", headless=True)
    for w, h in [(1280, 720), (1920, 1080)]:
        page = browser.new_page(viewport={"width": w, "height": h})
        requests, errors = [], []
        page.on("pageerror", lambda error: errors.append(str(error)))
        page.route("http**://**/*", lambda route: (requests.append(route.request.url), route.abort())[-1])
        page.add_init_script("window.calls=[];window.accept=false;window.fixture=" + json.dumps(example) +
            ";window.LiteFlixTV={bootstrap:()=>fixture,library:()=>({}),"
            "play:(...args)=>{calls.push(args);return accept;}};")
        page.goto((root / "app/src/main/assets/index.html").as_uri())
        hero = page.locator(".hero")
        hero.wait_for()
        assert hero.locator("h1").inner_text() == "Sintel"
        focus = page.evaluate("LiteFlixTVHome.diagnostics().active")
        assert focus and page.evaluate("LiteFlixTVHome.diagnostics().group") == "hero"
        page.keyboard.press("Enter")
        assert hero.get_by_text("\u6682\u65f6\u4e0d\u80fd\u6253\u5f00\u64ad\u653e\u5668", exact=False).is_visible()
        assert page.evaluate("LiteFlixTVHome.diagnostics().active") == focus
        page.evaluate("window.accept=true")
        page.keyboard.press("Enter")
        assert not hero.get_by_text("\u6682\u65f6\u4e0d\u80fd\u6253\u5f00\u64ad\u653e\u5668", exact=False).is_visible()
        assert page.evaluate("calls") == [[film, "s1:e1"], [film, "s1:e1"]]
        assert page.evaluate("LiteFlixTVHome.diagnostics().active") == focus
        assert not requests and not errors, (requests, errors)
        print(f"{w}x{h}: rejection message, unchanged focus, same-film retry, zero external requests")
        page.close()
    browser.close()

