"""Offline desktop check for TV remote focus, back, search and D-pad scroll polish.

Uses only the packaged local assets with a fake native bridge. No network, APK,
Android device or media playback claim. Run: python scripts/check_ui_source_polish.py
"""
import json
from pathlib import Path
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
items = [{"id": "movie:" + str(i), "title": "测试片" + str(i), "type": "movies",
          "date": "2020", "genre": "电影", "country": "CN"} for i in range(55)]
doc = {"schema": 1, "version": "1.0.0-debug", "items": items, "featured": ["movie:0"],
       "rails": [{"id": "row", "title": "测试行", "ids": [x["id"] for x in items]}],
       "library": {"favorites": [], "history": []}}
bridge = r"""
(()=>{
const doc=__MODEL__;
window.testSettings={defaults:{aspect:0,speed:0,caption:0,size:0},cache:'idle',
 update:{state:'new',version:'1.1.0',size:7340032,notes:__NOTES__,url:'https://example.invalid/test.apk'}};
window.LiteFlixTV={
 bootstrap:()=>JSON.stringify(doc),library:()=>JSON.stringify(doc.library),
 episodes:()=>'["s1:e1"]',play:()=>true,openOfficialPage:()=>false,
 toggleFavorite:()=>true,forgetHistory:()=>true,
 settings:()=>JSON.stringify(testSettings),sourceHealth:()=>JSON.stringify([{siteId:'ffzy',failStreak:1,disableCount:0,permanent:false,disabledUntil:0}]),cycleDefault:()=>true,
 checkUpdate:()=>true,clearCatalogCache:()=>true,refresh:()=>true
};})();
"""

def state(page):
    return page.evaluate("window.LiteFlixTVHome.diagnostics()")

def press(page, *keys):
    for key in keys:
        page.keyboard.press(key)

with sync_playwright() as p:
    browser = p.chromium.launch(channel="chrome", headless=True)
    results = {}
    for width, height in ((1280, 720), (1920, 1080)):
        page = browser.new_page(viewport={"width": width, "height": height}, locale="zh-CN")
        requests, errors = [], []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.route("http**://**/*", lambda r: (requests.append(r.request.url), r.abort())[-1])
        page.add_init_script(bridge.replace("__MODEL__", json.dumps(doc, ensure_ascii=True))
                             .replace("__NOTES__", json.dumps("更新说明" * 600, ensure_ascii=False)))
        url = (root / "app/src/main/assets/index.html").as_uri()

        # 1) Paged grid card focus survives Back to nav and Right re-entry.
        page.goto(url)
        page.locator(".hero").wait_for()
        press(page, "ArrowUp", "ArrowLeft", "ArrowDown", "ArrowRight")
        assert state(page)["screen"] == "movies", state(page)
        press(page, "ArrowDown", "ArrowRight", "ArrowRight")
        assert state(page)["active"] == "movies|movie:2", state(page)
        press(page, "Escape")
        assert state(page)["area"] == "nav", state(page)
        press(page, "ArrowRight")
        assert state(page)["active"] == "movies|movie:2", state(page)
        assert state(page)["group"] == "movies-0", state(page)

        # 2) Down from the search input focuses the first result, not column 1.
        page.goto(url)
        page.locator(".hero").wait_for()
        page.evaluate("window.LiteFlixTVHome.key('search')")
        assert state(page)["active"] == "query|keyboard", state(page)
        press(page, "ArrowRight", "ArrowDown")
        assert state(page)["active"] == "results|movie:0", state(page)
        press(page, "ArrowUp")
        assert state(page)["active"] == "query|text", state(page)

        # 3) Back from a child screen while nav has focus returns to its parent tab.
        page.goto(url)
        page.locator(".hero").wait_for()
        press(page, "ArrowUp", "ArrowLeft", "ArrowDown", "ArrowDown", "ArrowDown",
              "ArrowDown", "ArrowDown", "ArrowRight")
        assert state(page)["screen"] == "mine", state(page)
        press(page, "ArrowRight", "ArrowRight", "Enter")
        assert state(page)["screen"] == "settings", state(page)
        assert "ffzy" in page.locator(".sync-health").text_content()
        press(page, "ArrowLeft")
        assert state(page)["area"] == "nav", state(page)
        press(page, "Escape")
        assert state(page)["screen"] == "mine", state(page)
        assert state(page)["active"] == "mine|settings", state(page)

        # 4) D-pad can scroll to long release notes below the last focusable button.
        press(page, "Enter")
        assert state(page)["screen"] == "settings", state(page)
        for _ in range(40):
            page.keyboard.press("ArrowDown")
        info = page.evaluate("""()=>{const v=document.querySelector('#view');
            const note=document.querySelector('.release-copy');
            return {scrollTop:v.scrollTop,releaseBottom:note&&note.getBoundingClientRect().bottom,
                    viewBottom:v.getBoundingClientRect().bottom,active:v.ownerDocument.activeElement.dataset.focusKey};}""")
        assert info["scrollTop"] > 100, info
        assert info["releaseBottom"] <= info["viewBottom"] + 2, info
        assert info["active"] == "settings|version", info

        assert not requests and not errors, (requests, errors)
        results[str(width)] = {"gridFocus": True, "searchDownFirst": True, "childBack": True,
                               "settingsScroll": info["scrollTop"], "errors": 0, "requests": 0}
        page.close()
    browser.close()
print(json.dumps(results, indent=2))
