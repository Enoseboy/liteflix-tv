from pathlib import Path
import json
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
row={'id':'movie:lf-official-sintel','title':'Sintel','type':'movies','boundRoutes':{'s1:e1':1}}
empty_then_one={'schema':1,'items':[row],'publisherIds':[row['id']],'featured':[row['id']],
'rails':[{'id':'publisher','title':'官方授权片库','ids':[row['id']]}]}
with sync_playwright() as p:
 browser=p.chromium.launch(channel='chrome',headless=True)
 page=browser.new_page(viewport={'width':1920,'height':1080})
 requests=[];errors=[]
 page.on('pageerror',lambda e:errors.append(str(e)))
 page.route('http**://**/*',lambda r:(requests.append(r.request.url),r.abort())[-1])
 page.add_init_script('window.q=[];window.doc='+json.dumps(empty_then_one)+
 ';window.LiteFlixTV={bootstrap:()=>doc,play:(...args)=>{q.push(args);return true;},library:()=>({})};')
 page.goto((root/'app/src/main/assets/index.html').as_uri())
 page.locator('.hero h1').wait_for()
 assert page.locator('.hero h1').inner_text()=='Sintel'
 assert page.get_by_role('button',name='播放正片',exact=True).count()==1
 assert page.locator('.hero h1').is_visible()
 page.keyboard.press('Enter')
 assert page.evaluate('q')==[[row['id'],'s1:e1']]
 assert not requests and not errors,(requests,errors)
 print('OFFLINE_HOME_ENTER_PUBLISHER_ROUTE_OK',page.evaluate('q'))
 browser.close()
