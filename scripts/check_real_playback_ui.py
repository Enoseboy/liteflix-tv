"""Offline browser check for the real VOD/live playback bridge and Apple TV visual pass.

Uses packaged local assets and a labelled fake native bridge. No network, APK,
Android device or playback claim. Run: python scripts/check_real_playback_ui.py
"""
import json
from pathlib import Path
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
items = [
    {"id": "movie:7", "title": "测试电影", "type": "movies", "date": "2026-01-01",
     "genre": "电影", "country": "CN", "summary": "真实播放链路测试"},
    {"id": "tv:7", "title": "测试剧集", "type": "series", "date": "2026-01-02",
     "genre": "剧集", "country": "CN", "summary": "多集测试"},
    {"id": "live:direct1", "title": "直播测试", "type": "live", "genre": "卫视",
     "routeKind": "DIRECT", "restricted": False, "officialPage": False},
    {"id": "live:page1", "title": "官网测试", "type": "live", "genre": "央视",
     "routeKind": "PAGE", "restricted": False, "officialPage": True},
]
doc = {"schema": 1, "version": "1.0.0-debug", "items": items,
       "featured": ["movie:7"], "rails": [{"id": "row", "title": "推荐", "ids": ["movie:7", "tv:7"]}],
       "library": {"favorites": [], "history": []}}
bridge = r"""
(()=>{
const doc=__MODEL__;
window.calls=[];
window.pending={};
window.LiteFlixTV={
 bootstrap:()=>JSON.stringify(doc),
 library:()=>JSON.stringify(doc.library),
 episodes:id=>id==='tv:7'?'["s1:e1","s1:e2"]':'["s1:e1"]',
 resolvePlayback:(id,ep,req)=>{window.calls.push(['resolve',id,ep,req]);return true;},
 playRoute:(token,index)=>{window.calls.push(['route',token,index]);return true;},
 playLive:id=>{window.calls.push(['live',id]);return true;},
 play:(id,ep)=>{window.calls.push(['play',id,ep]);return true;},
 openOfficialPage:id=>{window.calls.push(['official',id]);return true;},
 toggleFavorite:()=>true,forgetHistory:()=>true,
 settings:()=>JSON.stringify({defaults:{aspect:0,speed:0,caption:0,size:0},cache:'idle',update:{state:'idle'}}),
 cycleDefault:()=>true,checkUpdate:()=>true,clearCatalogCache:()=>true,refresh:()=>true
};})();
"""

def state(page): return page.evaluate("window.LiteFlixTVHome.diagnostics()")
def press(page, *keys):
    for k in keys: page.keyboard.press(k)

with sync_playwright() as p:
    browser = p.chromium.launch(channel="chrome", headless=True)
    result = {}
    for width, height in ((1280, 720), (1920, 1080)):
        page = browser.new_page(viewport={"width": width, "height": height}, locale="zh-CN")
        requests, errors = [], []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.route("http**://**/*", lambda r: (requests.append(r.request.url), r.abort())[-1])
        page.add_init_script(bridge.replace("__MODEL__", json.dumps(doc, ensure_ascii=True)))
        page.goto((root / "app/src/main/assets/index.html").as_uri())
        page.locator(".hero").wait_for()
        # Apple TV style tokens and dark background are applied.
        style = page.evaluate("""()=>{const r=getComputedStyle(document.documentElement);
            const b=getComputedStyle(document.body);return {amber:r.getPropertyValue('--amber').trim(),bg:b.backgroundColor};}""")
        assert style["amber"] == "#ffffff", style
        assert style["bg"] == "rgb(0, 0, 0)", style
        # Real VOD: hero Enter opens detail, play resolves then auto-plays route 0.
        press(page, "Enter")
        assert state(page)["opened"] == "movie:7", state(page)
        assert page.locator("#detail-play").text_content() == "播放正片"
        press(page, "Enter")
        calls = page.evaluate("window.calls")
        resolve = [c for c in calls if c[0] == "resolve"]
        assert resolve and resolve[-1][1:] == ["movie:7", "s1:e1", resolve[-1][3]], calls
        req = resolve[-1][3]
        assert "正在查找播放线路" in page.locator("#detail [role=status]").text_content()
        page.evaluate("req=>window.LiteFlixTVHome.onPlayback(JSON.stringify({requestId:req,itemId:'movie:7',episodeId:'s1:e1',state:'ready',token:'tok1',routes:[{index:0,line:'主线',label:'正片',siteName:'站点A',format:'HLS'},{index:1,line:'备用',label:'正片',siteName:'站点B',format:'MP4'}]}))", req)
        calls = page.evaluate("window.calls")
        assert ["route", "tok1", 0] in calls, calls
        assert page.locator(".detail-route").count() == 2
        # Empty result keeps detail open with retryable message.
        press(page, "Escape")  # close detail
        page.evaluate("LiteFlixTVHome.key('search')")
        page.locator("#query").fill("测试电影")
        page.locator("#search-results .card").first.focus()
        press(page, "Enter")
        assert state(page)["opened"] == "movie:7", state(page)
        press(page, "Enter")
        req2 = [c for c in page.evaluate("window.calls") if c[0] == "resolve"][-1][3]
        page.evaluate("req=>window.LiteFlixTVHome.onPlayback(JSON.stringify({requestId:req,itemId:'movie:7',episodeId:'s1:e1',state:'empty'}))", req2)
        assert "暂未找到可用线路" in page.locator("#detail [role=status]").text_content()
        press(page, "Escape")
        # Live direct channel opens native live player by id only.
        page.evaluate("LiteFlixTVHome.key('search')")
        page.locator("#query").fill("直播测试")
        page.locator("#search-results .card").first.focus()
        press(page, "Enter")
        assert state(page)["opened"] == "live:direct1", state(page)
        assert page.locator("#detail-play").text_content() == "播放直播"
        press(page, "Enter")
        assert ["live", "live:direct1"] in page.evaluate("window.calls")
        assert not requests and not errors, (requests, errors)
        result[str(width)] = {"vodResolveRoute": True, "emptyRetryState": True, "liveDirect": True,
                              "appleTvStyle": True, "errors": 0, "requests": 0}
        page.close()
    browser.close()
print(json.dumps(result, indent=2))
