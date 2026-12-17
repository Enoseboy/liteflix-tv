"""B22: real-time Sintel full play, output numeric evidence only. No media storage."""
import datetime as dt
import json
from pathlib import Path
import sys
import time

import requests
from playwright.sync_api import sync_playwright

UUID = '0eb052d0-fd51-43e6-aa33-ecdbf77a5d40'
BASE = 'https://video.blender.org/'
API = BASE + 'api/v1/videos/' + UUID
MEDIA = BASE + 'object-storage/web_videos/' + UUID + '-818.mp4'
SIZE = 239096915
FPS = 24
DURATION = 888.093


def verify_metadata():
    r = requests.get(API, allow_redirects=False, timeout=(15, 30))
    if r.status_code != 200:
        raise ValueError('metadata unavailable')
    d = r.json()
    if d['uuid'] != UUID or d['channel']['name'] != 'blender_open_movies':
        raise ValueError('unexpected identity')
    matches = [t for t in d['files'] if t['fileUrl'] == MEDIA and t['size'] == SIZE
               and t['width'] == 1920 and t['height'] == 818 and t['fps'] == FPS
               and t['hasVideo'] and t['hasAudio']]
    if len(matches) != 1 or abs(d['duration'] - DURATION) > 1:
        raise ValueError('unexpected asset')


BEGIN = """async src => {
  const v = document.querySelector('video');
  let origin = performance.now(), start, last, gaps=0, maxGap=0;
  const elapsed = () => Math.round(performance.now()-origin);
  const events = {}, log = [];
  const sample = () => {
    const now = elapsed(), q = v.getVideoPlaybackQuality();
    return {ms:now,mediaMs:Math.round(1000*v.currentTime),
        frames:q.totalVideoFrames,dropped:q.droppedVideoFrames,
        audioBytes:v.webkitAudioDecodedByteCount ?? null,
        ended:v.ended, error:v.error?.code || 0};
  };
  const noteFrame = (_,meta) => {
    const now = elapsed();
    if(last != null){ maxGap=Math.max(maxGap,now-last); if(now-last>1000) gaps++; }
    last = now;
    v.requestVideoFrameCallback(noteFrame);
  };
  v.requestVideoFrameCallback(noteFrame);
  for(const name of ['playing','waiting','stalled','pause','ended','seeking','ratechange','error']){
    v.addEventListener(name,() => {
      if(name==='playing' && start===undefined)start=elapsed();
      const key=(start===undefined?'startup.':'')+name;
      events[key]=(events[key]||0)+1;
      if(log.length<60) log.push({event:key,...sample()});
    });
  }
  window.probe = () => ({events,log,firstPlayingMs:start,maxFrameCallbackGapMs:maxGap,
    gapsOver1s:gaps,width:v.videoWidth,height:v.videoHeight,duration:v.duration,
    played:Array.from({length:v.played.length},(_,i)=>[v.played.start(i),v.played.end(i)]),
    sample:sample()});
  v.src=src;
  await Promise.race([v.play(),new Promise((_,reject)=>setTimeout(()=>reject(Error('startup timeout')),60000))]);
}"""


def checks(r):
    ev = r['events']
    x = r['sample']
    wall = (x['ms'] - r['firstPlayingMs']) / 1000
    return {
        'metadata': (r['width'], r['height']) == (1920,818)
                    and abs(r['duration'] - DURATION) < .1,
        'ended': x['ended'] and abs(x['mediaMs']/1000 - DURATION) < .1,
        'continuousRange': len(r['played']) == 1 and r['played'][0][0] < .1
                           and r['played'][0][1] > DURATION - .25,
        'noSeeking': not (ev.get('seeking') or ev.get('startup.seeking') or ev.get('ratechange')),
        'normalSpeed': abs(wall - DURATION) < 5,
        'frames': x['frames'] > FPS * DURATION * .99 and x['dropped'] < x['frames'] * .01,
        'audioCounter': (x.get('audioBytes') or 0) > 0 and
                        x['audioBytes'] > (r['samples'][0].get('audioBytes') or 0),
        'noErrors': not x['error'] and not r['blocked'] and not ev.get('error'),
        'noRebuffer': not ev.get('waiting') and r['gapsOver1s'] == 0,
    }


def run(out):
    info = {'uuid':UUID,'bytes':SIZE, 'utc':dt.datetime.now(dt.timezone.utc).isoformat(),
            'scope':'desktop Chrome headless muted 1x; no TV or audio output verdict',
            'blocked':0, 'responses':{}, 'samples':[], 'passed':False}
    def write():
        temp = out.with_suffix('.partial')
        temp.write_text(json.dumps(info,indent=2)+'\n',encoding='utf8')
        temp.replace(out)
    try:
        verify_metadata()
        with sync_playwright() as pw:
            browser = pw.chromium.launch(channel='chrome',headless=True)
            info['browser']=browser.version
            pg = browser.new_page(service_workers='block')
            def gate(route):
                req = route.request
                if req.url != MEDIA or req.method != 'GET' or req.redirected_from:
                    info['blocked'] += 1
                    return route.abort()
                return route.continue_()
            def response(res):
                k = str(res.status)
                info['responses'][k]=info['responses'].get(k,0)+1
            pg.route('**/*',gate)
            pg.on('response',response)
            pg.set_content('<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; media-src https://video.blender.org"><video muted playsinline></video>')
            pg.evaluate(BEGIN,MEDIA)
            deadline=time.monotonic()+DURATION+90
            while time.monotonic()<deadline:
                info.update(pg.evaluate('() => window.probe()'))
                x = info['sample']
                info['samples'].append(x)
                write()
                if x['ended'] or x['error']:
                    break
                pg.wait_for_timeout(min(10000,max(250, DURATION*1000-x['mediaMs']+50)))
            browser.close()
            info['checks']=checks(info)
            info['passed']=all(info['checks'].values())
    except Exception as e:
        info['exceptionType']=type(e).__name__
        raise
    finally:
        write()
    return info['passed']


if __name__ == '__main__':
    dest=Path(sys.argv[1])
    if dest.suffix!='.json' or dest.with_suffix('.partial').exists():
        raise ValueError('supply a new JSON file')
    dest.touch(exist_ok=False)
    sys.exit(0 if run(dest) else 1)
