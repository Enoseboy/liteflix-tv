from pathlib import Path
from urllib.parse import urlsplit
import json, os, shutil
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parent
html=root/'LiteFlix-TV-Preview-v0.3.html'
bundled=root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or (str(bundled) if bundled.is_file() else shutil.which('chromium') or shutil.which('google-chrome'))
all_results={}
with sync_playwright() as p:
    opts={'executable_path':chrome} if chrome else {}
    browser=p.chromium.launch(headless=True,**opts)
    for w,h in [(1280,720),(1920,1080),(3840,2160)]:
        ctx=browser.new_context(viewport={'width':w,'height':h},device_scale_factor=1,has_touch=True)
        page=ctx.new_page()
        requests=[]; errors=[]
        page.on('request',lambda r:requests.append(r.url) if urlsplit(r.url).scheme in ('http','https') else None)
        page.on('pageerror',lambda e:errors.append(str(e)))
        page.goto(html.as_uri()); page.wait_for_function("window.LiteFlixTVHome && document.querySelector('#slide-count')")
        def state(): return page.evaluate('LiteFlixTVHome.diagnostics()')
        def count(i):
            assert state()['featuredIndex']==i-1,state()
            assert page.locator('#slide-count').inner_text()==f'{i:02}/08'
        def swipe(direction,vertical=False):
            box=page.locator('.hero').bounding_box()
            assert box and box['height']>200
            x=box['x']+box['width']*(.75 if direction=='left' else .47)
            y=box['y']+box['height']*.31
            delta=(-1 if direction=='left' else 1)*min(190,box['width']*.18)
            cdp=ctx.new_cdp_session(page)
            cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[{'x':x,'y':y,'id':1}]})
            for step in range(1,7):
                rate=step/6
                ptx=x+(16 if vertical else delta)*rate
                pty=y+(120*rate if vertical else 2*rate)
                cdp.send('Input.dispatchTouchEvent',{'type':'touchMove','touchPoints':[{'x':ptx,'y':pty,'id':1}]})
                page.wait_for_timeout(10)
            cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]})
            cdp.detach()
        count(1)
        assert page.locator('.hero-pagination button').first.is_disabled()
        page.keyboard.press('ArrowLeft');count(1)
        titles=[page.locator('.hero h1').inner_text()]
        for i in range(2,9):
            page.keyboard.press('ArrowRight');count(i)
            assert state()['item']=='hero|play'
            titles.append(page.locator('.hero h1').inner_text())
        assert len(set(titles))==8
        assert page.locator('.hero-pagination button').last.is_disabled()
        page.keyboard.press('ArrowRight');count(8)
        page.keyboard.press('Enter');assert state()['opened']=='last'
        page.keyboard.press('Escape');count(8)
        assert state()['item']=='hero|play'
        page.keyboard.press('ArrowDown'); assert state()['group']=='continue'
        page.keyboard.press('ArrowRight'); count(8); assert state()['item']=='continue|island'
        page.keyboard.press('ArrowUp'); count(8); assert state()['item']=='hero|play'
        page.keyboard.press('Escape');assert state()['area']=='nav'
        # A real Chromium touch event stream; no direct call to window.key or changeFeatured.
        swipe('right');count(7);assert state()['area']=='nav'
        swipe('left');count(8);assert state()['area']=='nav'
        swipe('left');count(8)
        swipe('right',vertical=True);count(8)
        assert state()['opened'] is None
        # Route switch and return keeps manual choice.
        page.keyboard.press('ArrowDown');page.keyboard.press('ArrowRight')
        assert state()['screen']=='movies'
        page.keyboard.press('Escape');page.keyboard.press('ArrowUp');page.keyboard.press('ArrowRight')
        assert state()['screen']=='home';count(8)
        page.keyboard.press('ArrowLeft');count(7)
        if w==3840:
            page.wait_for_timeout(5000);count(7);assert state()['item']=='hero|play'
        assert state()['hero']=='typographic' and not page.locator('.hero img').count()
        assert not requests and not errors,(requests,errors)
        all_results[f'{w}x{h}']={'uniqueTitles':titles,'remoteNavigation':'pass','chromiumTouchSwipes':'pass',
           'verticalSwipeNoSwitch':'pass','boundaries':'pass','focusAndSlideRestore':'pass',
           'noAutoSlideObservedSec':5 if w==3840 else None,'remoteRequests':requests}
        ctx.close()
    browser.close()
(root/'featured-smoke-results.json').write_text(json.dumps(all_results,indent=2,ensure_ascii=False)+'\n')
print(json.dumps(all_results,ensure_ascii=False))
