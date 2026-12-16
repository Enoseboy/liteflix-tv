from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
from zipfile import ZipFile
import hashlib, json, os, shutil
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
apk=root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.apk'
bundled=root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or (str(bundled) if bundled.is_file() else shutil.which('chromium') or shutil.which('google-chrome'))
report={}
with TemporaryDirectory(prefix='liteflix-packed-actual-media-') as tmp:
    d=Path(tmp)
    with ZipFile(apk) as z:
        for n in ('index.html','fixture-sample.mp4','fixture-island-e2-720.mp4','fixture-island-e2-360.mp4'): (d/n).write_bytes(z.read('assets/'+n))
    samplehash=hashlib.sha256((d/'fixture-sample.mp4').read_bytes()).hexdigest()
    with sync_playwright() as pw:
        opts={'executable_path':chrome} if chrome else {}
        browser=pw.chromium.launch(headless=True,args=['--autoplay-policy=no-user-gesture-required'],**opts)
        for w,h in [(1280,720),(1920,1080),(3840,2160)]:
            page=browser.new_page(viewport={'width':w,'height':h},device_scale_factor=1)
            remote=[]; errors=[]; media=[]
            page.on('request',lambda r: remote.append(r.url) if urlsplit(r.url).scheme in ('http','https') else media.append(r.url) if r.resource_type=='media' else None)
            page.on('pageerror',lambda e:errors.append(str(e)))
            page.goto((d/'index.html').as_uri())
            page.wait_for_function('window.LiteFlixTVHome && LiteFlixTVHome.diagnostics().featuredTotal===8')
            def state():return page.evaluate('LiteFlixTVHome.diagnostics()')
            def player():return state()['playback']
            def key(k):page.keyboard.press(k)
            def when(s):page.wait_for_function("() => {const p=LiteFlixTVHome.diagnostics().playback;return "+s+"}",timeout=12000)
            assert state()['featureId']=='letters' and state()['item']=='hero|play'
            key('Enter');assert state()['opened']=='letters'
            assert '播放本地测试片' in page.locator('#detail-play').inner_text()
            key('Enter')
            when('p.open && !p.paused && p.time>.60 && p.decoded>=10 && p.checkpoint>.40')
            decoded=player()['decoded']
            dim=page.locator('#local-tv-video').evaluate('v=>[v.videoWidth,v.videoHeight,v.duration]')
            assert dim==[960,540,35],dim
            assert not page.locator('#local-tv-video').evaluate('v=>v.muted')
            key('Enter');when('p.paused')
            before=player();page.wait_for_timeout(250)
            assert abs(before['time']-player()['time'])<.08
            key('ArrowRight')
            when('!p.seeking && p.time>10')
            after=player()
            assert abs(after['time']-before['time']-10)<.25,(before,after)
            assert abs(before['checkpoint']-after['checkpoint'])<1e-6,(before,after)
            key('ArrowLeft');when('!p.seeking && p.time<4')
            assert abs(player()['time']-before['time'])<.25
            key('ArrowLeft');when('!p.seeking && p.time<.04')
            for _ in range(4):
                key('ArrowRight');when('!p.seeking')
            assert abs(player()['time']-34.75)<.2
            end=player()['time']
            key('ArrowDown');assert player()['controls']
            assert page.locator(':focus').inner_text()=='继续播放'
            key('ArrowRight');assert page.locator(':focus').inner_text()=='从头播放'
            key('ArrowLeft');assert page.locator(':focus').inner_text()=='继续播放'
            assert abs(player()['time']-end)<.05
            if w==1920:
                shots=root/'deliverables/screenshots';shots.mkdir(exist_ok=True)
                page.screenshot(path=shots/'controls-1920x1080.png',animations='disabled')
            key('Escape');assert player()['open'] and not player()['controls']
            key('Escape');assert state()['opened']=='letters' and not player()['open']
            gone=player()['lastExit']
            assert gone['paused'] and gone['sourceCleared'] and gone['detached']
            assert not page.locator('video').count()
            assert abs(gone['checkpoint']-before['checkpoint'])<1e-6
            key('Enter')
            when('p.open && !p.paused && p.decoded>=2')
            resumed=player()['time']
            assert before['checkpoint']-.1<=resumed<before['checkpoint']+1.1,(before,resumed)
            assert page.evaluate('LiteFlixTVHome.suspend()') is True
            when('p.paused')
            held=player()['time'];page.wait_for_timeout(200);assert abs(player()['time']-held)<.05
            key('Escape');assert state()['opened']=='letters'
            key('Escape');assert state()['opened'] is None and state()['item']=='hero|play'
            key('Escape')
            for _ in range(3):key('ArrowDown')
            key('ArrowRight');assert state()['screen']=='live'
            key('Enter');key('Enter')
            assert '没有' not in page.locator('#detail-play').inner_text()
            assert '直播示例未接入' in page.locator('#detail [role=status]').inner_text()
            assert not player()['open'] and not page.locator('video').count()
            assert not remote and not errors,(remote,errors)
            assert all(urlsplit(u).scheme=='file' and u.endswith('/fixture-sample.mp4') for u in media)
            report[f'{w}x{h}']={'frameCountFirst':decoded,'dimension':dim,'seekDelta':after['time']-before['time'],
              'clampedEnd':end,'actualCheckpoint':before['checkpoint'],'resumedFrom':resumed,
              'sourceTeardown':gone,'controlMenuNoSeek':'passed','backgroundSuspend':'passed','liveDoesNotStartPlayer':'passed','outbound':remote}
            page.close()
        browser.close()
(root/'deliverables'/'packed-playback-smoke.json').write_text(json.dumps({'sampleSha256':samplehash,'viewports':report},indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False))
