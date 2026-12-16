from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
from zipfile import ZipFile
import hashlib,json,time,os
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
apk=root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.apk'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'

def sha(v):return hashlib.sha256(v).hexdigest()
def report(k,**r):print(json.dumps({'test':k,**r},ensure_ascii=False),flush=True)
def wait(p,expr,timeout=9000):
    until=time.monotonic()+timeout/1000
    while time.monotonic()<until:
        if p.evaluate('() => Boolean('+expr+')'):return
        p.wait_for_timeout(60)
    raise AssertionError({'predicate':expr,'state':state(p),'notice':p.locator('.local-notice').all_text_contents()})
def state(p):return p.evaluate('LiteFlixTVHome.diagnostics()')
def key(p,k):p.keyboard.press(k);return state(p)
def steps(p,commands):
    for cmd in commands:key(p,cmd)
def records(p):
    return p.evaluate("""() => JSON.parse(localStorage.getItem(LiteFlixTVLibrary.KEY)||'{"history":[],"favorites":[] }')""")
def loc(p,selector):return p.locator(selector)
def nav(p,screen):
    for _ in range(5):
        a=state(p)
        if a['area']=='nav' and not a['opened'] and not a['keyboard'] and not a['playback']['open']:break
        key(p,'Escape')
    else:raise AssertionError(state(p))
    tabs=loc(p,'#nav button').evaluate_all('els=>els.map(e=>e.dataset.screen)')
    real=loc(p,':focus').get_attribute('data-screen')
    idx=tabs.index(screen)-tabs.index(real)
    for _ in range(abs(idx)):key(p,'ArrowDown' if idx>0 else 'ArrowUp')
    assert loc(p,':focus').get_attribute('data-screen')==screen
    key(p,'ArrowRight')
    assert state(p)['screen']==screen
def remote_focus(p,selector):
    # Compute a path using the production directional selector, then exercise only remote arrow keys.
    path=p.evaluate("""sel=>{
      const cur=document.activeElement;
      const panel=cur.closest('#dialog-card,#keyboard-body');
      if(!panel)return null;
      const options=[...panel.querySelectorAll('button')].filter(b=>!b.disabled&&!b.hidden);
      const todo=[[cur,[]]],seen=new Set([cur]);
      while(todo.length){
        const [button,path]=todo.shift();
        if(button.matches(sel))return path;
        for(const dir of ['left','right','up','down']){
          const dst=LiteFlixTVNav.findNext(button.getBoundingClientRect(),options.filter(x=>x!==button)
            .map(el=>({el,rect:el.getBoundingClientRect()})),dir)?.el;
          if(dst&&!seen.has(dst)){seen.add(dst);todo.push([dst,path.concat('Arrow'+dir[0].toUpperCase()+dir.slice(1))]);}
        }
      }
      return null;
    }""",selector)
    if path is None: raise AssertionError({'unreachable':selector,'state':state(p),'text':p.locator(':focus').text_content()})
    steps(p,path)
    assert p.locator(':focus').evaluate('(node,sel)=>node.matches(sel)',selector),(selector,state(p))
def search_chinese(p):
    nav(p,'search')
    if state(p)['item']!='query|keyboard':steps(p,['ArrowUp','ArrowLeft'])
    assert state(p)['item']=='query|keyboard',state(p)
    key(p,'Enter');key(p,'ArrowRight')
    assert p.locator(':focus').inner_text()=='岛屿',p.locator(':focus').inner_text()
    key(p,'Enter')
    assert loc(p,'.keyboard-output').inner_text()=='岛屿'
    remote_focus(p,'.keyboard-actions .pill:nth-child(4)')
    key(p,'Enter')
    assert state(p)['query']=='岛屿' and state(p)['item']=='results|island',state(p)
def return_root(p):
    for _ in range(5):
        s=state(p)
        if s['area']=='nav' and not s['opened'] and not s['keyboard'] and not s['playback']['open']:return
        key(p,'Escape')
    raise AssertionError(state(p))
def main():
    with TemporaryDirectory(prefix='tv-libraryqa-packed-') as tmp:
        folder=Path(tmp);file=folder/'index.html'
        with ZipFile(apk) as z:
            assert z.testzip() is None
            for n in ('index.html','fixture-sample.mp4','fixture-island-e2-720.mp4','fixture-island-e2-360.mp4'):(folder/n).write_bytes(z.read('assets/'+n))
        assert sha((folder/'fixture-sample.mp4').read_bytes())=='c58d7e5e581663898bff63c5e5517ee57ea3e856f144a70566733bbaf55d5e25'
        with sync_playwright() as pw:
            b=pw.chromium.launch(executable_path=str(chrome),headless=True,args=['--autoplay-policy=no-user-gesture-required'])
            c=b.new_context(viewport={'width':1920,'height':1080})
            p=c.new_page();out=[];errors=[]
            p.on('request',lambda r:out.append(r.url) if urlsplit(r.url).scheme in ('http','https') else None)
            p.on('pageerror',lambda e:errors.append(str(e)))
            p.goto(file.as_uri());wait(p,"window.LiteFlixTVHome && document.querySelector('.hero')")
            assert state(p)['catalogRevision']=='tv-routeqa-0.7-20261216' and state(p)['catalogCount']==48
            assert loc(p,'[data-section=continue]').count()==0 and records(p)['history']==[]
            key(p,'Enter');assert state(p)['opened']=='letters'
            key(p,'Escape');assert records(p)['history']==[] and not loc(p,'[data-section=continue]').count()
            search_chinese(p)
            before=state(p)
            horizontal=loc(p,'[data-rail=results]').evaluate('x=>x.scrollLeft')
            key(p,'Enter');assert state(p)['opened']=='island'
            assert '剧集' in loc(p,'#detail .meta').inner_text()
            remote_focus(p,'#detail-favorite');key(p,'Enter')
            assert loc(p,'#detail-favorite').inner_text()=='取消收藏'
            assert records(p)['history']==[] and records(p)['favorites'][0]['itemId']=='tv:island'
            key(p,'Escape');after=state(p)
            assert after['item']==before['item'] and after['query']==before['query'] and after['vertical']==before['vertical']
            assert loc(p,'[data-rail=results]').evaluate('x=>x.scrollLeft')==horizontal
            report('remote_chinese_search_back',term=after['query'],focus=after['item'],mainScroll=after['vertical'],railScroll=horizontal)
            p.reload();wait(p,"window.LiteFlixTVHome && document.querySelector('.hero')")
            nav(p,'favorites');assert state(p)['item']=='favorites|island'
            key(p,'Enter');assert loc(p,'#detail-favorite').inner_text()=='取消收藏'
            key(p,'Escape')
            assert records(p)['history']==[]
            report('favorites_persisted_no_unconfirmed_history',items=state(p)['library'])
            nav(p,'home')
            key(p,'Enter');key(p,'Enter')
            wait(p,"LiteFlixTVHome.diagnostics().playback.checkpoint>1.2")
            assert state(p)['playback']['itemId']=='movie:letters'
            key(p,'Enter');assert state(p)['playback']['paused']
            saved=records(p)['history'][0]['positionSeconds'];assert saved>1.2
            key(p,'ArrowRight')
            wait(p,"!LiteFlixTVHome.diagnostics().playback.seeking")
            jumped=state(p)['playback']['time'];assert jumped>=saved+8
            p.wait_for_timeout(350)
            assert records(p)['history'][0]['positionSeconds']==saved
            key(p,'Escape');key(p,'Escape')
            assert records(p)['history'][0]['positionSeconds']==saved
            assert loc(p,'[data-section=continue]').count()==1
            assert '电影' in loc(p,'[data-rail=continue] button').first.inner_text()
            report('real_mp4_history_and_paused_seek',stored=saved,unplayedJump=jumped,retained=saved)
            nav(p,'favorites');key(p,'Enter')
            remote_focus(p,'[data-episode="s1:e1"]');key(p,'Enter')
            wait(p,"LiteFlixTVHome.diagnostics().playback.checkpoint>2")
            assert state(p)['playback']['episodeId']=='s1:e1'
            key(p,'Enter');key(p,'Escape')
            assert state(p)['opened']=='island'
            remote_focus(p,'[data-episode="s1:e2"]');key(p,'Enter')
            wait(p,"LiteFlixTVHome.diagnostics().playback.checkpoint>.2")
            second=state(p)['playback'];assert second['episodeId']=='s1:e2' and second['checkpoint']<2
            key(p,'Enter');key(p,'Escape');key(p,'Escape')
            assert set(x['episodeId'] for x in records(p)['history'] if x['itemId']=='tv:island')=={'s1:e1','s1:e2'}
            p.reload();wait(p,"window.LiteFlixTVHome && document.querySelector('.hero')")
            assert loc(p,'[data-rail=continue] button').count()==2 and '第 2 集' in loc(p,'[data-rail=continue] button').first.inner_text()
            assert state(p)['library']['history']==3
            nav(p,'history')
            key(p,'Enter');assert state(p)['opened']=='island'
            assert loc(p,'#detail-remove-history').count()==1
            remote_focus(p,'#detail-remove-history');key(p,'Enter')
            remaining=records(p)
            assert 's1:e2' not in [x['episodeId'] for x in remaining['history']]
            assert 's1:e1' in [x['episodeId'] for x in remaining['history']]
            assert [x['itemId'] for x in remaining['favorites']]==['tv:island']
            p.reload();wait(p,"window.LiteFlixTVHome && document.querySelector('.hero')")
            nav(p,'search');key(p,'Enter')
            for row,col in [(3,4),(2,8),(4,2),(2,5),(2,7),(2,4),(2,3)]:
                remote_focus(p,f'.keys .keyboard-row:nth-child({row}) .pill:nth-child({col})')
                key(p,'Enter')
            assert p.locator('.keyboard-output').inner_text()=='fixture'
            remote_focus(p,'.keyboard-actions .pill:nth-child(4)')
            key(p,'Enter');assert loc(p,'[data-rail=results] button').count()==32
            steps(p,['ArrowRight']*10)
            before=state(p);lhs=loc(p,'[data-rail=results]').evaluate('x=>x.scrollLeft')
            assert lhs>0
            key(p,'Enter');assert state(p)['opened']
            key(p,'Escape')
            assert state(p)['query']=='fixture' and state(p)['item']==before['item'] and state(p)['vertical']==before['vertical']
            assert loc(p,'[data-rail=results]').evaluate('x=>x.scrollLeft')==lhs
            report('remote_alias_search_preserves_nonzero_scroll',term='fixture',results=32,focus=before['item'],railScroll=lhs)
            assert not out and not errors,(out,errors)
            report('series_grouped_reload_and_single_history_removal',retainedEpisode='s1:e1',removed='s1:e2',
                   favoritesKept=len(remaining['favorites']),historyKept=len(remaining['history']),externalRequests=len(out))
            c.close();b.close()
        report('packed_assets',apkSha=sha(apk.read_bytes()),htmlSha=sha(file.read_bytes()),
               nativeStorage='Browser checked localStorage fallback. Native bridge compiled, not Android runtime tested.')
if __name__=='__main__':main()

