from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
from zipfile import ZipFile
import json, os, shutil, hashlib
from playwright.sync_api import sync_playwright
from PIL import Image

root=Path(__file__).resolve().parents[1]
apk=root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.apk'
bundled=root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or (str(bundled) if bundled.is_file() else shutil.which('chromium') or shutil.which('google-chrome'))
shots=root/'deliverables'/'screenshots'
shots.mkdir(exist_ok=True)
report={}
with TemporaryDirectory(prefix='liteflix-packed-tv-exact-assets-') as d:
    html=Path(d)/'index.html'
    with ZipFile(apk) as z:
        for n in ('index.html','fixture-sample.mp4','fixture-island-e2-720.mp4','fixture-island-e2-360.mp4'):(Path(d)/n).write_bytes(z.read('assets/'+n))
    sha=hashlib.sha256(html.read_bytes()).hexdigest()
    with sync_playwright() as pw:
        opts={'executable_path':chrome} if chrome else {}
        browser=pw.chromium.launch(headless=True,**opts)
        for w,h in [(1280,720),(1920,1080),(3840,2160)]:
            p=browser.new_page(viewport={'width':w,'height':h},device_scale_factor=1,has_touch=True)
            external=[];error=[]
            p.on('request',lambda r:external.append(r.url) if urlsplit(r.url).scheme in ('http','https') else None)
            p.on('pageerror',lambda e:error.append(str(e)))
            p.goto(html.as_uri())
            p.wait_for_function("window.LiteFlixTVHome && LiteFlixTVHome.diagnostics().hero === 'typographic'")
            def state():return p.evaluate('LiteFlixTVHome.diagnostics()')
            def key(k):
                p.keyboard.press(k)
                return state()
            def active():return p.locator(':focus').inner_text().strip()
            initial=state()
            assert initial['catalogCount']==48 and initial['catalogRevision']=='tv-routeqa-0.7-20261216',initial
            assert initial['featuredTotal']==8 and initial['featuredIndex']==0
            assert initial['width']==initial['viewport'] and not p.locator('.hero img').count()
            if w in (1920,3840):p.screenshot(path=shots/f'home-{w}x{h}.png',animations='disabled')
            key('ArrowRight');assert state()['featureId']=='island'
            key('Enter');assert state()['opened']=='island'
            assert p.locator('#detail h2').inner_text()=='岛屿书店'
            assert p.locator('#detail [data-episode]').count()==2 and not state()['playback']['open']
            key('Escape');assert state()['featureId']=='island' and state()['item']=='hero|play'
            key('ArrowDown')
            for _ in range(6):key('ArrowRight')
            before=state()
            assert before['item']=='picks|snow'
            horizontal=p.locator('[data-rail=picks]').evaluate('e=>e.scrollLeft')
            assert horizontal>0
            key('Enter'); assert state()['opened']=='snow'
            key('Escape')
            assert state()['item']=='picks|snow' and state()['vertical']==before['vertical']
            assert p.locator('[data-rail=picks]').evaluate('e=>e.scrollLeft')==horizontal
            key('Escape');assert state()['area']=='nav'
            for _ in range(6):key('ArrowDown')
            key('ArrowRight');assert state()['screen']=='search' and state()['item']=='query|keyboard'
            key('Enter');assert state()['keyboard'] and active()=='星际'
            key('ArrowRight');assert active()=='岛屿'
            key('Enter');assert p.locator('.keyboard-output').inner_text()=='岛屿'
            key('Escape');assert not state()['keyboard'] and state()['item']=='query|keyboard'
            key('Enter');key('ArrowRight');key('Enter')
            for _ in range(7):
                if p.evaluate("!!document.activeElement.closest('.keyboard-actions')"):break
                key('ArrowDown')
            assert p.evaluate("!!document.activeElement.closest('.keyboard-actions')"), active()
            for _ in range(5):
                if active()=='搜索':break
                key('ArrowRight')
            assert active()=='搜索', active()
            if w==1920:p.screenshot(path=shots/'keyboard-1920x1080.png',animations='disabled')
            key('Enter');assert not state()['keyboard'] and state()['item']=='results|island'
            assert p.locator('[data-rail=results] button').count()==1
            key('Enter');assert state()['opened']=='island'
            key('Escape');assert state()['item']=='results|island'
            if w==1920:p.screenshot(path=shots/'search-1920x1080.png',animations='disabled')
            assert not external and not error,(external,error)
            policy=p.evaluate("""() => {
                const p=LiteFlixTVHome.artworkEligible,a={src:'art/test.png',permission:'documented'};
                return [p(a,1280,720,3000,750,1),p(a,3840,2160,3000,750,1),
                    p(a,3840,2160,3000,750,2),p({...a,permission:'unknown'},3840,2160,3000,750,1)];
            }""")
            assert policy==[False,True,False,False],policy
            report[f'{w}x{h}']={'verified':['home/8 slides','detail and no playback','row overflow and original focus','D-pad remote search and Back'],
                      'railScrollPx':horizontal,'catalog':initial['catalogCount'],'artworkPolicy':policy,'outbound':external}
            p.close()
        browser.close()
for name in ('home-1920x1080.png','home-3840x2160.png'):
    w,h=map(int,name.removeprefix('home-').removesuffix('.png').split('x'))
    assert Image.open(shots/name).size==(w,h)
(root/'deliverables'/'packed-web-smoke.json').write_text(json.dumps({'embeddedHtmlSha256':sha,'viewports':report},indent=2,ensure_ascii=False)+'\n')
print(json.dumps(report,ensure_ascii=False))
