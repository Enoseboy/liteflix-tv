"""Offline browser acceptance of the exact APK assets, against a labeled fake JS bridge.
Optional --catalog accepts a pre-sanitized compact projection for local replay only.
No test supplies real media credentials or asserts Android/Media3 success.
"""
import argparse,hashlib,json,os,re
from pathlib import Path
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
opts=argparse.ArgumentParser()
opts.add_argument("--apk",type=Path,default=root/'app/build/outputs/apk/debug/app-debug.apk')
opts.add_argument("--catalog",type=Path)
opts.add_argument("--shots",type=Path)
opts.add_argument("--chrome",default=os.getenv('LITEFLIX_CHROME_PATH'))
a=opts.parse_args()
if a.shots:a.shots.mkdir(exist_ok=True,parents=True)
prefix='https://appassets.androidplatform.net/assets/'
mime={'js':'application/javascript','css':'text/css','html':'text/html'}
assets={}
with ZipFile(a.apk) as z:
    for name in ['index.html','tv-home.js','tv-home.css','tv-model.js','tv-nav.js']:
        raw=z.read('assets/'+name)
        assert raw==(root/'app/src/main/assets'/name).read_bytes(),name
        assets[prefix+name]=raw
    assert not any(x.endswith('qa-catalog.js') or x.endswith('tv-local-player.js') for x in z.namelist())
def log(name,**fields):print(json.dumps({'case':name,**fields},ensure_ascii=False),flush=True)
log('packed',apkSha256=hashlib.sha256(a.apk.read_bytes()).hexdigest(),validatedAssets=len(assets))
def synthetic():
    items=[{'id':'movie:'+str(i),'title':'剧场序曲 '+str(i),'type':'movies','date':str(2020+i%5),
            'genre':'电影','country':['CN','CA','US'][i%3],'summary':'纯本地测试 · '+str(i)} for i in range(55)]
    items[3]['title']='<img src=x onerror=alert(1)>'
    items.append({'id':'live:zz','title':'频道状态','type':'live','routeKind':'PAGE'})
    return {'schema':1,'items':items,'featured':[x['id'] for x in items[:12]],
            'rails':[{'id':'row'+str(i),'title':'测试分区'+str(i),'ids':[x['id'] for x in items[i:i+15]]}for i in range(4)]}
sample={'id':'tv:lf-local-signal','title':'潮汐信号','keywords':'chaoxixinhao cxxh',
    'type':'series','genre':'本地测试','sample':True,'date':'2026','seasonCounts':{'1':2},
    'summary':'原创合成信号；只验证本地调试行为。'}
stub={'id':'movie:lf-local-boundary','title':'海上来信','type':'movies','genre':'仅有资料'}
def readData():
    if not a.catalog:return synthetic()
    buf=a.catalog.read_bytes()
    assert not re.search(rb'(?i)https?:|authorization|bearer [^ ]+',buf)
    return json.loads(buf)
bridge=r"""
(()=>{
const doc=__MODEL__;
const empty={favorites:[],history:[]};
window.calls=[];
window.testState=doc;
window.testSettings={defaults:{aspect:0,speed:0,caption:0,size:0},cache:'idle',update:{state:'idle'}};
window.LiteFlixTV={
 bootstrap:()=>JSON.stringify(doc),library:()=>JSON.stringify(doc.library||empty),
 episodes:id=>{const v=doc.items.find(x=>x.id===id),eps=[];if(!v)return '[]';
   if(v.type!=='series')return '["s1:e1"]';
   for(const [s,n] of Object.entries(v.seasonCounts||{}))for(let i=1;i<=n;i++)eps.push('s'+s+':e'+i);
   return JSON.stringify(eps);},
 play:(id,ep)=>{window.calls.push(['play',id,ep]);return id==='tv:lf-local-signal';},
 toggleFavorite:id=>{const fav=doc.library.favorites;const at=fav.indexOf(id);
   if(at>=0)fav.splice(at,1);else fav.push(id);return true;},
 forgetHistory:(id,ep)=>{doc.library.history=doc.library.history.filter(h=>h.itemId!==id||h.episodeId!==ep);return true;},
 settings:()=>JSON.stringify(testSettings),
 cycleDefault:key=>{window.calls.push(['cycle',key]);testSettings.defaults[key]++;return true;},
 checkUpdate:()=>{window.calls.push(['check']);testSettings.update={state:'checking'};return true;},
 clearCatalogCache:()=>{window.calls.push(['clearCache']);testSettings.cache='ok';return true;},
 refresh:()=>{window.calls.push(['refresh']);return true;}
};
})();
"""
def shot(p,name):
    if a.shots:p.screenshot(path=str(a.shots/(name+'.png')))
def state(p):return p.evaluate("window.LiteFlixTVHome.diagnostics()")
def key(p,*seq):
    for s in seq:p.keyboard.press({'L':'ArrowLeft','R':'ArrowRight','D':'ArrowDown','U':'ArrowUp','OK':'Enter','B':'Escape'}.get(s,s))
def case(browser,w,dpr,kind):
    data=readData() if kind=='catalog' else {'schema':1,'items':[],'rails':[],'featured':[]}
    if kind!='empty':
        data['debugIds']=[sample['id'],stub['id']]
        data['items']+=[sample,stub]
        if kind=='isolated':
            data['featured']=data['debugIds']
            data['rails']=[{'id':'dev','title':'开发验证','ids':data['debugIds']}]
    data['library']={'favorites':[],'history':[]}
    data['version']='1.0.0-debug'
    ctx=browser.new_context(viewport={'width':w,'height':round(w*9/16)},device_scale_factor=dpr,
        locale='zh-CN',service_workers='block')
    ctx.add_init_script(bridge.replace('__MODEL__',json.dumps(data,ensure_ascii=True)))
    blocked=[]; errors=[]
    def route(r):
        url=r.request.url
        if url not in assets:
            blocked.append(url.split(':',1)[0]);r.abort();return
        r.fulfill(status=200,content_type=mime[url.rsplit('.',1)[1]]+';charset=utf-8',body=assets[url])
    ctx.route('**/*',route)
    p=ctx.new_page()
    p.on('pageerror',lambda x:errors.append(str(x)))
    p.goto(prefix+'index.html')
    assert not errors,errors
    assert p.evaluate('!!window.LiteFlixTVHome')
    assert p.locator('video,iframe').count()==0
    assert p.locator('.side').evaluate('s=>s.scrollHeight<=s.clientHeight+1')
    assert p.locator('#view').evaluate('s=>s.scrollWidth<=s.clientWidth+1')
    assert not p.locator('.hero-art').count()
    if kind=='empty':
        key(p,'OK')
        assert state(p)['screen']=='settings'
        key(p,'OK')
        assert p.evaluate('calls')==[['refresh']]
        shot(p,'empty-settings')
        assert p.locator('.sync-summary').evaluate('x=>x.scrollWidth<=x.clientWidth+1')
        key(p,'R','OK');assert p.evaluate('calls')==[['refresh']]
        key(p,'L','R','OK');assert p.evaluate('calls')==[['refresh']]
        key(p,'OK');assert p.evaluate('calls')[-1]==['clearCache']
        assert p.locator(':focus').get_attribute('data-focus-key')=='settings|clear'
        key(p,'D','OK');assert p.evaluate('calls')[-1]==['cycle','speed']
        assert '1.25' in p.locator(':focus').text_content()
        key(p,'D','OK','OK');assert p.evaluate("calls.filter(c=>c[0]==='check').length")==1
        p.evaluate("""testSettings.update={state:'new',version:'1.1.0',size:7340032,
            notes:'<img src=x onerror=alert(1)>',url:'https://example.invalid/test.apk'};
            window.LiteFlixTVHome.settingsChanged()""")
        assert p.locator('.sync-about img,.sync-about a').count()==0
        assert '7.00 MiB' in p.locator('.sync-about [role=status]').text_content()
        assert '1.1.0' in p.locator('.sync-about [role=status]').text_content()
        assert p.locator(':focus').get_attribute('data-focus-key')=='settings|version'
        p.evaluate("testSettings.update={state:'invalid'};window.LiteFlixTVHome.settingsChanged()")
        assert p.locator('.release-link').count()==0
        key(p,'B');assert state(p)['area']=='nav'
    else:
        assert state(p)['group']=='hero'
        assert p.locator('.rail').count()<=3
        key(p,'L')
        assert state(p)['featuredIndex']==len(data['featured'])-1
        key(p,'R');assert state(p)['featuredIndex']==0
        shot(p,kind+'-'+str(w)+'x'+str(dpr))
        if kind=='isolated':
            key(p,'OK','R','OK')
            assert p.evaluate('calls')==[['play',sample['id'],'s1:e2']],state(p)
            assert state(p)['library']['history']==0
            p.evaluate("""testState.library.history=[{itemId:'tv:lf-local-signal',episodeId:'s1:e2',
                positionMs:12560,durationMs:24000,completed:false}];window.LiteFlixTVHome.returned()""")
            assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
            key(p,'B');assert state(p)['group']=='hero'
            key(p,'D','OK');assert p.locator(':focus').get_attribute('data-episode')=='s1:e2'
            key(p,'B','U','R','OK','OK');assert len(p.evaluate('calls'))==1
            key(p,'R','OK');assert state(p)['library']['favorites']==1,state(p)
            key(p,'B')
        else:
            key(p,'D',*(['R']*7))
            s0=state(p)
            assert s0['group']!='hero'
            key(p,'OK','OK');assert p.evaluate('calls')==[]
            p.evaluate("testState.revision='new'; LiteFlixTVHome.changed()")
            assert state(p)['opened']
            key(p,'B')
            assert state(p)['active']==s0['active']
            assert state(p)['revision']=='new'
            key(p,'B','D','R')
            assert state(p)['screen']=='movies'
            shot(p,'grid-'+str(w))
            assert p.locator('.grid-body .card').count()==24
            key(p,'D','R','R','D')
            q=state(p)
            assert q['group']=='movies-6',q['group']
            assert p.locator(':focus').evaluate('x=>Array.from(x.parentNode.children).indexOf(x)')==2
            key(p,'D','D','D','OK')
            assert p.locator('.grid-body .card').count()<=24
            assert state(p)['group']=='movies-0'
            key(p,'B','D','D','D','D','D','R')
            assert state(p)['screen']=='search'
            key(p,'OK');assert p.locator('#tv-keyboard').is_visible()
            key(p,'B')
            p.locator('#query').fill('cxxh')
            assert p.locator('#search-results .card').count()==1
            key(p,'D','OK')
            assert state(p)['opened']==sample['id']
            key(p,'B')
            assert state(p)['query']=='cxxh'
    assert not errors and not blocked,(errors,blocked)
    log('ui-'+kind,viewport=w,dpr=dpr,projectionEntries=len(data['items'])-len(data.get('debugIds',[])),
        networkRequests=len(blocked),errors=len(errors),fakeBridge=True)
    ctx.close()

with sync_playwright() as sdk:
    browser=sdk.chromium.launch(executable_path=a.chrome or None,headless=True)
    for kind in ['empty','isolated','catalog']:
        for w,dpr in ([(960,2)] if kind=='empty' else [(960,2),(1920,1),(3840,1)]):case(browser,w,dpr,kind)
    browser.close()
