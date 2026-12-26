"""Chromium test of actual APK UI assets; synthetic bridge; no device or media network."""
import json
from pathlib import Path
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parents[1]
doc={"schema":1,"version":"1.0.0-debug","items":[{"id":"movie:1","title":"Example","type":"movies"},{"id":"tv:2","title":"Series","type":"series"}],"featured":["movie:1"],"rails":[{"id":"r","title":"Example row","ids":["movie:1"]}],"catalogStatus":{"catalog":{"bundled":True,"count":1}},"embeddedEvidence":[{"id":"nasa-svs-14319-concert","title":"Cosmic Cycles 3: Earth as Art","artwork":{"file":"art/nasa-earth-concert.jpg","width":3840,"height":2160,"credit":"NASA SVS"},"services":2,"width":1920,"height":1080,"deviceAccepted":False,"silent":True},{"id":"nasa-svs-4893-shadow","title":"Shadows near the Moon’s South Pole","artwork":{"file":"art/nasa-south-pole.jpg","width":1920,"height":1080,"credit":"NASA SVS / Ernie Wright"},"services":1,"width":1920,"height":1080,"deviceAccepted":False,"silent":True}],"library":{"wishes":[],"favorites":[],"history":[{"itemId":"tv:2","episodeId":"s1:e1","durationMs":60000,"positionMs":60000,"completed":True}]}}
bridge="""(()=>{let model=MODEL;window.debugCalls=[];window.LiteFlixTV={playEvidenceDebug:id=>{window.debugCalls.push(id);return true},bootstrap:()=>JSON.stringify(model),library:()=>JSON.stringify(model.library),episodes:id=>id==="tv:2"?'["s1:e1","s1:e2"]':'["s1:e1"]',toggleWish:id=>{let a=model.library.wishes;model.library.wishes=a.includes(id)?a.filter(x=>x!==id):[...a,id];return true},toggleFavorite:()=>true,settings:()=>'{}',sourceHealth:()=>'[]',refresh:()=>true};})();""".replace("MODEL",json.dumps(doc))
def k(p,*ks):
 for x in ks:p.keyboard.press(x)
def d(p):return p.evaluate("window.LiteFlixTVHome.diagnostics()")
with sync_playwright() as pw:
 b=pw.chromium.launch(channel="chrome",headless=True)
 for w,h in [(1280,720),(1920,1080),(3840,2160)]:
  p=b.new_page(viewport={"width":w,"height":h})
  errors=[];requests=[]
  p.on("pageerror",lambda e:errors.append(str(e)))
  p.route("http**://**/*",lambda r:(requests.append(r.request.url),r.abort())[-1])
  p.add_init_script(bridge);p.goto((root/"app/src/main/assets/index.html").as_uri())
  p.locator(".hero").wait_for()
  k(p,"Enter")
  assert p.locator("#detail-wish").count()==1
  k(p,"ArrowRight","ArrowRight","Enter")
  assert p.locator("#detail-wish").get_attribute("aria-pressed")=="true",d(p)
  k(p,"Escape")
  assert not p.locator("#detail").is_visible()
  p.locator('[data-focus-key="next|tv:2"]').focus();k(p,"Enter")
  assert p.locator("#detail-play").get_attribute("data-episode")=="s1:e2"
  k(p,"Escape")
  p.locator('[data-screen="mine"]').click()
  p.locator('[data-focus-key="mine|wishes"]').focus();k(p,"Enter")
  assert d(p)["screen"]=="wishes"
  assert p.locator('[data-focus-key="wishes|movie:1"]').count()==1
  k(p,"Escape")
  p.locator('[data-focus-key="mine|settings"]').focus();k(p,"Enter")
  assert d(p)["screen"]=="settings"
  assert "Cosmic Cycles 3: Earth as Art" in p.locator(".sync-evidence").inner_text() and "Shadows near the Moon’s South Pole" in p.locator(".sync-evidence").inner_text()
  p.locator('.evidence-image[data-art-mode="verified-hd"]').last.wait_for()
  assert p.locator('.evidence-image[data-art-mode="verified-hd"]').count()==2
  sizes=p.locator(".evidence-image img").evaluate_all("(imgs)=>imgs.map(i=>[i.naturalWidth,i.naturalHeight,i.getBoundingClientRect().width*devicePixelRatio,i.getBoundingClientRect().height*devicePixelRatio])")
  assert sizes[0][:2]==[3840,2160] and sizes[1][:2]==[1920,1080],sizes
  assert all(x[2]<=x[0]+1 and x[3]<=x[1]+1 for x in sizes),sizes
  if w==1920:
   p.locator('.sync-evidence').scroll_into_view_if_needed()
   p.locator('.sync-evidence').screenshot(path=str(root/"build/tv-evidence-art-1920.png"))
  p.locator('[data-focus-key="settings|quality"]').focus();k(p,"Enter")
  assert "Cosmic Cycles 3: Earth as Art" in p.locator(".sync-evidence").inner_text() and "Shadows near the Moon’s South Pole" not in p.locator(".sync-evidence").inner_text()
  p.locator('[data-focus-key="settings|qa-nasa-svs-14319-concert"]').focus();k(p,"Enter")
  assert p.evaluate("window.debugCalls")==["nasa-svs-14319-concert"]
  assert not errors and not requests,(errors,requests)
  print(w,"wish/quality focus pass; zero HTTP and JS errors")
  p.close()
 b.close()


