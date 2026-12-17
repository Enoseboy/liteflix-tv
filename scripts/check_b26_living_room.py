from pathlib import Path as P
import json,os,tempfile,shutil
from playwright.sync_api import sync_playwright
base=P.cwd()/'app/src/main/assets'
out=P(os.environ['LF_PREVIEW_OUTPUT'])
tmp=P(tempfile.mkdtemp(prefix='lf-tv-preview-'))
for f in base.iterdir():
 if f.is_file():shutil.copy(f,tmp/f.name)
shutil.copytree(P.cwd()/'app/src/debug/assets/art',tmp/'art')
names=['潮汐之声','冬灯','沿海列车','穿过云海','旧城来信','无人山谷','深蓝航线','午夜邮局','北纬三十度','风过灯塔','星空档案','雨季信号','山海之间','木屋来客','失落坐标','月下旧站','夜航手记','缓慢星球','水面微光','远方回声','雪落时分']
items=[dict(id='movie:'+str(i),title=n,type='movies',year='2026',genre='界面演练',rating=i%6+4,description='大屏排版与方向键交互验证。本轮只改界面，不把测试卡片当在线片源。') for i,n in enumerate(names)]
items[0]['artwork']='tide'
ids=[x['id'] for x in items]
data=dict(schema=1,version='1.0.0',items=items,featured=ids[:5],rails=[dict(id='first',title='推荐',ids=ids[:9]),dict(id='second',title='近期更新',ids=ids[9:17]),dict(id='third',title='继续探索',ids=ids[17:])])
proof={}
with sync_playwright() as p:
 b=p.chromium.launch(channel='chrome',headless=True)
 for w,h in [(1920,1080),(1280,720)]:
  page=b.new_page(viewport={'width':w,'height':h},device_scale_factor=1)
  e=[]; page.on('pageerror',lambda ee:e.append(str(ee)))
  page.add_init_script("window.fixture="+json.dumps(data)+";window.calls=0;window.LiteFlixTV={bootstrap:()=>fixture,refresh:()=>{calls++;return true;},settings:()=>({}),library:()=>({}),episodes:()=>[],play:()=>false};")
  page.goto((tmp/'index.html').as_uri())
  page.locator('.hero').wait_for()
  page.locator('#view .section').first.wait_for()
  page.wait_for_timeout(250)
  def d(): return page.evaluate('LiteFlixTVHome.diagnostics()')
  def press(key):page.keyboard.press(key)
  state=d();assert state['group']=='hero',state
  boxes=page.evaluate("""()=>{const rect=q=>document.querySelector(q).getBoundingClientRect().toJSON();return {hero:rect('.hero'),row:rect('.section'),card:rect('.card'),title:rect('.hero h1'),poster:rect('.stage-poster'),scrollWidth:document.querySelector('#view').scrollWidth,clientWidth:document.querySelector('#view').clientWidth}}""")
  assert boxes['card']['bottom']<h and boxes['scrollWidth']==boxes['clientWidth'],boxes
  press('ArrowRight');assert d()['featuredIndex']==1;press('ArrowLeft');assert d()['featuredIndex']==0
  press('ArrowDown');press('ArrowRight');origin=d();assert origin['group']=='rail-first',origin
  press('Enter');assert d()['opened']!='' and d()['opened'] is not None
  press('Escape');assert d()['active']==origin['active'],d()
  page.evaluate("window.fixture={schema:1,items:[]};LiteFlixTVHome.changed()")
  page.get_by_role('button',name='重试加载').wait_for();page.get_by_role('button',name='重试加载').focus();press('Enter')
  assert page.evaluate('calls')==1 and d()['screen']=='home',d()
  assert not e,e
  page.screenshot(path=str(out/f'LiteFlix-TV-B26-空片库-{w}.png'))
  page.evaluate("window.fixture="+json.dumps(data)+";LiteFlixTVHome.changed()")
  page.locator('.hero').wait_for()
  page.wait_for_timeout(100)
  page.locator('button[data-focus-group=hero]').focus();page.screenshot(path=str(out/f'LiteFlix-TV-B26-首页-{w}.png'))
  proof[str(w)]={'first_row_bottom':boxes['card']['bottom'],'hero_height':boxes['hero']['height'],'no_horizontal_overflow':True,'dpad_carousel':True,'return_to_exact_card':True,'retry_in_home':True,'errors':len(e)}
  page.close()
 b.close()
(out/'browser-checks.json').write_text(json.dumps(proof,indent=2),encoding='utf8')
print(proof)
