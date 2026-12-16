/* Fixed offline sample, not a stream/cross-origin/player API. */
(function (g) {
  'use strict';
  const SAMPLE_ID='letters';
  const FILE='fixture-sample.mp4';
  const P=g.LiteFlixProgress;
  function make({panel,overlayDetail,focus}) {
    const resume=new Map();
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
    function sample(s,t) {
      if(s!==current)return;
      const point=s.guard.sample(t,s.running && !s.video.paused && !s.video.ended && s.video.readyState>=2,
        s.seeking || s.video.seeking);
      resume.set(s.id,point);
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
      if(s.video.ended)seek(s,0,true);
      if(s.video.paused) {
        const p=s.video.play();
        if (p && p.catch) p.catch(()=>say(s,'不能启动本地测试片。可按确定重试。'));
      }
    }
    function suspend() {
      if(!current)return false;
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
      current=null;
      s.running=false;s.guard.reset();
      if(s.frame!=null && s.video.cancelVideoFrameCallback)s.video.cancelVideoFrameCallback(s.frame);
      s.video.pause();
      s.video.removeAttribute('src');
      s.video.load(); // cancel decode/buffers and reset timeline; no hidden background audio
      s.video.remove();
      lastExit={paused:s.video.paused,sourceCleared:!s.video.hasAttribute('src'),detached:!s.video.isConnected,
        checkpoint:resume.get(s.id)||0};
      overlayDetail.inert=false;panel.hidden=true;panel.replaceChildren();
      focus(overlayDetail.querySelector('#detail-play'),false);
      return true;
    }
    function open(d) {
      if(!d || d.id!==SAMPLE_ID || d.type==='live' || current)return false;
      const surface=document.createElement('div');
      surface.className='local-surface';surface.tabIndex=-1;surface.setAttribute('aria-label','离线测试片播放器');
      const video=document.createElement('video');
      video.id='local-tv-video';
      video.playsInline=true;video.preload='auto';video.disablePictureInPicture=true;
      video.disableRemotePlayback=true;
      video.setAttribute('controlsList','nodownload noremoteplayback');
      const caption=text(document.createElement('header'),'离线样片 · 原创测试图与提示音');
      caption.className='local-title';
      const notice=text(document.createElement('p'),'确定：播放／暂停 · 左右：±10 秒 · 向下：控制栏');
      notice.className='local-notice';notice.setAttribute('role','status');
      const band=document.createElement('section');band.className='local-controls';
      band.hidden=true;band.setAttribute('aria-label','播放控制栏');
      const time=document.createElement('span');time.className='local-time';
      const progress=document.createElement('progress');progress.max=1;progress.value=0;
      progress.setAttribute('aria-label','播放时间轴');
      const bar=document.createElement('div');bar.className='local-buttons';
      const pos=resume.get(d.id)||0;
      const s={id:d.id,video,notice,time,progress,surface,controls:band,open:false,running:false,seeking:false,
        frame:null,guard:P.create(pos)};
      s.toggle=button('暂停',()=>toggle(s));
      const restart=button('从头播放',()=>{if(seek(s,0,true))run(s);});
      const back=button('返回详情',leave);
      s.menu=[s.toggle,restart,back];
      bar.append(...s.menu);band.append(progress,time,bar);
      surface.append(video,caption,notice,band);
      panel.replaceChildren(surface);panel.hidden=false;overlayDetail.inert=true;current=s;
      const status=(event,fn)=>video.addEventListener(event,()=>{if(s===current)fn();});
      status('loadedmetadata',()=>{if(pos>.05)seek(s,pos,true);timeText(s);run(s);});
      status('playing',()=>{s.running=true;s.guard.reset();timeText(s);});
      status('pause',()=>{s.running=false;s.guard.reset();timeText(s);});
      status('waiting',()=>{s.running=false;s.guard.reset();});
      status('seeking',()=>{s.seeking=true;s.guard.reset();});
      status('seeked',()=>{s.seeking=false;s.guard.reset();timeText(s);});
      status('timeupdate',()=>{if(!video.requestVideoFrameCallback)sample(s,video.currentTime);timeText(s);});
      status('ended',()=>{s.running=false;s.guard.reset();timeText(s);});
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
    return { open,handle,suspend,active:()=>!!current,canPlay:d=>!!d&&d.id===SAMPLE_ID&&d.type!=='live',
      diagnostics:()=>current?{
        open:true, controls:current.open, paused:current.video.paused,seeking:current.video.seeking,
        time:current.video.currentTime,duration:current.video.duration, checkpoint:resume.get(current.id)||0,
        decoded:current.video.getVideoPlaybackQuality?.().totalVideoFrames||0,
      }:{open:false,lastExit}};
  }
  g.LiteFlixLocalPlayer={make};
})(typeof window==='undefined'?globalThis:window);
