/* Offline resolver: a catalogue row is not a playable URI, and a matching candidate is not proof of playback. */
(function (g, factory) {
  'use strict';
  const common = typeof module === 'object' && module.exports;
  const api=factory(Boolean(common));
  if (common) module.exports=api; else g.LiteFlixTvRoutes=api;
})(typeof window==='undefined'?globalThis:window,function(testing) {
  'use strict';
  const freeze=Object.freeze;
  const assets=freeze({
    signal:freeze({file:'fixture-sample.mp4',label:'原画 540p',cut:'signal-35',width:960,height:540,duration:35}),
    coastHD:freeze({file:'fixture-island-e2-720.mp4',label:'高清 720p',cut:'coast-24',width:1280,height:720,duration:24}),
    coastSD:freeze({file:'fixture-island-e2-360.mp4',label:'流畅 360p',cut:'coast-24',width:640,height:360,duration:24})
  });
  const keyFor=d=>{
    if(!d||typeof d.id!=='string'||!/^[-a-z0-9_]{1,44}$/.test(d.id))return null;
    return d.type==='series'?'tv:'+d.id:d.type==='movies'?'movie:'+d.id:d.type==='live'?'live:'+d.id:null;
  };
  const episodes=freeze(['s1:e1','s1:e2']),none=freeze([]);
  const block=(kind,label,note)=>freeze({kind,label,note,episodes:none});
  const metadata=block('metadata','仅有资料','片库里有这条资料，但未匹配到播放线路。');
  const live=block('live','直播预览','直播示例未接入。频道和点播分开处理，不会调用点播播放器。');
  const notices=freeze({
    'movie:letters':freeze({kind:'sample',label:'本机样片',episodes:none,note:'原创测试片，时长 35 秒。按确定后匹配本机文件，实际起播才记入历史。'}),
    'tv:island':freeze({kind:'sample',label:'两集样片',episodes,note:'第一集为 35 秒信号图，第二集为 24 秒动态色块。第二集支持同集切换画质。'}),
    'movie:snow':block('rights','授权待确认','播放授权尚未确认。只展示资料，不加载媒体。'),
    'tv:river':block('web','仅限网页','仅有网页入口，不是视频直连。此离线测试版不打开外部网页。'),
    'movie:night':block('fault','线路故障','示例线路预检失败，没有可用的备用线路。没有启动播放器。')
  });
  function describe(d){
    const itemId=keyFor(d);
    return itemId?.startsWith('live:') ? live : notices[itemId] || metadata;
  }
  // Only these local, generated assets are eligible. No path, URL, provider response, or JS bridge
  // method is accepted from the programme catalogue or from the requester.
  const allow=freeze([
    freeze({itemId:'movie:letters',episodeId:null,cut:'signal-35',asset:'signal',kind:'direct',rights:'original'}),
    freeze({itemId:'tv:island',episodeId:'s1:e1',cut:'signal-35',asset:'signal',kind:'direct',rights:'original'}),
    freeze({itemId:'tv:island',episodeId:'s1:e2',cut:'coast-24',asset:'coastHD',kind:'direct',rights:'original'}),
    freeze({itemId:'tv:island',episodeId:'s1:e2',cut:'coast-24',asset:'coastSD',kind:'direct',rights:'original'})
  ]);
  const fields=freeze(Object.keys(allow[0]));
  function select(d,episodeId,records){
    const itemId=keyFor(d),info=describe(d);
    const denied=reason=>freeze({status:reason,itemId,episodeId,routes:none});
    if(info.kind!=='sample')return denied(info.kind);
    if(info.episodes.length ? !info.episodes.includes(episodeId) : episodeId!==null)return denied('unknown-episode');
    if(!Array.isArray(records))return denied('unavailable');
    const routes=[],seen=new Set();
    for(const r of records){
      if(!r||typeof r!=='object'||r.itemId!==itemId||r.episodeId!==episodeId||
        Object.keys(r).length!==fields.length||seen.has(r.asset))continue;
      const fixed=allow.find(rule=>fields.every(k=>Object.prototype.hasOwnProperty.call(r,k)&&rule[k]===r[k]));
      if(!fixed||assets[fixed.asset].cut!==fixed.cut)continue;
      seen.add(fixed.asset);
      routes.push(freeze({itemId,episodeId,key:fixed.asset,...assets[fixed.asset]}));
    }
    return routes.length ? freeze({status:'candidate',itemId,episodeId,routes:freeze(routes)}) : denied('unavailable');
  }
  function resolve(d,episodeId=null){return select(d,episodeId,allow);}
  function matches(track,media) {
    return Boolean(track && media && Number.isFinite(media.duration) &&
      Math.abs(media.duration-track.duration)<=.15 && media.videoWidth===track.width && media.videoHeight===track.height);
  }
  // Session-local attempt tickets. A late onerror from route A can never replace a running B.
  function makeSession(d,episodeId=null) {
    const request=freeze({id:d?.id,type:d?.type});
    let plan=null,current=null,generation=0,phase='resolving',reason=null;
    const tried=new Set(),trace=[];
    function mark(next,info=null) {
      phase=next;reason=info;
      trace.push(freeze({stage:next,asset:current?.route.key||null,reason,attempt:generation}));
      if(trace.length>24)trace.shift();
    }
    mark('resolving');
    function start(route,why) {
      tried.add(route.key);
      current=freeze({generation:++generation,route});
      mark('starting',why);
      return current;
    }
    function begin(){
      if(phase!=='resolving')return null;
      plan=resolve(request,episodeId);
      if(!plan.routes.length){mark('blocked',plan.status);return null;}
      mark('matched');
      return start(plan.routes[0],'initial');
    }
    function accepts(ticket) {
      return Boolean(ticket && ticket===current && (phase==='starting'||phase==='confirmed'));
    }
    function confirm(ticket) {
      if(!accepts(ticket))return false;
      if(phase!=='confirmed')mark('confirmed');
      return true;
    }
    function fail(ticket,why) {
      if(!accepts(ticket))return null;
      const msg=['error','timeout','incompatible','play-rejected','seek'].includes(why)?why:'error';
      mark('rejected',msg);
      const next=plan.routes.find(t=>!tried.has(t.key)&&t.cut===ticket.route.cut);
      current=null;
      if(!next){mark('failed',msg);return null;}
      return start(next,'fallback');
    }
    function switchToOther(ticket){
      if(!accepts(ticket))return null;
      const next=plan.routes.find(t=>t.key!==ticket.route.key&&t.cut===ticket.route.cut);
      if(!next)return null;
      // Only an explicit viewer action can re-admit a previous route.
      tried.clear();
      return start(next,'manual');
    }
    function stop(){
      if(phase!=='closed'){current=null;mark('closed');}
    }
    function snapshot(){
      return {phase,reason,attempt:generation,route:current?.route.key||null,
        alternatives:plan?.routes.length||0,trace:trace.slice()};
    }
    return freeze({begin,accepts,confirm,fail,switchToOther,stop,snapshot});
  }
  const api={keyFor,describe,resolve,matches,makeSession};
  if(testing)api.test=freeze({select,allow});
  return freeze(api);
});
