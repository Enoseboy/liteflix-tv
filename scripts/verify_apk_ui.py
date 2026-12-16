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
    items.extend([
        {'id':'live:zz','title':'频道状态','type':'live','genre':'主页','routeKind':'PAGE','officialPage':True},
        {'id':'live:direct','title':'未确认直连','type':'live','genre':'其他','routeKind':'DIRECT','officialPage':True},
        {'id':'live:locked','title':'受限','type':'live','genre':'其他','routeKind':'PAGE','restricted':True,'officialPage':True},
        {'id':'live:unknown','title':'未知地址','type':'live','genre':'其他','routeKind':'PAGE'}])
    return {'schema':1,'items':items,'featured':[x['id'] for x in items[:12]],
            'rails':[{'id':'row'+str(i),'title':'测试分区'+str(i),'ids':[x['id'] for x in items[i:i+15]]}for i in range(4)]}
sample={'id':'tv:lf-local-signal','title':'潮汐信号','keywords':'chaoxixinhao cxxh',
    'type':'series','genre':'本地测试','sample':True,'date':'2026','seasonCounts':{'1':2},
    'boundRoutes':{'s1:e1':2,'s1:e2':2},'summary':'原创合成信号；只验证本地调试行为。'}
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
 play:(id,ep)=>{window.calls.push(['play',id,ep]);return id==='tv:lf-local-signal'||(id==='tv:lf-broadcast-lab'&&ep==='s1:e1'&&!!doc.localAction);},
 openOfficialPage:(...args)=>{window.calls.push(['official',...args]);return args.length===1 && !doc.blockOfficial &&
   doc.items.some(v=>v.id===args[0]&&v.type==='live'&&v.routeKind==='PAGE'&&v.officialPage===true&&!v.restricted);},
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
    # A 4K PNG may spend longer than 2.5 s in the host encoder on a busy CI
    # runner. Only the capture is exempt from the short interaction timeout.
    if a.shots:p.screenshot(path=str(a.shots/(name+'.png')),timeout=20000)
def state(p):return p.evaluate("window.LiteFlixTVHome.diagnostics()")
def key(p,*seq):
    for s in seq:p.keyboard.press({'L':'ArrowLeft','R':'ArrowRight','D':'ArrowDown','U':'ArrowUp','OK':'Enter','B':'Escape'}.get(s,s))
def selected(p,group):
    return p.locator('[data-rail="'+group+'"] [aria-pressed=true]').get_attribute('data-focus-key').split('|',1)[1]
def group(p,name,direction='U',limit=14):
    for _ in range(limit):
        if state(p)['group']==name:return
        key(p,direction)
    raise AssertionError((name,state(p)))
def grid_ids(p):
    return p.locator('.grid-body .card').evaluate_all('a=>a.map(x=>x.dataset.focusKey.split("|").pop())')
def assert_grid(p,ids):
    for i in range(0,len(ids),24):
        assert grid_ids(p)==ids[i:i+24],(i,state(p),len(grid_ids(p)))
        if i+24>=len(ids):break
        for _ in range(10):
            if state(p)['group'].endswith('-pages'):break
            key(p,'D')
        assert state(p)['group'].endswith('-pages')
        if state(p)['active'].endswith('|prev'):key(p,'R')
        assert state(p)['active'].endswith('|next')
        key(p,'OK')
    return len(ids)
def button_at(p,ends,max_steps=34):
    for _ in range(max_steps):
        if state(p)['active'].endswith('|'+ends):return
        key(p,'R')
    raise AssertionError((ends,state(p)))
def detail_roundtrip(p):
    before=state(p);key(p,'OK');assert state(p)['opened']
    p.evaluate("testState.revision+='·'; window.LiteFlixTVHome.changed()")
    key(p,'B')
    after=state(p)
    assert (before['screen'],before['active'])==(after['screen'],after['active'])
def choice_visible(p,name):
    return p.locator('[data-rail="'+name+'"] [aria-pressed=true]').evaluate(
        's=>{const a=s.getBoundingClientRect(),b=s.parentNode.getBoundingClientRect();return a.left>=b.left-1&&a.right<=b.right+1;}')
def scope_open(p,code):
    group(p,'toolbar')
    if state(p)['active']=='toolbar|search':key(p,'L')
    assert state(p)['active']=='toolbar|scope'
    key(p,'OK')
    assert state(p)['screen']=='search' and state(p)['scope']==code
    assert p.locator('#query').input_value()==''
    assert state(p)['active']=='query|keyboard'
    assert '版本' in p.locator('.rule-badge').text_content()
    assert p.locator('#view').evaluate('s=>s.scrollWidth<=s.clientWidth+1')
def scope_back(p,origin):
    key(p,'B')
    assert state(p)['screen']==origin and state(p)['active']=='toolbar|scope',state(p)
    key(p,'D')
def scope_catalog(p,ids,code,w):
    scope_open(p,code)
    assert grid_ids(p)==ids[:6]
    key(p,'OK','OK') # remote-only on-screen keyboard: choose a scoped title prefix
    for _ in range(13):
        idx=p.locator(':focus').evaluate('x=>x.parentNode.classList.contains("keyboard-actions")?Array.from(x.parentNode.children).indexOf(x):-1')
        if idx==3:break
        key(p,'D' if idx<0 else 'L' if idx>3 else 'R')
    assert p.locator(':focus').text_content()=='搜索',(code,state(p)['group'],idx)
    key(p,'OK')
    assert state(p)['query'] and grid_ids(p) and set(grid_ids(p)).issubset(set(ids))
    assert state(p)['group']=='results-0'
    detail_roundtrip(p)
    shot(p,'scoped-'+code+'-'+str(w))
    scope_back(p,code)
def discovery_check(p,data,w):
    # Isolated bridge, real projection only. No eval uses a URL or manufactures navigation state.
    assert state(p)['screen']=='search'
    key(p,'B');assert state(p)['screen']=='movies'
    assert p.locator('#nav button span').all_text_contents()==['首页','电影','剧集','内容专区','影视聚合','我的']
    key(p,'B','U','R');assert state(p)['screen']=='home'
    group(p,'toolbar');key(p,'OK');assert state(p)['screen']=='search'
    key(p,'B');assert state(p)['screen']=='home' and state(p)['group']=='toolbar'
    key(p,'B','D','R')
    items=data['items']; real=[x for x in items if x['id'] not in data['debugIds']]
    films=[x['id'] for x in real if x['type']=='movies']
    series=[x['id'] for x in real if x['type']=='series']
    all_ids=[x['id'] for x in real if x['type']!='live']
    channels=[x['id'] for x in real if x['type']=='live']
    scope_catalog(p,films,'movies',w)
    group(p,'filters')
    if w==1920:
        button_at(p,'clear');key(p,'OK')
        assert_grid(p,films)
        group(p,'filters')
    button_at(p,'all');key(p,'OK')
    assert state(p)['screen']=='all'
    if w==1920:
        assert_grid(p,all_ids)
    else:assert grid_ids(p)==all_ids[:24]
    key(p,'B');assert state(p)['screen']=='movies' and state(p)['active']=='filters|all'
    key(p,'B','D','R');assert state(p)['screen']=='series'
    scope_catalog(p,series,'series',w)
    if w==1920:assert_grid(p,series)
    else:assert grid_ids(p)==series[:24]
    key(p,'B','D','R');assert state(p)['screen']=='zones'
    for code in ['youth','children','animation','documentary']:
        if code!='youth':key(p,'R','OK')
        assert state(p)['zone']==code
        expected=data['sections'][code]
        if expected['state']=='unclassified':
            assert p.locator('[data-list-state=unclassified]').count()==1
            assert not grid_ids(p)
        if code in ('animation','documentary'):
            key(p,'D','R','OK')
            assert selected(p,'language')=='en'
            if data['sections']['english'+code.capitalize()]['state']=='unclassified':
                assert '原声语言' in p.locator('[data-list-state=unclassified]').text_content()
                assert not grid_ids(p)
            shot(p,'unclassified-'+code+'-'+str(w))
            key(p,'U')
    key(p,'B','D','R');assert state(p)['screen']=='aggregate'
    assert selected(p,'aggregate')=='live'
    assert p.locator('[data-rail=aggregate] button').all_text_contents()==['直播','上映表','排行榜','专题']
    assert not p.locator('[data-rail=discovery]').count()
    key(p,'R','OK','D')
    assert selected(p,'aggregate')=='calendar'
    assert '上映日期' in p.locator('.rule-badge').text_content()
    today=data['discovery']['today']
    assert selected(p,'years')=='soon'
    dates={x['id']:x.get('date','') for x in real}
    up=[x for x in data['calendar'] if dates.get(x,'')>today]
    if up:assert selected(p,'days')==min(dates[x] for x in up)
    button_at(p,today[:4]);key(p,'OK','D')
    assert p.locator('[data-rail=months] button').count()==12
    if p.locator('[data-rail=months] button').count()>1:
        before=selected(p,'months');key(p,'R','OK')
        if not p.locator('[data-rail=days]').count():
            assert p.locator('[data-list-state=empty]').count()==1
            key(p,'L','OK');assert selected(p,'months')==before
    key(p,'D')
    if p.locator('[data-rail=days] button').count()>1:key(p,'R','OK')
    date=selected(p,'days')
    assert date.startswith(selected(p,'months')) and date.startswith(selected(p,'years'))
    assert grid_ids(p)==[x for x in data['calendar'] if dates.get(x)==date][:24]
    key(p,'D');detail_roundtrip(p)
    assert selected(p,'days')==date
    shot(p,'calendar-'+str(w))
    group(p,'aggregate');key(p,'R','OK','D')
    rank_total=0
    for n,r in enumerate(data['rankings']):
        if n:key(p,'R','OK')
        assert selected(p,'ranking')==r['id']
        assert grid_ids(p)==r['ids']
        assert p.locator('[data-rank]').evaluate_all('v=>v.map(x=>Number(x.dataset.rank))')==list(range(1,len(r['ids'])+1))
        rank_total+=len(r['ids'])
        if not n:
            key(p,'D');detail_roundtrip(p);shot(p,'ranking-'+str(w));group(p,'ranking')
    group(p,'aggregate');key(p,'R','OK','D')
    topics=data['discovery']['topics']
    topic_total=0
    for n,r in enumerate(topics):
        if n:key(p,'R','OK')
        assert selected(p,'topics')==r['id']
        assert grid_ids(p)==r['ids'][:24]
        if w==1920:topic_total+=assert_grid(p,r['ids']);group(p,'topics')
        if r['id']=='week-anime':shot(p,'topics-'+str(w))
    if grid_ids(p):
        key(p,'D');detail_roundtrip(p)
        assert selected(p,'topics')==topics[-1]['id']
    group(p,'aggregate');key(p,'L','L','L','OK')
    assert selected(p,'aggregate')=='live'
    assert grid_ids(p)==channels[:24]
    if channels:
        group(p,'live-0','D',5);detail_roundtrip(p)
    official=[x['id'] for x in real if x['type']=='live' and x.get('officialPage') is True]
    inspected=0
    if official:
        # Pinned snapshot: the first page contains all PAGE channels, before any direct rows.
        # Leave the local document via a simulated ID-only handoff, never an HTTP request.
        assert len(official)==16 and channels[:len(official)]==official
        for i,ident in enumerate(official):
            if i and i%6==0:key(p,'D','L','L','L','L','L')
            elif i:key(p,'R')
            assert state(p)['active']=='live|'+ident
            key(p,'OK')
            assert p.locator('#detail-play').text_content()=='打开官网'
            assert len(p.evaluate('calls'))==i
            key(p,'OK');p.evaluate('LiteFlixTVHome.returned()')
            assert state(p)['active']=='live|'+ident and not state(p)['opened']
            assert p.evaluate('calls')[-1]==['official',ident]
            inspected+=1
        assert state(p)['library']['history']==0
        p.evaluate('calls.length=0')
        group(p,'channels');key(p,'D')
    assert not any(a[0]=='play' and a[1] in channels for a in p.evaluate('calls'))
    shot(p,'channels-'+str(w))
    groups=list(dict.fromkeys(x.get('genre','') for x in real if x['type']=='live' and x.get('genre')))
    if w==1920:
        assert_grid(p,channels)
        group(p,'channels')
        assert len(groups)+1==p.locator('[data-rail=channels] button').count()
        for genre in groups:
            key(p,'R','OK')
            matching=[x['id'] for x in real if x['type']=='live' and x.get('genre')==genre]
            assert_grid(p,matching)
            group(p,'channels')
            assert choice_visible(p,'channels')
    key(p,'B','D','R');assert state(p)['screen']=='mine'
    key(p,'OK');assert state(p)['screen']=='favorites'
    key(p,'B','R','OK');assert state(p)['screen']=='history'
    key(p,'B','R','OK');assert state(p)['screen']=='settings'
    assert '只认原声英语' in p.locator('.classification-note').text_content()
    assert '片库版本' in p.locator('.classification-note').text_content()
    shot(p,'taxonomy-'+str(w))
    key(p,'B','R','OK');assert state(p)['screen']=='samples'
    key(p,'D');assert state(p)['active']=='lab|air'
    before_lab=p.evaluate('testState.library&&JSON.stringify(testState.library)')
    key(p,'OK');assert p.evaluate('calls')[-1]==['play','tv:lf-broadcast-lab','s1:e1']
    assert p.evaluate('testState.library&&JSON.stringify(testState.library)')==before_lab
    key(p,'B');shot(p,'mine-'+str(w))
    assert state(p)['active']=='mine|samples'
    key(p,'B','U','R');assert selected(p,'aggregate')=='live'
    group(p,'aggregate');key(p,'R','R','R','OK')
    assert selected(p,'aggregate')=='topics' and selected(p,'topics')==topics[-1]['id']
    assert choice_visible(p,'topics'), 'returning to the last topic must show the selected chip'
    key(p,'L','L','OK')
    assert selected(p,'days')==date
    assert all(choice_visible(p,k) for k in ('years','months','days'))
    assert p.locator('#view').evaluate('s=>s.scrollWidth<=s.clientWidth+1')
    log('discovery',viewport=w,localLabIdOnly=True,liveGroups=len(groups),officialIdHandoffs=inspected,actualPageFetch=False,allListPagesTraversed=(w==1920),movies=len(films),series=len(series),library=len(all_ids),live=len(channels),
        ranks=rank_total,topics=len(topics),topicRowsTraversed=topic_total,calendarDate=date,
        unclassified=[n for n,v in data['sections'].items() if v['state']=='unclassified'],
        realPlaybackClaim=False,errorCount=0)

def sample_zones(p,w):
    # Exercise the UI for positive, partial and failed projections separately from the real corpus.
    sets={'youth':[0,1],'children':[2,3],'animation':[4,5,6],'englishAnimation':[5],
          'documentary':[7,8,9],'englishDocumentary':[7,9]}
    sections={k:{'state':'ready','ids':['movie:'+str(i) for i in ids],'knownCount':10,'totalCount':55}
              for k,ids in sets.items()}
    p.evaluate("""s=>{testState.sections=s;
      testState.items[5].metadata={genres:['animation'],originalLanguage:'en',langs:['汉语']};
      testState.items[7].metadata={genres:['documentary'],originalLanguage:'en',audience:'youth'};
      testState.discovery={state:'ready',today:'2026-12-16',yearChoices:['2026'],
        metadata:{contract:'classification',version:'2026.12.16.1200',records:2,ignoredMeta:true,state:'available'}};
      testState.revision+='+'; LiteFlixTVHome.changed()}""",sections)
    key(p,'B','B','D','D','R');assert state(p)['screen']=='zones',state(p)
    for kind in ('youth','children','animation','documentary'):
        if kind!='youth':key(p,'R','OK')
        assert grid_ids(p)==sections[kind]['ids']
        assert '未标注' in p.locator('.quiet-note').text_content()
        def zone_query(code):
            scope_open(p,code)
            assert grid_ids(p)==sections[code]['ids']
            p.locator('#query').fill('剧场')
            assert grid_ids(p)==[z for z in sections[code]['ids'] if z!='movie:3']
            assert 'live:zz' not in grid_ids(p)
            p.locator('#query').fill('cxxh'); assert not grid_ids(p)
            p.locator('#query').fill('剧场')
            key(p,'D')
            if state(p)['active']!='results|'+sections[code]['ids'][0]:key(p,'L')
            key(p,'OK')
            assert state(p)['opened']==sections[code]['ids'][0],(code,state(p))
            facts=p.locator('.detail-facts').text_content()
            if code in ('englishAnimation','englishDocumentary'):
                assert ('动画' if code=='englishAnimation' else '纪录片') in facts and '原声 英语' in facts
                if code=='englishAnimation':assert '音轨标注 汉语' in facts and '受众 待补' in facts
                shot(p,'detail-'+code+'-'+str(w))
            elif code=='youth':assert '原声 待补' in facts and '题材 待补' in facts
            key(p,'B');scope_back(p,'zones')
            assert state(p)['zone']==kind and grid_ids(p)==sections[code]['ids']
        zone_query(kind)
        if kind in ('animation','documentary'):
            key(p,'D','R','OK')
            assert grid_ids(p)==sections['english'+kind.capitalize()]['ids']
            key(p,'D');detail_roundtrip(p)
            zone_query('english'+kind.capitalize())
            group(p,'zones')
    key(p,'L','L','L','OK')
    p.evaluate("""()=>{testState.sections.youth={state:'unclassified',ids:[]};
        testState.discovery.metadata.state='invalid';testState.revision+='+';LiteFlixTVHome.changed()}""")
    assert '版本或格式不符' in p.locator('[data-list-state=error]').text_content()
    assert '2026.12.16.1200' in p.locator('.rule-badge').text_content()
    p.evaluate("testState.discovery.metadata.state='available'")
    for mode in ('loading','error','unclassified','empty'):
        p.evaluate("""state=>{testState.sections.youth={state,ids:[]};
            testState.revision+='+';LiteFlixTVHome.changed()}""",mode)
        assert p.locator('[data-list-state='+mode+']').count()==1 and not grid_ids(p)
        if mode=='error':
            key(p,'D','OK');assert state(p)['screen']=='settings'
            key(p,'B');assert state(p)['screen']=='zones' and state(p)['active']=='retry|settings'
            key(p,'U')
    group(p,'toolbar')
    assert state(p)['active']=='toolbar|scope'
    key(p,'OK')
    assert state(p)['scope']=='youth' and not grid_ids(p)
    assert p.locator('[data-list-state=empty]').count()==1
    p.evaluate("LiteFlixTVHome.key('search')")
    assert not state(p)['scope'] and state(p)['query']=='cxxh' and grid_ids(p)==[sample['id']]
    scope_back(p,'zones')
    key(p,'D','OK');assert state(p)['screen']=='all';key(p,'B')
    assert state(p)['active']=='zone-library|all'
    assert not p.evaluate('calls')
    log('synthetic-zone-classification',viewport=w,ready=6,scopedSearch=6,globalPreserved=True,
        detailFields=True,partialKnown=True,emptyStates=4,realCatalog=False)
def sample_official_page(p,w):
    key(p,'B','D','R');assert state(p)['screen']=='aggregate'
    group(p,'aggregate');key(p,'D','R','OK')
    assert grid_ids(p)==['live:zz']
    key(p,'D')
    focus=state(p)['active'];assert focus=='live|live:zz',focus
    key(p,'OK')
    assert p.locator('#detail-play').text_content()=='打开官网'
    assert p.evaluate('calls')==[], 'must not open a website just by opening details'
    p.evaluate('testState.blockOfficial=true')
    key(p,'OK')
    assert state(p)['opened']=='live:zz'
    assert '入口已变化' in p.locator('[role=status]').last.text_content()
    p.evaluate("testState.blockOfficial=false;testState.revision+='ok';LiteFlixTVHome.changed()")
    key(p,'OK');assert not state(p)['opened']
    p.evaluate("LiteFlixTVHome.returned()")
    assert state(p)['active']==focus and selected(p,'channels')=='1'
    assert grid_ids(p)==['live:zz']
    key(p,'U','R','OK','D')
    group(p,'channels');key(p,'D','L','L')
    for i,ident in enumerate(['live:direct','live:locked','live:unknown']):
        if i:key(p,'R')
        assert state(p)['active']=='live|'+ident
        key(p,'OK','OK')
        assert '频道状态' in p.locator('#detail-play').text_content()
        key(p,'B')
    assert p.evaluate('calls')==[['official','live:zz'],['official','live:zz']]
    group(p,'aggregate')
    for name in ('calendar','ranking','topics'):
        key(p,'R','OK');assert selected(p,'aggregate')==name
        for phase in ('loading','error','empty'):
            p.evaluate("""phase=>{testState.discovery={state:phase,topics:[]};
              testState.rankings=[]; testState.revision+='+'; LiteFlixTVHome.changed()}""",phase)
            assert p.locator('[data-list-state='+phase+']').count()==1 and not grid_ids(p)
    key(p,'L','L','L','OK')
    for phase in ('loading','error','empty'):
        p.evaluate("""phase=>{testState.items=testState.items.filter(q=>q.type!=='live');
          testState.refreshing=phase==='loading'; testState.catalogStatus={
          live:phase==='error'?{error:'timeout'}:phase==='empty'?{lastSuccessMs:1}:{}};
          testState.revision+='+'; LiteFlixTVHome.changed()}""",phase)
        assert p.locator('[data-list-state='+phase+']').count()==1 and not grid_ids(p)
    log('four-tabs',viewport=w,singleLevel=True,independentEmptyErrorLoadingChecks=12)
    assert state(p)['library']['history']==0
    log('official-page-id-only',viewport=w,originalFocus=True,blocked=3,noPlaybackHistory=True,
        actualPageFetch=False,realCatalog=False)
def case(browser,w,dpr,kind):
    data=readData() if kind=='catalog' else {'schema':1,'items':[],'rails':[],'featured':[]}
    if kind!='empty':
        data['debugIds']=[sample['id'],stub['id']]
        data['localAction']={'id':'tv:lf-broadcast-lab','episode':'s1:e1','label':'双频道切台实验','note':'两套原创合成信号，不是在线频道'}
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
        key(p,'B');assert state(p)['screen']=='home'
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
            p.evaluate("window.LiteFlixTVHome.key('search')")
            assert state(p)['screen']=='search'
            key(p,'OK');assert p.locator('#tv-keyboard').is_visible()
            key(p,'B')
            p.locator('#query').fill('cxxh')
            assert p.locator('#search-results .card').count()==1
            key(p,'D','OK')
            assert state(p)['opened']==sample['id']
            key(p,'B')
            assert state(p)['query']=='cxxh'
    if kind=='catalog' and not a.catalog:
        p.set_default_timeout(2500);sample_zones(p,w);sample_official_page(p,w)
    if kind=='catalog' and a.catalog and data.get('discovery'):
        p.set_default_timeout(2500);discovery_check(p,data,w)
    assert not errors and not blocked,(errors,blocked)
    log('ui-'+kind,viewport=w,dpr=dpr,projectionEntries=len(data['items'])-len(data.get('debugIds',[])),
        networkRequests=len(blocked),errors=len(errors),fakeBridge=True)
    ctx.close()

with sync_playwright() as sdk:
    browser=sdk.chromium.launch(executable_path=a.chrome or None,headless=True)
    for kind in ['empty','isolated','catalog']:
        for w,dpr in ([(960,2)] if kind=='empty' else [(960,2),(1920,1),(3840,1)]):case(browser,w,dpr,kind)
    browser.close()
