"""Regression: changing episodes must revoke the previous TV route controls.
Actual packaged page + hardware-style key events, explicitly synthetic native bridge.
All HTTP(S) is denied; never opens the player or reads a device.
"""
from pathlib import Path
from playwright.sync_api import sync_playwright
URL = (Path(__file__).resolve().parents[1] / 'app/src/main/assets/index.html').as_uri()
BRIDGE = """(() => {
 const lib={favorites:[],wishes:[],history:[]};
 const doc={schema:1,version:'1.0.0-debug',items:[{id:'tv:2',title:'Series',type:'series'}],
   featured:['tv:2'],rails:[{id:'r',title:'Test',ids:['tv:2']}],library:lib};
 window.requests=[];window.plays=[];window.acceptResolve=true;
 window.LiteFlixTV={bootstrap:()=>JSON.stringify(doc),library:()=>JSON.stringify(lib),episodes:()=>'["s1:e1","s1:e2"]',
   settings:()=>'{}',sourceHealth:()=>'[]',resolvePlayback:(itemId,episodeId,requestId)=>{
    requests.push({itemId,episodeId,requestId});return window.acceptResolve;},
   playRoute:(token,index)=>{plays.push({token,index});return true;}};
 })();"""
def reply(p,state,req=-1):
    p.evaluate("""([state,idx])=>{const req=requests.at(idx);
    LiteFlixTVHome.onPlayback({...req,state,token:req.episodeId,routes:[{index:0,label:'A'},{index:1,label:'B'}]});}""",[state,req])
def select(p,ep):
    p.locator('[data-episode="'+ep+'"]').focus()
    p.keyboard.press('Enter')
with sync_playwright() as pw:
    browser=pw.chromium.launch(channel='chrome',headless=True)
    for w,h in [(1280,720),(1920,1080),(3840,2160)]:
        page=browser.new_page(viewport={'width':w,'height':h}); network=[]; errors=[]
        page.on('pageerror',lambda e:errors.append(str(e)))
        page.route('http**://**/*',lambda r:(network.append(r.request.url),r.abort())[-1])
        page.clock.install();page.add_init_script(BRIDGE);page.goto(URL);page.locator('.hero').wait_for()
        page.keyboard.press('Enter')
        for terminal in ['empty','cancelled','error','refused','timeout','ready']:
            page.evaluate('window.acceptResolve=true')
            select(page,'s1:e1');reply(page,'ready')
            routes=page.locator('.detail-route')
            assert routes.count()==2 and routes.first.is_visible()
            old_count=page.evaluate('plays.length')
            page.evaluate('window.acceptResolve='+('false' if terminal=='refused' else 'true'))
            select(page,'s1:e2')
            assert routes.count()==0, f'{w}: previous episode routes still selectable after choosing E2'
            reply(page,'ready',-2)  # stale E1 callback after E2 was chosen
            assert routes.count()==0 and page.evaluate('plays.length')==old_count
            assert page.locator('[data-episode="s1:e2"]').evaluate('b=>document.activeElement===b')
            if terminal=='timeout':
                page.clock.fast_forward(15001)
                reply(page,'ready')  # late E2 reply after timeout must not resurrect its buttons
            elif terminal!='refused': reply(page,terminal)
            if terminal=='ready':
                assert routes.count()==2 and page.evaluate('plays.at(-1).token')=='s1:e2'
                routes.last.focus();page.keyboard.press('Enter')
                assert page.evaluate('plays.at(-1)')=={'token':'s1:e2','index':1}
            else: assert routes.count()==0 and page.evaluate('plays.length')==old_count
        assert not network and not errors,(network,errors)
        print(w,'six episode-change outcomes passed; no HTTP/JS errors')
        page.close()
    browser.close()
