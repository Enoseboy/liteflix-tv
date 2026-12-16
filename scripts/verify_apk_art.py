#!/usr/bin/env python3
"""Replay the exact debug APK artwork with an offline TV bridge. No remote images."""
import argparse
import hashlib
import json
import os
from pathlib import Path
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser()
parser.add_argument('--apk',type=Path,default=root/'app/build/outputs/apk/debug/app-debug.apk')
parser.add_argument('--shots',type=Path)
parser.add_argument('--chrome',default=os.getenv('LITEFLIX_CHROME_PATH'))
args=parser.parse_args()
if args.shots:args.shots.mkdir(exist_ok=True,parents=True)
base='https://appassets.androidplatform.net/assets/'
roles=('cover','wide','uhd')
asset=lambda role:'art/tide-v1-'+role+'.webp'
files=['index.html','tv-model.js','tv-nav.js','tv-home.js','tv-home.css']+[asset(role) for role in roles]
with ZipFile(args.apk) as z:
    resources={name:z.read('assets/'+name) for name in files}
    for name,data in resources.items():
        location='debug' if name.startswith('art/') else 'main'
        assert data==(root/'app/src'/location/'assets'/name).read_bytes(),name
mime={'html':'text/html','css':'text/css','js':'application/javascript','webp':'image/webp'}
print(json.dumps(dict(apkSha256=hashlib.sha256(args.apk.read_bytes()).hexdigest(),
    images={r:hashlib.sha256(resources[asset(r)]).hexdigest() for r in roles},
    fakeDirectory=True,androidRuntime=False,online=False)))

bridge="""
(() => {
  const id='tv:lf-local-signal', second='movie:alt';
  const doc={schema:1,revision:'art-test',debugIds:[id],
    items:[{id,title:'潮汐信号',type:'series',genre:'本地合成样片',date:'2026',
      sample:true,originalArtwork:{schema:1,item:id,stem:'tide-v1'},seasonCounts:{'1':2},
      summary:'两集原创合成信号。第一集是带字幕的 1080p HLS，第二集是 720p MP4。均有同集备用线路。'},
      {id:second,title:'海上来信',type:'movies',summary:'非图片来源的普通条目',
       originalArtwork:{schema:1,item:second,stem:'tide-v1'},
       hero:{src:'https://example.invalid/never-requested.webp',permission:'documented'}}],
    featured:[id,second],rails:[{id:'sample',title:'原创调试样片',ids:[id,second]}]};
  window.LiteFlixTV={bootstrap:()=>JSON.stringify(doc),library:()=>'{"history":[],"favorites":[]}',
    episodes:()=>'["s1:e1","s1:e2"]',refresh:()=>false};
})();
"""

def assert_default(page):
    assert page.locator('.hero-art').count()==0
    assert page.locator('.hero').get_attribute('data-art-mode')=='typographic'
    assert page.locator('.stage-poster').is_visible()
    assert page.locator('.stage-poster .cover-ink').is_visible()

def assert_loaded(page,role):
    page.wait_for_function("""r=>{
       const bg=document.querySelector('.hero-art'),card=document.querySelector('.card-image .cover-local');
       return bg && bg.src.endsWith('-'+r+'.webp') && card && card.complete;
    }""",arg=role,timeout=18000)
    actual=page.locator('.hero-art').evaluate("""async i=>{
      await i.decode();const box=i.getBoundingClientRect();
      return {natural:[i.naturalWidth,i.naturalHeight],
        needed:[Math.ceil(box.width*devicePixelRatio),Math.ceil(box.height*devicePixelRatio)]};}""")
    assert actual['natural']==([3840,2160] if role=='uhd' else [1920,1080])
    assert all(a>=b for a,b in zip(actual['natural'],actual['needed']))
    assert not page.locator('.stage-poster').is_visible()
    assert page.locator('.card-image .cover-local').evaluate('async i=>{await i.decode();return [i.naturalWidth,i.naturalHeight]}')==[720,1080]
    assert page.locator('.card-image .cover-local').count()==1
    assert page.locator('.card-image .cover-local ~ .cover-title').is_hidden()
    assert page.locator('.card-info b').first.is_visible()
    return actual

def touch_pair(page):
    # Chromium offline touch emulation inside our isolated, intercepted page.
    # Never send input to Android, a real device, a user tab or an external site.
    cdp=page.context.new_cdp_session(page)
    try:
        box=page.locator('.hero').bounding_box()
        y=round(box['y']+box['height']*0.50)
        def drag(x1,x2):
            for n in range(5):
                x=round(box['x']+box['width']*(x1+(x2-x1)*n/4))
                cdp.send('Input.dispatchTouchEvent',{'type':'touchStart' if n==0 else 'touchMove',
                         'touchPoints':[{'id':0,'x':x,'y':y}]})
            cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]})
        drag(.82,.42)
        page.wait_for_function("document.querySelector('.hero h1')?.textContent==='海上来信'")
        assert_default(page)
        drag(.42,.82)
        page.wait_for_function("document.querySelector('.hero h1')?.textContent==='潮汐信号'")
        assert_loaded(page,'wide')
        page.wait_for_timeout(460)
        assert page.locator('.hero').is_visible()
    finally:
        cdp.detach()

def run(browser,w,dpr,case):
    ctx=browser.new_context(viewport={'width':w,'height':w*9//16},device_scale_factor=dpr,has_touch=(case=='touch'),service_workers='block')
    ctx.add_init_script(bridge)
    if case=='legacy':
        ctx.add_init_script('delete window.ResizeObserver; delete HTMLImageElement.prototype.decode;')
    if case=='resize-failure':
        ctx.add_init_script('delete window.ResizeObserver;')
    blocked=[];errors=[];delayed=[];hits=[]
    def route(r):
        url=r.request.url
        if not url.startswith(base) or url[len(base):] not in resources:
            blocked.append('not-in-APK')
            r.abort();return
        name=url[len(base):]
        data=resources[name]
        if name.startswith('art/'):
            hits.append(name)
            if case=='no-art':r.fulfill(status=404,body='');return
            if case=='resize-failure' and name==asset('uhd'):data=b'not-uhd'
            if case=='delay' and name==asset('wide'):
                delayed.append(r);return
            if case=='portrait' and name==asset('wide'):data=resources[asset('cover')]
            if case=='undersized' and name==asset('uhd'):data=resources[asset('wide')]
            if case=='corrupt' and name==asset('wide'):data=b'not-a-webp'
            if case=='missing' and name!=asset('cover'):r.fulfill(status=404,body='');return
        r.fulfill(status=200,content_type=mime[name.rsplit('.',1)[1]],body=data)
    ctx.route('**/*',route)
    p=ctx.new_page()
    p.on('pageerror',lambda error:errors.append(str(error)))
    p.goto(base+'index.html',wait_until='domcontentloaded')
    p.wait_for_function("!!window.LiteFlixTVHome && document.activeElement.dataset.focusGroup==='hero'")
    role='uhd' if w*dpr>1920 else 'wide'
    record=dict(viewport=w,dpr=dpr,case=case)
    if case=='normal':
        record.update(assert_loaded(p,role))
        if args.shots and dpr==1:p.screenshot(path=str(args.shots/('home-'+str(w)+'.png')))
        p.keyboard.press('ArrowRight')
        assert_default(p)
        assert p.locator('.hero h1').inner_text()=='海上来信'
        assert p.locator('.stage-poster .cover-local').count()==0
        p.keyboard.press('ArrowLeft')
        assert_loaded(p,role)
        if w==1920 and dpr==1:
            p.set_viewport_size({'width':3840,'height':2160})
            assert_loaded(p,'uhd')
            p.set_viewport_size({'width':1920,'height':1080})
            assert_loaded(p,'wide')
            record['resizeRoundTrip']=True
        assert p.evaluate("document.activeElement.dataset.focusGroup")=='hero'
        record['dpadRoundTrip']=True
    elif case=='touch':
        assert_loaded(p,'wide')
        touch_pair(p)
        record['emulatedTouchRoundTrip']=True
    elif case=='resize-failure':
        assert_loaded(p,'wide')
        p.set_viewport_size({'width':3840,'height':2160})
        # The initial networkidle may already be true: wait for the actual UHD
        # request callback, not the transient gap between clearing and reloading.
        for _ in range(280):
            if asset('uhd') in hits: break
            p.wait_for_timeout(50)
        assert asset('uhd') in hits
        p.wait_for_function("""()=>!document.querySelector('.hero-art') &&
            document.querySelector('.stage-poster .cover-local') &&
            document.querySelector('.stage-poster').offsetWidth>0""",timeout=14000)
        p.wait_for_load_state('networkidle')
        assert asset('uhd') in hits
        assert_default(p)
        assert p.locator('.stage-poster .cover-local').is_visible()
        record['fallbackAfterResizeWithoutObserver']=True
    elif case=='delay':
        # Pump Playwright events whether the request was issued before or after focus.
        for _ in range(140):
            if delayed: break
            p.wait_for_timeout(50)
        assert delayed
        p.keyboard.press('ArrowRight')
        for req in delayed:req.fulfill(status=200,content_type='image/webp',body=resources[asset('wide')])
        p.wait_for_load_state('networkidle')
        assert_default(p)
        assert p.locator('.hero h1').inner_text()=='海上来信'
        record['staleIgnored']=True
    else:
        p.wait_for_load_state('networkidle')
        assert asset(role) in hits
        assert_default(p)
        if case in ('no-art','legacy'):
            assert p.locator('.cover-local').count()==0
            assert p.locator('.card-image .cover-title').first.is_visible()
            record['vectorFallback']=True
        else:
            assert p.locator('.stage-poster .cover-local').is_visible()
            record['textAndUprightCover']=True
        if args.shots and case=='portrait':p.screenshot(path=str(args.shots/'upright-fallback.png'))
    assert not errors and not blocked,(case,errors,blocked)
    record.update(networkRequests=len(blocked),errors=len(errors))
    print(json.dumps(record))
    ctx.close()

with sync_playwright() as engine:
    b=engine.chromium.launch(executable_path=args.chrome or None,headless=True)
    try:
        for w,d in ((960,2),(1280,1),(1920,1),(3840,1)):run(b,w,d,'normal')
        for test in ('corrupt','missing','portrait','undersized','delay','no-art','legacy','resize-failure','touch'):
            run(b,3840 if test=='undersized' else 1920,1,test)
    finally:b.close()
