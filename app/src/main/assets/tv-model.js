(function (root, factory) {
  'use strict';
  const api=factory();
  if(typeof module==='object'&&module.exports) module.exports=api;
  else root.LiteFlixModel=api;
})(typeof window==='undefined'?this:window,function(){
  'use strict';
  const valid=id=>typeof id==='string'&&/^[a-zA-Z0-9][-a-zA-Z0-9._:]{0,95}$/.test(id);
  const arr=x=>Array.isArray(x)?x:[];
  const txt=x=>typeof x==='string'?x.trim():'';
  const unique=x=>Array.from(new Set(x));
  const flat=x=>txt(x).toLowerCase().replace(/[\s_·:.\-，]+/g,'');
  const fold=x=>typeof String.prototype.normalize==='function'?flat(x).normalize('NFKC'):flat(x);
  function parse(raw){
    try {return typeof raw==='string'?JSON.parse(raw):raw;} catch(ignored) {return null;}
  }
  function parseLibrary(raw){
    const lib=parse(raw)||{};
    const favorites=unique(arr(lib.favorites).filter(valid));
    const seen=new Set();
    const history=[];
    for(const h of arr(lib.history)){
      if(!h||!valid(h.itemId)||!/^s[1-9]\d*:e[1-9]\d*$/.test(h.episodeId)||
        !Number.isFinite(h.durationMs)||!Number.isFinite(h.positionMs)||h.positionMs<=0||
        h.positionMs>h.durationMs||h.durationMs>86400000)continue;
      const token=h.itemId+'|'+h.episodeId;
      if(seen.has(token))continue;
      seen.add(token);
      history.push({itemId:h.itemId,episodeId:h.episodeId,positionSeconds:h.positionMs/1000,
        durationSeconds:h.durationMs/1000,completed:h.completed===true,focusKey:'history|'+token});
    }
    return {favorites,history};
  }
  function parseData(raw){
    const model=parse(raw)||{};
    const source=model.schema===1?arr(model.items):[];
    const map=new Map();
    for(const row of source){
      if(!row||!valid(row.id)||map.has(row.id)||!txt(row.title)||!['movies','series','live'].includes(row.type))continue;
      const id=row.id, title=txt(row.title), date=txt(row.date), genre=txt(row.genre), country=txt(row.country);
      const type=row.type, rating=Number.isFinite(row.rating)&&row.rating>0?row.rating:null;
      const summary=txt(row.summary);
      const tone=Array.from(id).reduce((v,k)=>(31*v+k.charCodeAt(0))%8,0);
      map.set(id,{id,title,type,date,genre,country,tone,rating,summary,
        year:/^\d{4}/.test(date)?date.slice(0,4):'',
        description:summary||[genre,country].filter(Boolean).join('  ·  ')||'暂无简介',
        keywords:txt(row.keywords),index:fold([title,genre,country,date,txt(row.keywords)].join(' ')),
        sample:row.sample===true&&arr(model.debugIds).includes(id),
        test:arr(model.debugIds).includes(id),routeKind:row.routeKind||'',restricted:row.restricted===true});
    }
    const data=Array.from(map.values());
    const lookup=ids=>unique(arr(ids)).map(id=>map.get(id)).filter(Boolean);
    const rails=arr(model.rails).filter(x=>x&&valid(x.id)&&txt(x.title)).map(x=>
      ({id:'rail-'+x.id,title:txt(x.title),items:lookup(x.ids).slice(0,35)})).filter(x=>x.items.length);
    const featured=lookup(model.featured).filter(x=>x.type!=='live').slice(0,16);
    for(const item of data){
      if(featured.length>=12)break;
      if(item.type!=='live'&&!item.test&&!featured.some(x=>x.id===item.id))featured.push(item);
    }
    return {data,map,rails,featured,lib:parseLibrary(model.library),ready:model.schema===1,
      counts:model.catalogStatus||{},revision:txt(model.revision),version:txt(model.version),
      refreshing:model.refreshing===true,pinyin:model.pinyin===true};
  }
  function describe(d){
    if(d.sample) return {kind:'sample',label:'本地样片',note:'原创测试信号，只验证本地播放，不代表在线片源。'};
    if(d.type==='live') {
      if(d.restricted)return {kind:'rights',label:'需授权',note:'该频道需要额外访问条件，没有自动打开。'};
      if(d.routeKind==='PAGE')return {kind:'web',label:'官网页面',note:'网页控制播放，当前未打开；网页不是直连直播流。'};
      return {kind:'live',label:'直播目录',note:'频道资料已收录，直播线路尚未获准播放。'};
    }
    return {kind:'catalog',label:'片库资料',note:'已收录资料，暂无经确认的可用线路。'};
  }
  function search(items,needle){
    const q=fold(needle);
    if(!q)return items.slice(0,6);
    return items.filter(x=>x.index.includes(q)).sort((a,b)=>{
      const score=v=>fold(v.title)===q?0:fold(v.title).startsWith(q)?1:2;
      return score(a)-score(b);
    });
  }
  function nextIndex(index,delta,count){
    return count>0?((index+delta)%count+count)%count:0;
  }
  function pages(list,offset,max){
    const total=Math.max(1,Math.ceil(list.length/max));
    const index=Math.max(0,Math.min(total-1,offset|0));
    return {total,index,items:list.slice(index*max,(index+1)*max)};
  }
  return {parseData,parseLibrary,describe,search,nextIndex,pages,parse,valid,unique};
});
