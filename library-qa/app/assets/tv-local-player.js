/* Fixed offline sample, not a stream/cross-origin/player API. */
(function (g) {
  'use strict';
  const supported = {
    letters:[null], island:['s1:e1','s1:e2']
  };
  const allowed=(d,e)=>Boolean(d&&d.type!=='live'&&Object.prototype.hasOwnProperty.call(supported,d.id)&&supported[d.id].includes(e));
  const FILE='fixture-sample.mp4';
  const P=g.LiteFlixProgress;
  function make({panel,overlayDetail,focus,library,keyFor}) {
    let current=null;
    let lastExit=null;
    const text=(node,value)=>{node.textContent=value;return node;};
    function button(label,action) {
      const b=document.createElement('button');b.type='button';b.className='pill';
      text(b,label);b.addEventListener('click',action);return b;
    }
    function say(s,msg) {if(s===current)s.notice.textContent=msg;}
    function fmt(seconds) {
      const t=Number.isFinite(seconds)?Math.max(0,Math.floor(seconds)):0;
      return String(Math.floor(t/60)).padStart(2,'0')+':'+String(t%60).padStart(2,'0');
    }
    function timeText(s) {
      s.time.textContent=fmt(s.video.currentTime)+' / '+fmt(s.video.duration);
      s.progress.max=Number.isFinite(s.video.duration)?s.video.duration:1;
      s.progress.value=s.video.currentTime;
      s.toggle.textContent=s.video.paused?'继续播放':'暂停';
    }
    function flush(s,ended=false) {
      if(!s.dirty&&!(ended&&s.confirmed))return;
      const result=library.recordConfirmedProgress({itemId:s.itemId,episodeId:s.episode,
        confirmed:true,positionSeconds:s.guard.value(),durationSeconds:s.video.duration,
        ended,replay:s.replay});
      if(result.ok){s.writtenAt=Date.now();s.dirty=false;s.replay=false;}
    }
    function sample(s,t,decoded=true) {
      if(s!==current)return;
      const before=s.guard.value();
      const point=s.guard.sample(t,decoded && s.running && !s.video.paused && !s.video.ended && s.video.readyState>=2,
        s.seeking || s.video.seeking);
      if(point===before)return;
      s.confirmed=true;s.dirty=true;
      if(!s.writtenAt || Date.now()-s.writtenAt>=4000)flush(s);
    }
    function frameLoop(s) {
      if(s!==current||!s.video.requestVideoFrameCallback)return;
      s.frame=s.video.requestVideoFrameCallback((now,info)=>{
        sample(s,info.mediaTime);
        frameLoop(s);
      });
    }
    function run(s) {
      if(s!==current)return;
      if(s.video.ended){s.replay=true;seek(s,0,true);}
      if(s.video.paused) {
        const p=s.video.play();
        if (p && p.catch) p.catch(()=>say(s,'不能启动本地测试片。可按确定重试。'));
      }
    }
    function suspend() {
      if(!current)return false;
      flush(current);
      current.running=false;
      current.guard.reset();
      current.video.pause();
      return true;
    }
    function toggle(s) {if(s.video.paused || s.video.ended)run(s);else suspend();}
    function seek(s,value,absolute=false) {
      if(s!==current||s.video.readyState<1||!Number.isFinite(s.video.duration))return false;
      const t=P.boundSeek(absolute?0:s.video.currentTime,value,s.video.duration);
      if(t===null || Math.abs(t-s.video.currentTime)<.02)return true;
      s.seeking=true;s.guard.reset();
      try { s.video.currentTime=t; }
      catch (_) { s.seeking=false; return false; }
      timeText(s); return true;
    }
    function controls(s,open) {
      s.controls.hidden=!open;s.open=open;
      focus(open?s.toggle:s.surface,false);
    }
    function leave() {
      const s=current;
      if(!s)return false;
      flush(s);
      current=null;
      s.running=false;s.guard.reset();
      if(s.frame!=null && s.video.cancelVideoFrameCallback)s.video.cancelVideoFrameCallback(s.frame);
      s.video.pause();
      s.video.removeAttribute('src');
      s.video.load(); // cancel decode/buffers and reset timeline; no hidden background audio
      s.video.remove();
      lastExit={paused:s.video.paused,sourceCleared:!s.video.hasAttribute('src'),detached:!s.video.isConnected,
        checkpoint:s.guard.value()};
      overlayDetail.inert=false;panel.hidden=true;panel.replaceChildren();
      focus(overlayDetail.querySelector('#detail-play'),false);
      return true;
    }
    function open(d, episode=null) {
      if(!allowed(d,episode) || current)return false;
      const surface=document.createElement('div');
      surface.className='local-surface';surface.tabIndex=-1;surface.setAttribute('aria-label','离线测试片播放器');
      const video=document.createElement('video');
      video.id='local-tv-video';
      video.playsInline=true;video.preload='auto';video.disablePictureInPicture=true;
      video.disableRemotePlayback=true;
      video.setAttribute('controlsList','nodownload noremoteplayback');
      const caption=text(document.createElement('header'),d.title+(episode?' · 第'+episode.slice(-1)+'集':' · 电影')+' · 离线合成样片');
      caption.className='local-title';
      const notice=text(document.createElement('p'),'确定：播放／暂停 · 左右：±10 秒 · 向下：控制栏');
      notice.className='local-notice';notice.setAttribute('role','status');
      const band=document.createElement('section');band.className='local-controls';
      band.hidden=true;band.setAttribute('aria-label','播放控制栏');
      const time=document.createElement('span');time.className='local-time';
      const progress=document.createElement('progress');progress.max=1;progress.value=0;
      progress.setAttribute('aria-label','播放时间轴');
      const bar=document.createElement('div');bar.className='local-buttons';
      const itemId=keyFor(d);
      const stored=library.listHistory({itemId}).find(row=>row.episodeId===episode&&!row.completed);
      const s={id:d.id,itemId,episode,video,notice,time,progress,surface,controls:band,open:false,running:false,seeking:false,
        frame:null,guard:P.create(),writtenAt:0,dirty:false,confirmed:false,lastDecoded:0,replay:false};
      s.toggle=button('暂停',()=>toggle(s));
      const restart=button('从头播放',()=>{s.replay=true;if(seek(s,0,true))run(s);});
      const back=button('返回详情',leave);
      s.menu=[s.toggle,restart,back];
      bar.append(...s.menu);band.append(progress,time,bar);
      surface.append(video,caption,notice,band);
      panel.replaceChildren(surface);panel.hidden=false;overlayDetail.inert=true;current=s;
      const status=(event,fn)=>video.addEventListener(event,()=>{if(s===current)fn();});
      status('loadedmetadata',()=>{
        const pos=stored&&Math.abs(video.duration-stored.durationSeconds)<=.5&&stored.positionSeconds<video.duration-1?stored.positionSeconds:0;
        s.guard=P.create(pos||0);
        if(pos>.05)seek(s,pos,true);
        timeText(s);run(s);
      });
      status('playing',()=>{s.running=true;s.guard.reset();timeText(s);});
      status('pause',()=>{s.running=false;s.guard.reset();timeText(s);});
      status('waiting',()=>{s.running=false;s.guard.reset();});
      status('seeking',()=>{s.seeking=true;s.guard.reset();});
      status('seeked',()=>{s.seeking=false;s.guard.reset();timeText(s);});
      status('timeupdate',()=>{
        if(!video.requestVideoFrameCallback){
          const n=video.getVideoPlaybackQuality?.().totalVideoFrames ?? video.webkitDecodedFrameCount;
          if(Number.isFinite(n)&&n>s.lastDecoded){s.lastDecoded=n;sample(s,video.currentTime,true);}
        }
        timeText(s);
      });
      status('ended',()=>{flush(s,true);s.running=false;s.guard.reset();timeText(s);});
      status('error',()=>{s.running=false;s.guard.reset();say(s,'这台播放器暂未能解码本地样片。');});
      video.src=FILE;frameLoop(s);focus(surface,false);
      return true;
    }
    function handle(action) {
      const s=current;
      if(!s)return false;
      if(action==='back') {if(s.open)controls(s,false);else leave();return true;}
      if(action==='down') {if(!s.open)controls(s,true);return true;}
      if(action==='up') {if(s.open)controls(s,false);return true;}
      if(action==='media'){toggle(s);return true;}
      if(action==='activate') {
        if(s.open && s.menu.includes(document.activeElement))document.activeElement.click();
        else toggle(s);
        return true;
      }
      if(action==='left'||action==='right'){
        const delta=action==='left'?-1:1;
        if(s.open){
          const index=s.menu.indexOf(document.activeElement);
          const next=s.menu[Math.max(0,Math.min(s.menu.length-1,index+delta))];
          focus(next,false);
        } else seek(s,delta*10);
        return true;
      }
      return false;
    }
    document.addEventListener('visibilitychange',()=>{if(document.hidden)suspend();});
    return { open,handle,suspend,active:()=>!!current,canPlay:(d,episode=null)=>allowed(d,episode),
      diagnostics:()=>current?{
        open:true, controls:current.open, paused:current.video.paused,seeking:current.video.seeking,
        itemId:current.itemId,episodeId:current.episode,time:current.video.currentTime,duration:current.video.duration, checkpoint:current.guard.value(),
        decoded:current.video.getVideoPlaybackQuality?.().totalVideoFrames||0,
      }:{open:false,lastExit}};
  }
  g.LiteFlixLocalPlayer={make};
})(typeof window==='undefined'?globalThis:window);
