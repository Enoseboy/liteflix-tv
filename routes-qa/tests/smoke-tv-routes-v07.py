"""APK-extracted UI tests. Temporary mutated media copies and injected stalls are clearly marked."""
import hashlib, json, os, time
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
apk=root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.apk'
chrome=os.getenv('LITEFLIX_CHROME_PATH') or str(root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell')
shots=root/'deliverables/screenshots'
shots.mkdir(exist_ok=True)
hd='fixture-island-e2-720.mp4'
sd='fixture-island-e2-360.mp4'
movie='fixture-sample.mp4'

def report(name,**fields):
    print(json.dumps({'test':name,**fields},ensure_ascii=False),flush=True)
def sha(v):return hashlib.sha256(v).hexdigest()
def diag():return p.evaluate("LiteFlixTVHome.diagnostics()")
def playback():return diag()['playback']
def state():
    return p.evaluate("""JSON.parse(localStorage.getItem(LiteFlixTVLibrary.KEY) || '{"history":[],"favorites":[]}')""")
def key(*keys):
    for k in keys: p.keyboard.press(k)
def wait(expr,timeout=10000):
    limit=time.monotonic()+timeout/1000
    while time.monotonic()<limit:
        if p.evaluate('()=>{const s=LiteFlixTVHome.diagnostics(),v=s.playback; return !!('+expr+');}'):return
        p.wait_for_timeout(55)
    raise AssertionError([expr,diag(),p.locator('.local-notice').all_text_contents()])
def open_e2():
    key('ArrowRight','Enter','ArrowRight')
    assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
    key('Enter')
def open_case(case,w=1920):
    global p,events,errors,external,context
    folder=work/(str(w)+'-'+case);folder.mkdir()
    for file,b in assets.items():
        if file==hd and case in ('missing-hd','both-missing'):continue
        if file==sd and case=='both-missing':continue
        if file==hd and case=='wrong-hd':b=assets[movie]
        (folder/file).write_bytes(b)
    context=browser.new_context(viewport={'width':w,'height':w*9//16})
    p=context.new_page();events=[];errors=[];external=[]
    def capture(req):
        url=urlsplit(req.url)
        if url.scheme not in ('file','data','about'):external.append(req.url)
        if req.resource_type=='media':events.append(Path(url.path).name)
    p.on('request',capture)
    p.on('pageerror',lambda e:errors.append(str(e)))
    p.goto((folder/'index.html').as_uri());wait('s.featuredTotal===8 && s.catalogCount===48')
    assert p.evaluate("!LiteFlixTvRoutes.test && typeof LiteFlixTvRoutes.makeSession==='function'")
    assert not state()['history'] and not events
def close_case():
    assert not errors and not external,(errors,external)
    assert set(events).issubset({hd,sd,movie}),events
    assert len(context.pages)==1
    context.close()

with TemporaryDirectory(prefix='tv-routeqa-offline-') as tmp,ZipFile(apk) as z,sync_playwright() as pw:
    assert z.testzip() is None
    work=Path(tmp);assets={f:z.read('assets/'+f) for f in ['index.html',movie,hd,sd]}
    assert len({sha(v) for v in assets.values()})==4
    assert b"connect-src 'none'" in assets['index.html'] and b"frame-src 'none'" in assets['index.html']
    browser=pw.chromium.launch(executable_path=chrome,headless=True,args=['--autoplay-policy=no-user-gesture-required'])
    for width in (1280,1920,3840):
        open_case('dpad',width)
        assert '48 条资料 / 2 部含样片' in p.locator('.topline').inner_text()
        key('ArrowRight','ArrowRight')
        for slug,kind,tip in [('snow','rights','授权待确认'),('river','web','未打开网页'),
                              ('yesterday','metadata','仅有目录资料'),('night','fault','线路故障')]:
            assert diag()['featureId']==slug
            key('Enter','Enter')
            assert diag()['routeKind']==kind and tip in p.locator('#detail [role=status]').inner_text()
            assert not playback()['open'] and not p.locator('video,iframe').count() and not state()['history'] and not events
            assert p.locator('#detail .dialog').evaluate('e=>e.scrollWidth<=e.clientWidth && e.getBoundingClientRect().height<=innerHeight')
            if width==1920 and kind=='rights':p.screenshot(path=shots/'rights-1920x1080.png',animations='disabled')
            key('Escape','ArrowRight')
        key('Escape','ArrowDown','ArrowDown','ArrowDown','ArrowRight','Enter','Enter')
        assert diag()['routeKind']=='live' and '直播示例未接入' in p.locator('#detail [role=status]').inner_text()
        assert not playback()['open'] and not p.locator('video,iframe').count() and not state()['history'] and not events
        assert not p.locator('#detail-favorite').count()
        report('separate_nonplayback_states',viewport=width,states=['rights','web','metadata','fault','live'],
               requests=events,external=external,histories=len(state()['history']))
        close_case()

        open_case('switch',width)
        key('ArrowRight','Enter','ArrowRight')
        assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
        if width==1920:p.screenshot(path=shots/'episodes-1920x1080.png',animations='disabled')
        key('Enter')
        wait("v.confirmed && v.route.route==='coastHD' && v.checkpoint>1.05 && v.decoded>=12")
        a=playback()
        assert a['duration']==24 and a['episodeId']=='s1:e2' and a['itemId']=='tv:island'
        assert [e['stage'] for e in a['route']['trace']]==['resolving','matched','starting','confirmed']
        assert p.locator('video').evaluate('v=>[v.videoWidth,v.videoHeight]')==[1280,720]
        key('Enter');wait('v.paused')
        stored=state()['history'][0]['positionSeconds']
        key('ArrowRight');wait('!v.seeking && v.time>10')
        jumped=playback()['time'];assert jumped>stored+8
        key('ArrowDown','ArrowRight','ArrowRight')
        assert p.locator(':focus').inner_text()=='切到 360p'
        if width==1920:p.screenshot(path=shots/'quality-1920x1080.png',animations='disabled')
        key('Enter')
        wait("v.route.route==='coastSD' && !v.seeking && v.duration===24 && v.time>0")
        paused=playback()
        assert paused['paused'] and not paused['confirmed'] and abs(paused['time']-stored)<.15
        assert state()['history'][0]['positionSeconds']==stored
        assert p.locator('video').evaluate('v=>[v.videoWidth,v.videoHeight]')==[640,360]
        key('Escape','Enter')
        wait("v.route.route==='coastSD' && v.confirmed && v.checkpoint>"+str(stored+.5))
        key('ArrowDown','ArrowRight','ArrowRight')
        before=playback()['checkpoint']
        assert p.locator(':focus').inner_text()=='切到 720p'
        key('Enter')
        wait("v.route.route==='coastHD' && v.confirmed && v.checkpoint>"+str(before))
        after=playback()
        assert after['checkpoint']<before+2.0 and len(state()['history'])==1 and not after['paused']
        assert p.locator('video').count()==1
        assert set(events)=={hd,sd},events
        key('Escape','Escape')
        assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
        assert p.locator('video').count()==0
        saved=state()['history'][0]['positionSeconds']
        p.reload();wait('s.library.continues===1')
        key('ArrowDown','Enter')
        assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
        key('Enter');wait('v.confirmed')
        resumed=playback()['checkpoint']
        assert saved<=resumed<saved+1.5 and playback()['episodeId']=='s1:e2'
        report('same_cut_manual_switch_and_reload',viewport=width,events=events,remoteOnly=True,external=external,
               timeline=['720p','360p paused','360p playing','720p playing','reloaded from continue'],
               initial=stored,unplayedJump=jumped,switchedPaused=paused['time'],playingBefore=before,
               playingAfter=after['checkpoint'],stored=saved,resumed=resumed,historyCount=len(state()['history']))
        close_case()

    for case,why in [('wrong-hd','incompatible'),('missing-hd','error'),('both-missing','error')]:
        open_case(case);open_e2()
        if case=='both-missing':
            wait("v.route.phase==='failed'")
            assert not playback()['confirmed'] and not p.locator('video').count()
            assert not state()['history'] and playback()['route']['attempt']==2
            p.wait_for_timeout(350);assert playback()['route']['attempt']==2
            assert '已停止尝试' in p.locator('.local-notice').inner_text()
            p.screenshot(path=shots/'failed-injected-1920x1080.png',animations='disabled')
            key('Enter');wait("v.route.phase==='failed'")
            assert not state()['history'] and not p.locator('video').count()
            expected='failed'
        else:
            wait("v.confirmed && v.route.route==='coastSD' && v.checkpoint>.7")
            assert [r['episodeId'] for r in state()['history']]==['s1:e2']
            assert p.locator('video').evaluate('v=>v.videoWidth')==640
            expected='confirmed'
        v=playback()
        assert any(e['stage']=='rejected' and e['reason']==why and e['asset']=='coastHD' for e in v['route']['trace'])
        assert v['route']['attempt']==2 and v['route']['phase']==expected,v
        assert movie not in events and hd in events and sd in events
        key('Escape');assert not playback()['open'] and diag()['opened']=='island'
        report('temporary_media_fault',case=case,mediaRequests=events,outcome=v['route'],historyCount=len(state()['history']),external=external)
        close_case()

    open_case('cancel')
    key('ArrowRight','Enter')
    # Same Java-to-JS contract as native remote dispatch, deliberately before next animation frame.
    res=p.evaluate("""()=>{const h=LiteFlixTVHome;h.key('activate');const pending=h.diagnostics().playback;
       h.key('back');return [pending,h.diagnostics().playback];}""")
    assert res[0]['route']['phase']=='resolving' and not res[0]['confirmed'] and not res[1]['open']
    p.wait_for_timeout(350)
    assert not events and not state()['history'] and not p.locator('video').count()
    key('ArrowRight','Enter');wait("v.route.phase==='confirmed' && v.checkpoint>.5")
    assert set(events)=={hd} and playback()['episodeId']=='s1:e2'
    report('back_cancels_before_resolution_then_other_episode',cancelled=res[0]['route']['phase'],requests=events,
           episode=playback()['episodeId'],historyCount=len(state()['history']),external=external)
    close_case()

    open_case('interrupted')
    key('Enter')
    p.evaluate("()=>{LiteFlixTVHome.key('activate');LiteFlixTVHome.suspend()}")
    wait("v.duration===35 && v.paused")
    p.wait_for_timeout(300)
    assert not state()['history'] and not playback()['confirmed']
    key('Enter');wait("v.confirmed && v.checkpoint>.5")
    report('suspend_before_metadata_requires_manual_resume',autoplay=False,historyAfterResume=len(state()['history']),external=external)
    close_case()

    open_case('stall')
    open_e2();wait("v.confirmed && v.route.route==='coastHD' && v.checkpoint>1")
    # Synthetic underflow signal in the browser; no network simulation and no edits to the bundled JS.
    p.evaluate("""()=>{const v=document.querySelector('video'); window.heldVideo=v;v.pause();
              v.dispatchEvent(new Event('waiting'));}""")
    before=playback()['checkpoint'];begin=time.monotonic()
    wait("v.route.route==='coastSD' && v.confirmed && v.checkpoint>"+str(before+.1),14000)
    elapsed=time.monotonic()-begin
    evidence=playback();assert 6<=elapsed<=13
    assert before<=evidence['checkpoint']<before+1.5
    assert any(e['stage']=='rejected' and e['reason']=='timeout' for e in evidence['route']['trace'])
    p.evaluate("""()=>{for(const name of ['error','playing','loadedmetadata','ended'])heldVideo.dispatchEvent(new Event(name));}""")
    p.wait_for_timeout(250)
    assert playback()['route']['attempt']==2 and playback()['route']['route']=='coastSD'
    assert playback()['checkpoint']>evidence['checkpoint'] and len(state()['history'])==1 and not state()['history'][0]['completed']
    report('synthetic_stall_real_decode_and_stale_events',timeoutSec=round(elapsed,3),fromSecond=before,
           resumedSecond=evidence['checkpoint'],afterOldEvents=playback()['checkpoint'],external=external,trace=evidence['route']['trace'])
    close_case()
    browser.close()
    report('artifact_identity',apk=sha(apk.read_bytes()),exactHtml=sha(assets['index.html']),
           scope='Chromium file assets / browser storage; not Android TV, physical controller, live TV, CDN or a production release.')
