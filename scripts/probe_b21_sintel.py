import requests,re,json,time,pathlib,sys
from urllib.parse import urlsplit, urljoin
from playwright.sync_api import sync_playwright
ID='0eb052d0-fd51-43e6-aa33-ecdbf77a5d40'
api='https://video.blender.org/api/v1/videos/'+ID
host='video.blender.org'
def check(u):
 v=urlsplit(u)
 if v.scheme!="https" or v.hostname!=host or v.username or v.password or v.port or v.query or v.fragment:
  raise ValueError('official endpoint redirected outside permitted origin')
 return u
def exact(url,**kw):
 for i in range(3):
  r=requests.get(check(url),allow_redirects=False,timeout=(10,22),**kw)
  if r.status_code not in (301,302,303,307,308):
   return r
  loc=r.headers.get('Location');r.close()
  if not loc: raise IOError('invalid redirect')
  url=urljoin(url,loc)
 raise IOError('too many redirects')
def quick_probe(f):
 size=int(f['size']); uri=check(f['fileUrl']); results=[]
 for n in (0,size//2,size-1024):
  e=min(n+1023,size-1)
  with exact(uri,stream=True,headers={'Range':f'bytes={n}-{e}','Accept-Encoding':'identity'}) as r:
   expected=f'bytes {n}-{e}/{size}'
   if r.status_code!=206 or r.headers.get('Content-Range')!=expected:raise IOError(('range',r.status_code,r.headers.get('Content-Range'),expected))
   raw=r.raw.read(1025)
   if len(raw)!=(e-n+1):raise IOError('short range')
   results.append({'offset':n,'bytes':len(raw),'status':r.status_code})
 return results
with exact(api) as r:
 r.raise_for_status();data=r.json()
assert data['uuid']==ID and data['channel']['name']=='blender_open_movies'
tracks=sorted((f for f in data['files'] if f['width']==1920 and f['hasAudio'] and f['hasVideo']),key=lambda f:f['size'])
assert len(tracks)==1
f=tracks[0]
info={'title':data['name'],'durationApi':data['duration'],'languageApi':data['language']['id'],'licenseApi':data['licence']['id'],'width':f['width'],'height':f['height'],'fps':f['fps'],'bytes':f['size'],'range':[],'player':'Windows desktop Chrome, not TV','positions':[],'independentBackup':0}
out=pathlib.Path(sys.argv[1] if len(sys.argv)==2 else 'b21-sintel-probe.json')
if out.exists():raise FileExistsError('choose a fresh output path')
try:info['range']=quick_probe(f)
except Exception as e: info['rangeError']=str(e)
try:
 with sync_playwright() as p:
  b=p.chromium.launch(channel='chrome',headless=True)
  info['browserVersion']=b.version
  pg=b.new_page();pg.set_default_timeout(22000)
  pg.set_content('<video id="v" muted playsinline preload="metadata"></video>')
  pg.evaluate('(url)=>{const v=document.querySelector("#v");v.addEventListener("error",()=>{v.dataset.failure=String(v.error?.code)});v.src=url;}',check(f['fileUrl']))
  pg.wait_for_function('()=>{const v=document.querySelector("#v");return v.readyState>=1||v.dataset.failure}')
  meta=pg.evaluate('()=>{const v=document.querySelector("#v");return {width:v.videoWidth,height:v.videoHeight,duration:v.duration,error:v.dataset.failure||null}}')
  if meta['error'] is not None:raise IOError(('video meta',meta))
  assert meta['width']==f['width'] and meta['height']==f['height'] and abs(meta['duration']-data['duration'])<2,meta
  info['decodedFormat']=meta
  for at in (3,435,870):
   vals=pg.evaluate('''async t=>{
    const v=document.querySelector('#v');v.pause();
    const delay=(ms)=>new Promise(r=>setTimeout(r,ms));
    v.currentTime=t;
    for(let i=0;i<210&&(v.seeking||v.readyState<2);i++)await delay(100);
    if(v.seeking||v.readyState<2||v.error)throw Error('seek unavailable '+t);
    await v.play(); const start=v.currentTime, startFrames=v.getVideoPlaybackQuality().totalVideoFrames;
    await delay(3000);
    const end=v.currentTime,frames=v.getVideoPlaybackQuality().totalVideoFrames-startFrames;
    v.pause();return {requested:t,start,end,frames};}''',at)
   assert abs(vals['start']-at)<1 and vals['end']>vals['start']+1.4 and vals['frames']>25,vals
   info['positions'].append(vals);out.write_text(json.dumps(info,ensure_ascii=False,indent=2),encoding='utf8')
  b.close()
except Exception as e:
 info['playbackError']=str(e)[:320]
finally:
 out.write_text(json.dumps(info,ensure_ascii=False,indent=2),encoding='utf8');print(json.dumps(info,ensure_ascii=False))

if len(info['range'])!=3 or len(info['positions'])!=3:sys.exit(1)
