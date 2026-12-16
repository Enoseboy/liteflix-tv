/* Local-only presentation. Resolution, decode confirmation and bookmark writes are distinct. */
(function(g){
  'use strict';
  const R=g.LiteFlixTvRoutes,P=g.LiteFlixProgress;
  const STALL_MS=8000;
  function make({panel,overlayDetail,focus,library,keyFor}){
    let current=null,lastExit=null;
    const text=(n,str)=>{n.textContent=str;return n;};
    const button=(label,action)=>{
      const b=text(document.createElement('button'),label); b.type='button'; b.className='pill';
      b.addEventListener('click',action);return b;
    };
    const fmt=seconds=>{
      const n=Number.isFinite(seconds)?Math.max(0,Math.floor(seconds)):0;
      return String(Math.floor(n/60)).padStart(2,'0')+':'+String(n%60).padStart(2,'0');
    };
    function inform(s,msg,brief=false){
      if(s!==current)return;
      clearTimeout(s.fade);
      s.surface.classList.remove('quiet');s.notice.textContent=msg;
      if(brief)s.fade=setTimeout(()=>{
        if(s===current && s.wantsPlay && !s.open && s.running && s.started)s.surface.classList.add('quiet');
      },3400);
    }
    function timeText(s){
      const v=s.video;if(!v)return;
      text(s.time,fmt(v.currentTime)+' / '+fmt(v.duration));
      s.progress.max=Number.isFinite(v.duration)&&v.duration>0?v.duration:1;
      s.progress.value=Number.isFinite(v.currentTime)?v.currentTime:0;
      text(s.toggle,s.wantsPlay?'暂停':'继续播放');
    }
    function flush(s,ended=false){
      if(!s.dirty&&!(ended&&s.started))return;
      const result=library.recordConfirmedProgress({itemId:s.itemId,episodeId:s.episode,
        confirmed:true,positionSeconds:s.confirmedAt,durationSeconds:s.verifiedDuration,ended,replay:s.replay});
      if(result.ok){s.writtenAt=Date.now();s.dirty=false;s.replay=false;}
      if(!result.ok || !result.persisted)s.notSaved=true;
    }
    function active(s,ticket){
      return current===s && s.ticket===ticket && s.routes.accepts(ticket);
    }
    function arm(s,ticket){
      clearTimeout(s.timeout);
      if(!active(s,ticket)||!s.wantsPlay)return;
      s.timeout=setTimeout(()=>{
        if(active(s,ticket)&&s.wantsPlay&&!document.hidden)reject(s,ticket,'timeout');
      },STALL_MS);
    }
    function sample(s,ticket,time){
      if(!active(s,ticket))return;
      const v=s.video;
      const before=s.guard.value();
      const next=s.guard.sample(time,s.verified && s.running && !v.paused && !v.ended &&
        v.readyState>=2 && s.wantsPlay, s.seeking||v.seeking);
      if(before===next || next<=0 || next>s.verifiedDuration+.1)return;
      if(!s.routes.confirm(ticket))return;
      const first=!s.started;
      s.started=true; s.dirty=true; s.confirmedAt=next; s.confirmedDuration=s.verifiedDuration;
      if(!s.writtenAt || Date.now()-s.writtenAt>=4000)flush(s);
      if(first || Date.now()-s.lastBeat>=900){
        arm(s,ticket);s.lastBeat=Date.now();
      }
      if(first || s.buffering) {
        s.buffering=false;
        inform(s,(s.fallback?'已换备用画质 · ':'')+ticket.route.label+'　确定 暂停　左右 ±10 秒　下键 控制栏'+
          (s.notSaved?'　进度仅本次有效':''),true);
      }
    }
    function observeFrames(s,ticket){
      if(!active(s,ticket) || !s.video.requestVideoFrameCallback)return;
      s.frame=s.video.requestVideoFrameCallback((now,meta)=>{
        sample(s,ticket,meta.mediaTime);
        observeFrames(s,ticket);
      });
    }
    function play(s,ticket){
      if(!active(s,ticket) || !s.wantsPlay || !s.verified || document.hidden)return;
      const failed=()=>{
        if(active(s,ticket)&&s.wantsPlay&&!s.seeking)reject(s,ticket,'play-rejected');
      };
      try {const p=s.video.play(); if(p?.catch)p.catch(failed);}
      catch(_){failed();}
    }
    function suspend(){
      const s=current;
      if(!s)return false;
      s.wantsPlay=false;
      clearTimeout(s.timeout);flush(s);s.running=false;s.guard.reset();
      if(s.video){s.video.pause();timeText(s);}
      if(!s.failed)inform(s,'已暂停　按确定继续'+(s.notSaved?'　进度仅本次有效':''));
      return true;
    }
    function resume(s){
      if(current!==s || s.failed)return;
      s.wantsPlay=true;
      if(!s.ticket)return;
      if(s.video.ended){s.replay=true;seek(s,0,true);}
      s.buffering=true;
      inform(s,'准备继续播放…');
      arm(s,s.ticket);play(s,s.ticket);timeText(s);
    }
    function toggle(s){
      if(s!==current)return;
      if(s.failed){retry(s);return;}
      if(s.wantsPlay)suspend();else resume(s);
    }
    function seek(s,value,absolute=false){
      if(s!==current||!s.verified||!s.video||s.video.readyState<1||!Number.isFinite(s.video.duration))return false;
      const t=P.boundSeek(absolute?0:s.video.currentTime,value,s.video.duration);
      if(t===null)return false;
      if(Math.abs(t-s.video.currentTime)<.02)return true;
      s.seeking=true; s.guard.reset();
      try{s.video.currentTime=t;}
      catch(_){s.seeking=false;return false;}
      if(s.wantsPlay)arm(s,s.ticket);
      timeText(s);return true;
    }
    function controls(s,open){
      if(s.failed)return;
      s.controls.hidden=!open;s.open=open;
      focus(open?s.toggle:s.surface,false);
      if(open)s.surface.classList.remove('quiet');
      else if(s.started && s.wantsPlay && s.running)inform(s,'确定 暂停　左右 ±10 秒　下键 控制栏',true);
    }
    function release(s){
      clearTimeout(s.timeout);clearTimeout(s.fade);
      const video=s.video;s.video=null;s.ticket=null;
      s.running=false;s.guard.reset();s.verified=false;s.started=false;s.seeking=false;s.verifiedDuration=0;
      if(!video)return;
      if(s.frame!=null && video.cancelVideoFrameCallback)video.cancelVideoFrameCallback(s.frame);
      s.frame=null;video.pause();video.removeAttribute('src');video.load();video.remove();
      s.teardown={paused:video.paused,sourceCleared:!video.hasAttribute('src'),detached:!video.isConnected};
    }
    function leave(){
      const s=current;if(!s)return false;
      flush(s);current=null;
      const finalRoute=s.routes.snapshot();
      s.routes.stop();if(s.pending!=null)cancelAnimationFrame(s.pending);
      release(s);
      lastExit={...s.teardown,checkpoint:s.confirmedAt,phase:finalRoute.phase,trace:finalRoute.trace};
      overlayDetail.inert=false;panel.hidden=true;panel.replaceChildren();
      focus(s.origin?.isConnected?s.origin:overlayDetail.querySelector('#detail-play'),false);
      return true;
    }
    function retry(s){
      if(current!==s || !s.failed)return;
      const d=s.data,episode=s.episode;
      leave();open(d,episode);
    }
    function failClosed(s){
      s.failed=true;s.wantsPlay=false;s.open=false;s.controls.hidden=true;
      s.surface.classList.add('fault');
      text(s.caption,s.heading);
      inform(s,'本机样片无法播放，已停止尝试。按确定重试，按返回退出。');
      focus(s.surface,false);
    }
    function reject(s,ticket,reason){
      if(!active(s,ticket))return;
      flush(s);
      const next=s.routes.fail(ticket,reason);
      release(s);
      if(next)attach(s,next,'fallback');else failClosed(s);
    }
    function switchQuality(s){
      if(s!==current||!s.verified||!s.ticket)return;
      const next=s.routes.switchToOther(s.ticket);if(!next)return;
      flush(s);release(s);attach(s,next,'manual');
    }
    function attach(s,ticket,mode){
      if(s!==current || !s.routes.accepts(ticket))return;
      const video=document.createElement('video'),route=ticket.route;
      video.id='local-tv-video';video.playsInline=true;video.preload='auto';
      video.disablePictureInPicture=true;video.disableRemotePlayback=true;
      video.setAttribute('controlsList','nodownload noremoteplayback');
      Object.assign(s,{video,ticket,started:false,verified:false,buffering:false,verifiedDuration:0,
        lastDecoded:0,seeking:false,guard:P.create(),fallback:mode==='fallback',lastBeat:0});
      text(s.caption,s.heading+' · '+route.label);
      text(s.quality,route.key==='coastHD'?'切到 360p':'切到 720p');
      s.surface.prepend(video);
      inform(s,(mode==='fallback'?'原线路不可用，尝试备用画质':mode==='manual'?'正在切换画质':'已匹配本机样片，正在起播')+'…');
      const status=(event,fn)=>video.addEventListener(event,()=>{if(active(s,ticket)&&video===s.video)fn();});
      status('loadedmetadata',()=>{
        if(!R.matches(route,video)){reject(s,ticket,'incompatible');return;}
        s.verified=true;s.verifiedDuration=video.duration;
        const pos=Math.abs(s.confirmedDuration-video.duration)<.2 && s.confirmedAt<video.duration-.1?s.confirmedAt:0;
        s.guard=P.create(pos);
        if(pos>.02 && !seek(s,pos,true)){reject(s,ticket,'seek');return;}
        timeText(s);
        if(s.wantsPlay)play(s,ticket);
        else inform(s,'已暂停 · '+route.label+'　按确定继续');
      });
      status('playing',()=>{
        if(!s.wantsPlay || document.hidden){suspend();return;}
        s.running=true;s.guard.reset();timeText(s);
      });
      status('pause',()=>{s.running=false;s.guard.reset();timeText(s);});
      status('waiting',()=>{
        s.running=false;s.guard.reset();
        if(s.started&&s.wantsPlay&&!s.seeking){s.buffering=true;inform(s,'正在缓冲…');}
      });
      status('seeking',()=>{s.seeking=true;s.guard.reset();});
      status('seeked',()=>{s.seeking=false;s.guard.reset();timeText(s);});
      status('timeupdate',()=>{
        if(!video.requestVideoFrameCallback){
          const n=video.getVideoPlaybackQuality?.().totalVideoFrames ?? video.webkitDecodedFrameCount;
          if(Number.isFinite(n)&&n>s.lastDecoded){s.lastDecoded=n;sample(s,ticket,video.currentTime);}
        }
        timeText(s);
      });
      status('ended',()=>{
        clearTimeout(s.timeout);flush(s,true);s.wantsPlay=false;s.running=false;s.guard.reset();timeText(s);
        inform(s,'已播完本机样片　确定重播　返回详情');
      });
      status('error',()=>reject(s,ticket,'error'));
      video.src=route.file;
      observeFrames(s,ticket);arm(s,ticket);
    }
    function open(d,episode=null){
      if(current || R.describe(d).kind!=='sample')return false;
      const routeInfo=R.describe(d);
      if(routeInfo.episodes.length ? !routeInfo.episodes.includes(episode) : episode!==null)return false;
      const origin=document.activeElement;
      const surface=document.createElement('div');
      surface.className='local-surface';surface.tabIndex=-1;surface.setAttribute('aria-label','离线测试片播放器');
      const heading=d.title+(episode?' · 第 '+episode.split(':e')[1]+' 集':' · 电影')+' · 离线合成样片';
      const caption=text(document.createElement('header'),heading);caption.className='local-title';
      const notice=document.createElement('p');notice.className='local-notice';notice.setAttribute('role','status');
      const band=document.createElement('section');band.className='local-controls';band.hidden=true;
      band.setAttribute('aria-label','播放控制栏');
      const time=document.createElement('span');time.className='local-time';
      const progress=document.createElement('progress');progress.max=1;progress.value=0;
      progress.setAttribute('aria-label','播放时间轴');
      const bar=document.createElement('div');bar.className='local-buttons';
      const itemId=keyFor(d);
      const stored=library.listHistory({itemId}).find(row=>row.episodeId===episode&&!row.completed);
      const s={itemId,episode,origin,data:d,heading,caption,notice,time,progress,surface,controls:band,open:false,
        routes:R.makeSession(d,episode),running:false,started:false,seeking:false,wantsPlay:true,guard:P.create(),
        confirmedAt:stored?.positionSeconds||0,confirmedDuration:stored?.durationSeconds||0,
        writtenAt:0,dirty:false,replay:false,notSaved:false,failed:false,video:null,ticket:null};
      s.toggle=button('暂停',()=>toggle(s));
      const restart=button('从头播放',()=>{if(seek(s,0,true)){s.replay=true;resume(s);}});
      const back=button('返回详情',leave);
      s.quality=button('切换画质',()=>switchQuality(s));
      s.menu=[s.toggle,restart,back];
      bar.append(...s.menu);band.append(progress,time,bar);
      surface.append(caption,notice,band);
      panel.replaceChildren(surface);panel.hidden=false;overlayDetail.inert=true;current=s;
      focus(surface,false);
      inform(s,'正在匹配本机线路…');
      s.pending=requestAnimationFrame(()=>{
        if(s!==current)return;
        s.pending=null;
        const ticket=s.routes.begin();
        if(!ticket){failClosed(s);return;}
        if(s.routes.snapshot().alternatives>1){
          s.menu.splice(2,0,s.quality);
          bar.insertBefore(s.quality,back);
        }
        attach(s,ticket,'initial');
      });
      return true;
    }
    function handle(action){
      const s=current;if(!s)return false;
      if(action==='back'){if(s.open)controls(s,false);else leave();return true;}
      if(action==='down'){if(!s.open)controls(s,true);return true;}
      if(action==='up'){if(s.open)controls(s,false);return true;}
      if(action==='media'){toggle(s);return true;}
      if(action==='activate'){
        if(s.open && s.menu.includes(document.activeElement))document.activeElement.click();else toggle(s);
        return true;
      }
      if(action==='left'||action==='right'){
        const delta=action==='left'?-1:1;
        if(s.open){
          const index=s.menu.indexOf(document.activeElement);
          focus(s.menu[Math.max(0,Math.min(s.menu.length-1,index+delta))],false);
        } else if(seek(s,delta*10)){
          inform(s,fmt(s.video.currentTime)+(s.wantsPlay?'　左右 ±10 秒':'　已暂停，按确定继续'),s.wantsPlay);
        }
        return true;
      }
      return false;
    }
    document.addEventListener('visibilitychange',()=>{if(document.hidden)suspend();});
    return {open,handle,suspend,active:()=>!!current,
      diagnostics:()=>current?{
        open:true,controls:current.open,paused:current.video?.paused??true,seeking:current.seeking,playing:current.running,
        itemId:current.itemId,episodeId:current.episode,time:current.video?.currentTime||0,duration:current.verifiedDuration||0,
        checkpoint:current.confirmedAt,confirmed:current.started,route:current.routes.snapshot(),
        decoded:current.video?.getVideoPlaybackQuality?.().totalVideoFrames||0
      }:{open:false,lastExit}};
  }
  g.LiteFlixLocalPlayer=Object.freeze({make});
})(typeof window==='undefined'?globalThis:window);
