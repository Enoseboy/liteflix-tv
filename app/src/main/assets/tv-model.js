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
    return {favorites,history,wishes:unique(arr(lib.wishes).filter(valid)).slice(0,500)};
  }
  const sectionCodes=['movies','series','youth','children','animation','englishAnimation','documentary','englishDocumentary'];
  const sectionState=['ready','empty','unclassified','loading','error'];
  function calendarDate(s){
    if(!/^\d{4}-\d\d-\d\d$/.test(s||''))return false;
    const d=new Date(s+'T00:00:00Z');
    return !isNaN(d.getTime())&&d.toISOString().slice(0,10)===s;
  }
  function taxonomy(input){
    const row=input&&typeof input==='object'?input:{};
    const labels=(v,re,max)=>unique(arr(v).filter(x=>typeof x==='string'&&re.test(x))).slice(0,max);
    const cms=/^[0-9A-Za-z \u3400-\u9fff·-]{1,24}$/;
    return {genres:labels(row.genres,/^[a-z][a-z-]{0,31}$/,32),
      sourceTypes:labels(row.sourceTypes,cms,12),langs:labels(row.langs,cms,12),
      originalLanguage:typeof row.originalLanguage==='string'&&/^[a-z]{2}$/.test(row.originalLanguage)
        ?row.originalLanguage:'',
      audience:['children','youth','other'].includes(row.audience)?row.audience:''};
  }
  function metadataStatus(input){
    const row=input&&typeof input==='object'?input:{};
    const state=['available','missing','invalid','partial'].includes(row.state)?row.state:'missing';
    const version=txt(row.version);
    return {state,version:/^[0-9]{1,9}(?:[.-][0-9]{1,9}){0,7}$/.test(version)?version:'',
      contract:['classification','meta'].includes(row.contract)?row.contract:'none',
      ignoredMeta:row.ignoredMeta===true,records:Number.isSafeInteger(row.records)&&row.records>0?row.records:0,
      invalidCount:Number.isSafeInteger(row.invalidCount)&&row.invalidCount>0?row.invalidCount:0};
  }
  function derive(model,map,data){
    // Taxonomy belongs to the validated native snapshot. No guesses from title,
    // country, poster, or membership in an unrelated curated rail.
    const all=data.filter(x=>!x.test&&x.type!=='live');
    const lookup=ids=>unique(arr(ids)).filter(valid).map(id=>map.get(id)).filter(x=>x&&!x.test&&x.type!=='live');
    const status=(model.catalogStatus||{}).catalog||{};
    const defaultState=all.length?'ready':model.refreshing?'loading':
      status.error?'error':status.lastSuccessMs?'empty':'loading';
    const sections={};
    for(const k of sectionCodes){
      const v=(model.sections||{})[k]||{};
      const broad=k==='movies'||k==='series';
      const entries=broad?all.filter(x=>x.type===k):lookup(v.ids);
      const state=entries.length?'ready':!all.length?defaultState:
        broad?'empty':sectionState.includes(v.state)&&v.state!=='ready'?v.state:
        v.state==='ready'?'error':'unclassified';
      sections[k]={state,entries,totalCount:Math.max(0,Math.trunc(v.totalCount)||all.length),
        knownCount:Math.max(0,Math.trunc(v.knownCount)||0)};
    }
    const d=model.discovery||{};
    const groups=rows=>{
      const seen=new Set();
      return arr(rows).filter(r=>{
        if(!r||!valid(r.id)||!txt(r.title)||seen.has(r.id))return false;
        seen.add(r.id);return true;
      }).map(r=>({id:r.id,title:txt(r.title),entries:lookup(r.ids)}));
    };
    const calendar=lookup(model.calendar).filter(x=>calendarDate(x.date));
    const years=unique(arr(d.yearChoices).filter(y=>typeof y==='string'&&/^\d{4}$/.test(y))).slice(0,24);
    const today=calendarDate(d.today)?d.today:'';
    const state=sectionState.includes(d.state)?d.state:defaultState;
    const discovery={state,today,years,calendar,metadata:metadataStatus(d.metadata),ranking:groups(model.rankings),
      topics:groups(Array.isArray(d.topics)?d.topics:arr(model.rails).filter(r=>r&&r.id!=='trending').slice(0,12))};
    return {sections,discovery,all,defaultState};
  }
  function timeline(d,selector){
    const soon=selector==='soon';
    if(soon&&!d.today||!soon&&!d.years.includes(selector))return [];
    // Include the original index to preserve ties on TV WebView versions
    // that do not implement stable Array.sort yet.
    const selected=d.calendar.map((item,order)=>({item,order}))
      .filter(x=>soon?x.item.date>d.today:x.item.date.slice(0,4)===selector)
      .sort((a,b)=>{
        const left=a.item.date,right=b.item.date;
        return left===right?a.order-b.order:(left<right?-1:1)*(soon?1:-1);
      });
    const months=[];
    for(const {item} of selected){
      const key=item.date.slice(0,7);
      let month=months[months.length-1];
      if(!month||month.key!==key)months.push(month={key,days:[],entries:[]});
      let day=month.days[month.days.length-1];
      if(!day||day.key!==item.date)month.days.push(day={key:item.date,entries:[]});
      day.entries.push(item);
      month.entries.push(item);
    }
    return months;
  }
  // The native shell owns provenance. Only a packaged first-party debug sample gets an
  // exact local stem. Catalogue URLs or a row claiming to own some image never
  // reach img.src. Release rejects the private fixture paths in native code.
  function imageStem(row,test){
    const kit=row && row.originalArtwork;
    return test && row.sample===true && row.type==='series' && kit && kit.schema===1 &&
      kit.item===row.id && typeof kit.stem==='string' && /^[a-z][a-z0-9-]{0,23}$/.test(kit.stem)
      ?kit.stem:null;
  }
  function imageSpec(stem,kind,w,h,dpr) {
    if(typeof stem!=='string' || !/^[a-z][a-z0-9-]{0,23}$/.test(stem) ||
       ![w,h,dpr].every(x=>Number.isFinite(x)&&x>0))return null;
    const needW=Math.ceil(w*dpr),needH=Math.ceil(h*dpr);
    const presets=kind==='hero'?[['wide',1920,1080],['uhd',3840,2160]]:kind==='cover'?[['cover',720,1080]]:[];
    const size=presets.find(s=>s[1]>=needW && s[2]>=needH);
    return size?{src:'art/'+stem+'-'+size[0]+'.webp',width:size[1],height:size[2],kind,permission:'documented'}:null;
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
      const debug=arr(model.debugIds).includes(id);
      const publisher=type==='movies' && !debug && arr(model.publisherIds).includes(id);
      const sample=row.sample===true&&debug;
      const tone=Array.from(id).reduce((v,k)=>(31*v+k.charCodeAt(0))%8,0);
      map.set(id,{id,title,type,date,genre,country,tone,rating,summary,
        artwork:imageStem(row,arr(model.debugIds).includes(id)),
        metadata:taxonomy(type==='live'?null:row.metadata),
        year:/^\d{4}/.test(date)?date.slice(0,4):'',
        description:summary||[genre,country].filter(Boolean).join('  ·  ')||'暂无简介',
        keywords:txt(row.keywords),index:fold([title,genre,country,date,txt(row.keywords)].join(' ')),
        sample,publisher,
        boundRoutes:(sample||publisher)?row.boundRoutes:null,
        test:debug,routeKind:row.routeKind||'',restricted:row.restricted===true,
        runtimePlayable:row.runtimePlayable===true,
        officialPage:type==='live' && row.routeKind==='PAGE' && row.restricted!==true && row.officialPage===true});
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
    const details=derive(model,map,data);
    const action=model.localAction||{};
    const localAction=data.some(x=>x.test && x.sample) && valid(action.id) &&
      action.id.startsWith('tv:lf-') && !map.has(action.id) && action.episode==='s1:e1' &&
      txt(action.label) && txt(action.note)?
      {id:action.id,episode:action.episode,label:txt(action.label).slice(0,24),note:txt(action.note).slice(0,80)}:null;
    return {data,map,rails,featured,sections:details.sections,discovery:details.discovery,all:details.all,
      defaultState:details.defaultState,lib:parseLibrary(model.library),ready:model.schema===1,
      localAction,embeddedEvidence:arr(model.embeddedEvidence).filter(x=>x&&typeof x.title==='string'&&
        Number.isInteger(x.services)&&[1,2,3,4].includes(x.services)&&x.deviceAccepted===false&&x.silent===true&&
        Number.isInteger(x.height)&&x.height>0&&Number.isInteger(x.width)&&x.width>0).slice(0,64).map(x=>({id:valid(x.id)?x.id:'',title:x.title.slice(0,256),width:x.width,height:x.height,services:x.services,deviceAccepted:false,silent:true,artwork:verifiedEvidenceArt(x.id,x.artwork)})),
      counts:model.catalogStatus||{},revision:txt(model.revision),version:txt(model.version),
      refreshing:model.refreshing===true,pinyin:model.pinyin===true};
  }
  function verifiedEvidenceArt(id,a){
    const file=({ 'nasa-svs-14319-concert':'art/nasa-earth-concert.jpg',
      'nasa-svs-4893-shadow':'art/nasa-south-pole.jpg' })[id];
    const dims=id==='nasa-svs-14319-concert'?[3840,2160]:[1920,1080];
    return a&&file&&a.file===file&&a.width===dims[0]&&a.height===dims[1]&&typeof a.credit==='string'?
      {file,width:a.width,height:a.height,credit:a.credit.slice(0,256)}:null;
  }
  function routeCount(d,episode){
    if(!d||!(d.sample&&d.test||d.publisher===true)||!/^s[1-9][0-9]*:e[1-9][0-9]*$/.test(episode))return 0;
    const n=(d.boundRoutes||{})[episode];
    return Number.isSafeInteger(n)&&n>0&&n<=64?n:0;
  }
  function describe(d){
    if(d.publisher) return {kind:'publisher',label:'官方授权',note:'使用发布方的完整影片；实际是否起播以播放器为准。'};
    if(d.sample) return {kind:'sample',label:'本地样片',note:'原创测试信号，只验证本地播放，不代表在线片源。'};
    if(d.type==='live') {
      if(d.restricted&&d.runtimePlayable!==true)return {kind:'rights',label:'需授权',note:'该频道需要额外访问条件，没有自动打开。'};
      if(d.routeKind==='PAGE')return {kind:'web',label:d.officialPage?'官网入口':'官网待确认',note:d.officialPage?
        '将在应用内独立打开该频道官网，不是直连直播。依赖脚本、登录或触控的页面可能无法观看。返回键回到这里。':
        '官网入口暂未确认，没有自动打开。网页不等于可播放的直播线路。'};
      if(d.routeKind==='DIRECT')return {kind:'live',label:'直播',note:'直连直播线路；实际是否可播以播放器网络结果为准。'};
      return {kind:'live',label:'直播目录',note:'频道资料已收录，直播线路尚未获准播放。'};
    }
    return {kind:'catalog',label:'片库资料',note:'已收录资料，暂无经确认的可用线路。'};
  }
  function livePlayable(d){return !!(d&&d.type==='live'&&d.routeKind==='DIRECT'&&(!d.restricted||d.runtimePlayable===true));}
  // Scope is an allow-list, not a search hint. Missing sections must never fall
  // through to a global result set (which can also contain channels and samples).
  function scopeItems(doc,key,filter={}){
    if(!key)return doc.data;
    const list=key==='all'?doc.all:sectionCodes.includes(key)?doc.sections[key].entries:[];
    return list.filter(item=>(!filter.year||item.year===filter.year)&&(!filter.country||item.country===filter.country));
  }
  function search(items,needle){
    const q=fold(needle);
    if(!q)return items.slice(0,6);
    return items.filter(x=>x.index.includes(q)).sort((a,b)=>{
      const score=v=>fold(v.title)===q?0:fold(v.title).startsWith(q)?1:2;
      return score(a)-score(b);
    });
  }
  // Use actual completed history and the native catalogue episode sequence only.
  // This is a suggestion, not a verified playback route or a synthetic watch record.
  function nextUp(history,map,episodesFor){
    const seen=new Set(), out=[];
    for(const h of arr(history)){
      if(!h||seen.has(h.itemId))continue;
      seen.add(h.itemId);
      const media=map.get(h.itemId);
      if(!h.completed||!media||media.type!=='series'||media.test||
          history.some(x=>x.itemId===h.itemId&&!x.completed))continue;
      const episodes=unique(arr(episodesFor(h.itemId)).filter(x=>/^s[1-9]\d*:e[1-9]\d*$/.test(x)));
      const at=episodes.indexOf(h.episodeId); if(at<0)continue;
      const target=episodes.slice(at+1).find(ep=>!history.some(x=>x.itemId===h.itemId&&x.episodeId===ep&&x.completed));
      if(target)out.push({media,nextEpisode:target});
      if(out.length>=12)break;
    }
    return out;
  }
  function nextIndex(index,delta,count){
    return count>0?((index+delta)%count+count)%count:0;
  }
  function pages(list,offset,max){
    const total=Math.max(1,Math.ceil(list.length/max));
    const index=Math.max(0,Math.min(total-1,offset|0));
    return {total,index,items:list.slice(index*max,(index+1)*max)};
  }
  return {imageSpec,parseData,parseLibrary,describe,livePlayable,routeCount,scopeItems,search,nextUp,nextIndex,pages,parse,valid,unique,timeline,calendarDate};
});
