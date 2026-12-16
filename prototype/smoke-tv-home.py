from pathlib import Path
import os, shutil as shell_shutil
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright
from PIL import Image
import json, re
root=Path(__file__).resolve().parent
html=root/'LiteFlix-TV-Preview-v0.3.html'
bundled=root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or (str(bundled) if bundled.is_file() else shell_shutil.which('chromium') or shell_shutil.which('google-chrome'))
shots=root/'screenshots'
shots.mkdir(exist_ok=True)
def state(p): return p.evaluate('LiteFlixTVHome.diagnostics()')
evidence={}
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=str(chrome),headless=True)
    for w,h in [(1280,720),(1920,1080),(3840,2160)]:
        p=browser.new_page(viewport={'width':w,'height':h},device_scale_factor=1)
        external=[]; js_errors=[]
        p.on('request',lambda r: external.append(r.url) if urlsplit(r.url).scheme in ('http','https') else None)
        p.on('pageerror',lambda e:js_errors.append(str(e)))
        p.goto(html.as_uri())
        p.wait_for_function("window.LiteFlixTVHome && LiteFlixTVHome.diagnostics().hero === 'typographic'")
        initial=state(p)
        assert initial['screen']=='home' and initial['item']=='hero|play', initial
        assert initial['width']==initial['viewport'], initial
        assert not p.locator('.hero img').count()
        assert p.locator('.stage-poster').bounding_box()['width'] < w*.15
        assert p.locator('.hero').bounding_box()['width'] > w*.65
        p.wait_for_timeout(4600 if w==3840 else 50)
        assert state(p)['hero']=='typographic' and p.locator('.hero h1').inner_text()=='星际来信'
        if w in (1920,3840): p.screenshot(path=shots/f'home-{w}x{h}.png',animations='disabled')
        p.keyboard.press('ArrowDown'); assert state(p)['item']=='continue|letters',state(p)
        p.keyboard.press('ArrowRight'); assert state(p)['item']=='continue|island'
        for _ in range(4):p.keyboard.press('ArrowRight')
        assert state(p)['item']=='continue|night'
        before=state(p)['vertical']
        horizontal=p.locator('[data-rail=continue]').evaluate('e=>e.scrollLeft')
        p.keyboard.press('Enter'); assert state(p)['opened']=='night' and state(p)['item']=='detail-play'
        p.keyboard.press('ArrowUp'); assert state(p)['item']=='detail-play'
        p.keyboard.press('ArrowRight'); assert state(p)['item']=='detail-back'
        if w==1920: p.screenshot(path=shots/f'detail-{w}x{h}.png',animations='disabled')
        p.keyboard.press('Escape'); assert state(p)['opened'] is None and state(p)['item']=='continue|night' and state(p)['vertical']==before
        assert p.locator('[data-rail=continue]').evaluate('e=>e.scrollLeft')==horizontal
        p.keyboard.press('ArrowDown'); assert state(p)['group']=='picks'
        for _ in range(6):p.keyboard.press('ArrowRight')
        assert state(p)['item']=='picks|snow'
        picks_scroll=p.locator('[data-rail=picks]').evaluate('e=>e.scrollLeft')
        assert picks_scroll>0
        p.keyboard.press('ArrowRight'); assert state(p)['item']=='picks|snow'
        p.keyboard.press('Enter'); assert state(p)['opened']=='snow'
        p.keyboard.press('Escape'); assert state(p)['item']=='picks|snow'
        assert p.locator('[data-rail=picks]').evaluate('e=>e.scrollLeft')==picks_scroll
        p.keyboard.press('ArrowUp'); assert state(p)['item']=='continue|night'
        p.keyboard.press('Escape'); assert state(p)['area']=='nav'
        p.keyboard.press('ArrowDown'); p.keyboard.press('ArrowRight')
        assert state(p)['screen']=='movies' and state(p)['group']=='movies'
        p.keyboard.press('ArrowLeft'); assert state(p)['area']=='nav'
        p.keyboard.press('ArrowDown'); p.keyboard.press('ArrowDown');p.keyboard.press('ArrowRight')
        assert state(p)['screen']=='live' and state(p)['group']=='channels'
        p.keyboard.press('Escape');p.keyboard.press('ArrowDown');p.keyboard.press('ArrowRight')
        assert state(p)['screen']=='search' and state(p)['item']=='query|text'
        p.locator('#query').fill('岛屿');p.keyboard.press('Enter');assert state(p)['item']=='results|island'
        assert p.locator('[data-rail=results] button').count()==1
        assert not external and not js_errors,(external,js_errors)
        policy=p.evaluate("""() => {
          const x=LiteFlixTVHome.artworkEligible, a={permission:'documented',src:'art/synthetic.webp'};
          return {weak:x(a,1280,720,3000,750,1), high:x(a,3840,2160,3000,750,1), downsampleNeeded:x(a,3840,2160,3000,750,2),
                  remote:x({...a,src:'https://example.invalid/shot.jpg'},3840,2160,3000,750,1),
                  unknown:x({...a,permission:'unknown'},3840,2160,3000,750,1),
                  portrait:x(a,3000,3840,3000,750,1)};
        }""")
        assert policy=={'weak':False,'high':True,'downsampleNeeded':False,'remote':False,'unknown':False,'portrait':False},policy
        evidence[f'{w}x{h}']={'initial':initial,'railScrollAfterKeys':horizontal,'overflowingRailScroll':picks_scroll,'focusRestore':'passed','sectionJump':'passed','search':'passed',
          'heroIdleSec':4.6 if w==3840 else None,'imagePolicy':policy,'networkRequests':external}
        p.close()
    browser.close()
for p in shots.glob('*.png'):
    dims=re.search(r'(\d+)x(\d+)',p.name); assert Image.open(p).size==tuple(map(int,dims.groups()))
(root/'smoke-results.json').write_text(json.dumps(evidence,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(evidence,ensure_ascii=False))
