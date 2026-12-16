(function () {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const el = (tag, name, label) => {
    const node = document.createElement(tag);
    if (name) node.className = name;
    if (label != null) node.textContent = label;
    return node;
  };
  const append = (p, ...children) => { for (const c of children) p.appendChild(c); return p; };
  const icons = $('icons').content;
  const icon = (name) => {
    const i = icons.querySelector('[data-icon="' + name + '"]').cloneNode(true);
    i.setAttribute('aria-hidden','true'); return i;
  };
  const screens = [
    ['home','首页','home'],['movies','电影','film'],['series','剧集','series'],['live','直播','live'],
    ['favorites','收藏','favorite'],['history','观看历史','history'],['search','搜索','search']
  ];
  const styles = [
    ['#273449','#4f7777'],['#2b3552','#674775'],['#3d3748','#93644a'],['#142f46','#337887'],
    ['#403443','#805159'],['#212e58','#4e6897'],['#323d32','#617351'],['#4d3437','#8b4f48']
  ];
  const data = window.LiteFlixQaCatalog.get();
  const byId = new Map(data.map(d=>[d.id,d]));
  const routes=window.LiteFlixTvRoutes;
  const keyFor = routes.keyFor;
  const byKey = new Map(data.map(d=>[keyFor(d),d]));
  const badgeType=d=>d.type==='series'?'剧集':d.type==='live'?'直播':'电影';
  const knownEpisodes=d=>routes.describe(d).episodes;
  const epTitle=e=>{const m=/^s(\d+):e(\d+)$/.exec(e||'');return m?'第 '+m[1]+' 季 · 第 '+m[2]+' 集':'';};
  const fmt=seconds=>{const n=Math.max(0,Math.floor(seconds));return Math.floor(n/60)+':'+String(n%60).padStart(2,'0');};
  const bridge=window.LiteFlixTvPrivateStore;
  const storeOptions=bridge ? {storage:{
    getItem(){const v=bridge.read();return v==null?null:String(v);},
    setItem(_k,v){if(!bridge.write(v))throw new Error('offline write failed');}
  }} : {};
  const library=window.LiteFlixTVLibrary.create({...storeOptions,catalog:data.map(d=>({
    itemId:keyFor(d),title:d.title,year:d.date,kind:d.type==='series'?'tv':'movie',
    aliases:d.keywords.split(/\s+/).filter(Boolean)
  }))});
  const featured = [
    [0,'一封来自深空的讯号，让她重新选择回家的方向。'],
    [1,'在风吹得到的海岸，为每一本没人再读的书留一盏灯。'],
    [2,'随着穿过雪线的脚步，看群山从冬天走向春天。'],
    [3,'一桩旧事顺水重新出现，一座河城改了口风。'],
    [4,'抽屉深处有封没寄出的信，也有她不曾说完的话。'],
    [5,'当北城沉睡，几条陌生的路在凌晨汇成一次相逢。'],
    [6,'翻越山脊，趁太阳落海之前记录潮水里的声响。'],
    [7,'末班车站在雾中等着两个人，也等着一句告别。'],
  ].map(([i,description])=>({...data[i],description,hero:null}));
  const all = (r) => r.map(i=>byId.get(i));
  const specs = {
    home: [
      ['picks','精选电影',all(['night','last','yesterday','pier','dawn','letters','snow'])],
      ['series','最近加入',all(['minute','island','rhythm','yard','river','forest'])]
    ],
    movies: [['movies','全部电影',data.filter(x=>x.type==='movies')]],
    series: [['series','全部剧集',data.filter(x=>x.type==='series')]],
    live: [['channels','频道预览',data.filter(x=>x.type==='live')]]
  };
  const nav = $('nav'), view = $('view'), shell = $('shell'), detail = $('detail'), dialog = $('dialog-card');
  const keyboard = $('tv-keyboard'), keyboardBody = $('keyboard-body');
  const navButtons = new Map(), memory = new Map(), rowMemory = new Map(), scrollMemory = new Map();
  const railScroll = new Map();
  let screen = 'home', navKey = 'home', modal = null, savedFocus = null, area = 'nav';
  let query = '', heroToken = 0, heroSizeGuard = null, featuredIndex = 0, paintFeatured = null;
  let typing = null;
  const local = window.LiteFlixLocalPlayer.make({panel:$('local-player'),overlayDetail:detail,focus:putFocus,library,keyFor});
  function button(cls,label,action,ico) {
    const b=el('button',cls); b.type='button';
    if(ico) b.appendChild(icon(ico));
    b.appendChild(el('span',null,label)); b.addEventListener('click',action);
    return b;
  }
  for (const [id,label,i] of screens) {
    const b=button(null,label,()=>openScreen(id),i);
    b.dataset.area='nav'; b.dataset.screen=id;
    b.addEventListener('focus',()=>{area='nav';navKey=id;});
    navButtons.set(id,b);nav.appendChild(b);
  }
  function candidates(group) { return [...view.querySelectorAll('[data-focus-group="'+group+'"]')]; }
  function groupList() {
    return [...new Set([...view.querySelectorAll('[data-focus-group]')].map(x=>x.dataset.focusGroup))];
  }
  function findCard(key) { return [...view.querySelectorAll('[data-focus-key]')].find(x=>x.dataset.focusKey===key); }
  function markFocusable(n, group, key) {
    n.dataset.focusGroup=group;
    n.dataset.focusKey=key;
    n.addEventListener('focus',()=>{
      area='main';
      memory.set(screen,key);
      rowMemory.set(screen+'|'+group,key);
    });
    return n;
  }
  function putFocus(n,scroll=true) {
    if (!n || n.disabled) return false;
    n.focus({preventScroll:true});
    if (scroll && view.contains(n)) n.scrollIntoView({block:'nearest',inline:'nearest',behavior:'instant'});
    return document.activeElement===n;
  }
  function navFocus() { return putFocus(navButtons.get(screen),false); }
  function enterMain() {
    return putFocus(findCard(memory.get(screen)) || view.querySelector('[data-entry]') || view.querySelector('[data-focus-group]'));
  }
  function rememberScroll() {
    scrollMemory.set(screen,view.scrollTop);
    for(const rail of view.querySelectorAll('[data-rail]')) railScroll.set(screen+'|'+rail.dataset.rail,rail.scrollLeft);
  }
  function restoreScroll() {
    view.scrollTop=scrollMemory.get(screen)||0;
    for(const rail of view.querySelectorAll('[data-rail]')) rail.scrollLeft=railScroll.get(screen+'|'+rail.dataset.rail)||0;
  }
  function openScreen(id) {
    if (!navButtons.has(id)) return false;
    if (id!==screen) {
      rememberScroll();
      screen=id; render(); restoreScroll();
    }
    return enterMain() || navFocus();
  }
  function smallCard(item,group) {
    const d=item.entry ? item.media : item;
    const progress=item.entry||null;
    const series=progress?.episodeId ? epTitle(progress.episodeId) : '';
    const watched=progress ? (progress.completed?'已看完':'已看 '+fmt(progress.positionSeconds)+' / '+fmt(progress.durationSeconds)) : '';
    const b=el('button','card');
    b.type='button';
    b.setAttribute('aria-label',[d.title,badgeType(d),series,watched].filter(Boolean).join('，'));
    const a=el('div','card-image');
    const [c1,c2]=styles[d.tone];
    a.style.setProperty('--c1',c1);a.style.setProperty('--c2',c2);
    const status=routes.describe(d);
    append(a,el('small',null,badgeType(d)+' / ORIGINAL'),el('span',null,d.title.slice(0,2)));
    const chip=el('span','route-chip',status.label);
    chip.dataset.route=status.kind;
    a.appendChild(chip);
    if(progress && !progress.completed){
      const bar=el('span','progress'),level=el('i');
      level.style.width=Math.round(100*progress.positionSeconds/progress.durationSeconds)+'%';
      append(a,append(bar,level));
    }
    append(b,a,append(el('span','card-info'),el('b',null,d.title),
      el('small',null,[badgeType(d),series,watched || d.genre].filter(Boolean).join(' · '))));
    markFocusable(b,group,progress ? progress.focusKey : group+'|'+d.id);
    b.addEventListener('click',()=>openDetail(d,progress,group==='history'));
    return b;
  }
  function row(id,title,list){
    const section=el('section','section');
    section.dataset.section=id;
    const group=el('div','rail');group.dataset.rail=id;
    append(section,append(el('header','row-title'),el('h2',null,title),el('span',null,list.length+' 项')),group);
    for(const d of list)group.appendChild(smallCard(d,id));
    return section;
  }
  function withProgress(entries){
    return entries.map(entry=>({entry,media:byKey.get(entry.itemId)})).filter(x=>!!x.media);
  }
  function empty(text){return el('p','library-empty',text);}
  function localArtwork(descriptor) {
    return Boolean(descriptor && descriptor.permission==='documented' &&
      typeof descriptor.src==='string' && /^art\/[A-Za-z0-9_-]+\.(jpe?g|png|webp|avif)$/i.test(descriptor.src));
  }
  function artworkEligible(descriptor, naturalW, naturalH, cssW, cssH, dpr) {
    return Boolean(localArtwork(descriptor) && [naturalW,naturalH,cssW,cssH,dpr].every(n=>Number.isFinite(n)&&n>0) &&
      naturalW/naturalH>=1.6 && naturalW>=Math.ceil(cssW*dpr) && naturalH>=Math.ceil(cssH*dpr));
  }
  function heroImage(target,descriptor,poster) {
    const token=++heroToken; target.dataset.artMode='typographic';
    if (!localArtwork(descriptor)) return;
    const img=new Image();img.className='hero-art';img.alt='';
    img.decoding='async';
    img.addEventListener('load',()=>{
      if (token!==heroToken || !target.isConnected) return;
      const verifySize=()=>{
        if (token!==heroToken || !target.isConnected) return;
        const {width,height}=target.getBoundingClientRect();
        const ok=artworkEligible(descriptor,img.naturalWidth,img.naturalHeight,width,height,window.devicePixelRatio||1);
        if (ok && !img.isConnected) target.prepend(img);
        if (!ok && img.isConnected) img.remove();
        poster.hidden=ok;
        target.dataset.artMode=ok?'licensed-native-size':'typographic';
      };
      verifySize();
      if (window.ResizeObserver) {
        heroSizeGuard?.disconnect();
        heroSizeGuard=new ResizeObserver(verifySize);
        heroSizeGuard.observe(target);
      }
    },{once:true});
    img.src=descriptor.src;
  }
  function changeFeatured(delta) {
    const next=Math.max(0,Math.min(featured.length-1,featuredIndex+delta));
    if(next===featuredIndex)return false;
    featuredIndex=next;
    if(paintFeatured)paintFeatured();
    return true;
  }
  function makeHero() {
    const box=el('section','hero');
    box.setAttribute('aria-label','手动浏览精选片目');
    const kicker=el('p','kicker','本周精选  /  FEATURED');
    const title=el('h1'), meta=el('p','meta'), desc=el('p','desc');
    const start=button('pill primary','影片详情',()=>openDetail(featured[featuredIndex]),'play');
    start.dataset.entry='true';
    markFocusable(start,'hero','hero|play');
    const hint=el('p','hero-gesture-hint','遥控器左右键或触屏滑动');
    const copy=append(el('div','hero-copy'),kicker,title,meta,desc,append(el('div','actions'),start),hint);
    const posterTitle=el('b');
    const poster=append(el('div','stage-poster'),el('small',null,'LITEFLIX ORIGINAL'),posterTitle);
    poster.setAttribute('aria-hidden','true');
    function arrowButton(delta) {
      const b=el('button',delta>0?'forward':null);
      b.type='button'; b.tabIndex=-1;
      b.setAttribute('aria-label',delta>0?'下一张精选':'上一张精选');
      b.appendChild(icon('back'));
      b.addEventListener('mousedown',(e)=>e.preventDefault());
      b.addEventListener('click',()=>changeFeatured(delta));
      return b;
    }
    const prev=arrowButton(-1), next=arrowButton(1);
    const counter=el('output'); counter.id='slide-count';
    counter.setAttribute('aria-live','polite');
    counter.setAttribute('aria-atomic','true');
    const control=append(el('div','hero-pagination'),prev,counter,next);
    append(box,copy,poster,control);
    paintFeatured=()=>{
      if (box.isConnected===false && box.parentNode) return;
      const d=featured[featuredIndex];
      title.textContent=d.title;
      meta.textContent=d.date+'　·　'+d.genre+'　·　'+routes.describe(d).label;
      desc.textContent=d.description;
      posterTitle.textContent=d.title;
      start.querySelector('span').textContent='影片详情';
      counter.textContent=String(featuredIndex+1).padStart(2,'0')+'/'+String(featured.length).padStart(2,'0');
      prev.disabled=featuredIndex===0;next.disabled=featuredIndex===featured.length-1;
      const [c1,c2]=styles[d.tone];
      box.style.setProperty('--stage-glow',c2);
      box.style.setProperty('--stage-mid',c1);
      poster.style.setProperty('--poster-color',c2);
      heroSizeGuard?.disconnect(); heroSizeGuard=null;
      box.querySelector('.hero-art')?.remove();
      box.dataset.artMode='typographic';
      poster.hidden=false;
      const current=featuredIndex;
      requestAnimationFrame(()=>{if(box.isConnected&&current===featuredIndex)heroImage(box,d.hero,poster);});
    };
    paintFeatured();
    let touch=null, ignoreClickBefore=0;
    box.addEventListener('pointerdown',(e)=>{
      if(e.pointerType!=='touch'||!e.isPrimary)return;
      touch={id:e.pointerId,x:e.clientX,y:e.clientY,at:performance.now()};
    });
    box.addEventListener('pointercancel',(e)=>{if(touch?.id===e.pointerId)touch=null;});
    box.addEventListener('pointerup',(e)=>{
      if(!touch||touch.id!==e.pointerId)return;
      const {x,y,at}=touch;touch=null;
      const dx=e.clientX-x,dy=e.clientY-y;
      if(performance.now()-at>1500 || Math.abs(dx)<42 || Math.abs(dx)<Math.abs(dy)*1.4)return;
      ignoreClickBefore=performance.now()+400;
      changeFeatured(dx<0?1:-1);
    });
    box.addEventListener('click',(e)=>{
      if(performance.now()<ignoreClickBefore && e.detail>0){e.preventDefault();e.stopImmediatePropagation();}
    },true);
    return box;
  }
  function closeKeyboard(go) {
    if(!typing)return false;
    const {input,draft}=typing;
    typing=null;keyboard.hidden=true;shell.inert=false;
    keyboardBody.replaceChildren();
    if(go) {
      input.value=draft;
      input.dispatchEvent(new Event('input',{bubbles:true}));
      return putFocus(candidates('results')[0]||findCard('query|keyboard'),false);
    }
    return putFocus(findCard('query|keyboard')||input,false);
  }
  function openKeyboard(input) {
    if(modal||typing)return;
    const preview=el('output','keyboard-output',input.value||'按确定选字');
    preview.setAttribute('aria-live','polite');
    typing={input,draft:input.value};
    const key=(label,callback)=>button('pill',label,()=>{
      callback();
      if(typing) preview.textContent=typing.draft||'按确定选字';
    });
    const examples=el('div','keyboard-row');
    for(const term of ['星际','岛屿','雪线','山海','无声','未寄','夜航','零号']) {
      examples.appendChild(key(term,()=>{typing.draft=term;}));
    }
    const keys=el('div','keys');
    for(const row of ['1234567890','QWERTYUIOP','ASDFGHJKL','ZXCVBNM']) {
      const band=el('div','keyboard-row');
      for(const ch of row) band.appendChild(key(ch,()=>{if(typing.draft.length<80)typing.draft+=ch.toLowerCase();}));
      keys.appendChild(band);
    }
    const actions=el('div','keyboard-row keyboard-actions');
    append(actions,key('空格',()=>{if(typing.draft.length<80)typing.draft+=' ';}),key('删除',()=>{typing.draft=typing.draft.slice(0,-1);}),
      key('清空',()=>{typing.draft='';}),key('搜索',()=>closeKeyboard(true)),key('返回',()=>closeKeyboard(false)));
    keyboardBody.replaceChildren(el('h2',null,'遥控器搜索'),preview,examples,keys,actions);
    keyboard.hidden=false;shell.inert=true;
    putFocus(examples.firstElementChild,false);
  }
  function makeSearch() {
    const form=el('form','query-row');
    const input=el('input');input.id='query';input.type='search';input.placeholder='中文片名、别名或数字';input.value=query;
    input.setAttribute('aria-label','搜索片名或别名');
    markFocusable(input,'query','query|text');
    const open=button('pill primary','屏幕键盘',()=>openKeyboard(input),'search');
    open.dataset.entry='true';markFocusable(open,'query','query|keyboard');
    const bar=append(el('div','query-tools'),open,input);
    const output=el('div');output.id='search-results';
    function results() {
      const list=query ? library.search(query).map(hit=>byKey.get(hit.itemId)).filter(Boolean) : data.slice(0,5);
      output.replaceChildren();
      if (list.length) output.appendChild(row('results',query?'搜索结果':'热门示例',list));
      else output.appendChild(el('p',null,'没有匹配的测试条目。试试「星际」或「岛屿」。'));
    }
    input.addEventListener('input',()=>{query=input.value.trim();results();});
    form.addEventListener('submit',(e)=>{e.preventDefault();putFocus(candidates('results')[0]||input);});
    append(form,bar,output);
    results(); return form;
  }
  function render() {
    heroSizeGuard?.disconnect(); heroSizeGuard=null;paintFeatured=null;
    const label=screens.find(([k])=>k===screen)[1];
    for(const [k,b] of navButtons) k===screen ? b.setAttribute('aria-current','page') : b.removeAttribute('aria-current');
    view.replaceChildren();
    append(view,append(el('header','topline'),el('strong',null,'LITEFLIX TV · '+label),
      el('span',null,'本机测试 · '+data.length+' 条资料 / '+data.filter(d=>routes.describe(d).kind==='sample').length+' 部含样片')));
    if(screen==='home') view.appendChild(makeHero());
    else append(view,append(el('div','pagehead'),el('h1',null,label),
      el('p',null,screen==='search'?'用遥控屏幕键盘选择热词、输入英文或数字。':screen==='live'?'频道预览与点播独立，本机没有接入直播流。':'本机测试资料 · 标有「样片」的条目可以尝试播放，不是在线正片。')));
    if (screen==='search') view.appendChild(makeSearch());
    else if(screen==='favorites'){
      const ids=library.listFavorites();
      const items=ids.map(x=>byKey.get(x.itemId)).filter(Boolean);
      view.appendChild(items.length?row('favorites','我的收藏',items):empty(
        ids.length?'已保留收藏，但当前目录找不到对应片目。':'还没有收藏。在影片详情按确定即可收藏。'));
    }else if(screen==='history'){
      const items=withProgress(library.listHistory());
      view.appendChild(items.length?row('history','完整观看历史',items):empty('还没有观看记录。只有真实播放才会留下历史。'));
    }else{
      if(screen==='home'){
        const list=withProgress(library.listContinue());
        if(list.length)view.appendChild(row('continue','继续观看',list));
      }
      for(const [id,title,list] of specs[screen])view.appendChild(row(id,title,list));
    }
  }
  function openDetail(d, progress=null, fromHistory=false){
    const active=document.activeElement, rail=active?.closest('[data-rail]');
    savedFocus={key:active?.dataset.focusKey,scroll:view.scrollTop,x:rail?.scrollLeft||0,rail:rail?.dataset.rail};
    modal=d;detail.hidden=false;shell.inert=true;dialog.replaceChildren();
    const notice=el('p',null,'');notice.setAttribute('role','status');
    const itemId=keyFor(d), episodes=knownEpisodes(d);
    const preferred=episodes.includes(progress?.episodeId) ? progress.episodeId : (episodes[0]||null);
    const resumeCopy=progress&&!progress.completed ? ' · 已看 '+fmt(progress.positionSeconds) : '';
    const state=routes.describe(d);
    const summary=el('p','route-summary',state.note);
    summary.dataset.route=state.kind;
    append(dialog,el('p','kicker','LITEFLIX TV / '+state.label),el('h2',null,d.title),
      el('p','meta',[badgeType(d),d.date,d.genre].join(' · ')),summary);
    const collection=el('div','actions detail-actions');
    let play;
    if(episodes.length){
      const group=el('div','actions detail-episodes');group.setAttribute('aria-label','选择剧集');
      for(const episode of episodes){
        const label=epTitle(episode)+(episode===preferred ? resumeCopy : '');
        const b=button('pill '+(episode===preferred?'primary':''),label,()=>local.open(d,episode),'play');
        b.dataset.episode=episode;
        if(episode===preferred){b.id='detail-play';play=b;}
        group.appendChild(b);
      }
      dialog.appendChild(group);
    }else{
      const available=state.kind==='sample';
      play=button('pill primary',available?(resumeCopy?'继续播放':'播放本地测试片'):
        (d.type==='live'?'直播未接入':'查看状态'),()=>{
          if(available){local.open(d,null);return;}
          notice.textContent=state.kind==='live'?'直播示例未接入 · 没有直播流。':
            state.kind==='rights'?'授权待确认 · 本次没有播放。':
            state.kind==='web'?'未打开网页 · 不会当作直连播放。':
            state.kind==='fault'?'线路故障 · 请返回选择其他片目。':'仅有目录资料 · 没有启动播放器。';
        },available?'play':null);
      play.id='detail-play';collection.appendChild(play);
    }
    const favorite=button('pill','收藏',()=>{
      const status=library.toggleFavorite(itemId);
      if(!status.ok){notice.textContent='收藏未改动：已达上限或片目不可用。';return;}
      paintFavorite();
      notice.textContent=(status.active?'已收藏':'已取消收藏')+
        (status.persisted?'':'（本机存储暂不可用，仅本次打开有效）');
    },'favorite');
    const paintFavorite=()=>{const yes=library.isFavorite(itemId);favorite.querySelector('span').textContent=yes?'取消收藏':'收藏';
      favorite.setAttribute('aria-pressed',String(yes));};
    favorite.id='detail-favorite';paintFavorite();
    if(d.type!=='live')collection.appendChild(favorite);
    if(fromHistory&&progress){
      const remove=button('pill','移除这条历史',()=>{
        library.removeHistory(itemId,progress.episodeId);
        closeDetail();
      },'history');
      remove.id='detail-remove-history';collection.appendChild(remove);
    }
    const back=button('pill','返回栏目',closeDetail,'back');back.id='detail-back';collection.appendChild(back);
    append(dialog,collection,notice);
    putFocus(play||favorite||back,false);
  }
  function closeDetail(){
    if(!modal)return false;
    modal=null;detail.hidden=true;shell.inert=false;dialog.replaceChildren();
    const saved=savedFocus;
    if(['home','favorites','history'].includes(screen))render();
    view.scrollTop=saved?.scroll||0;
    if(saved?.rail){
      const rail=[...view.querySelectorAll('[data-rail]')].find(x=>x.dataset.rail===saved.rail);
      if(rail)rail.scrollLeft=saved.x;
    }
    if(!putFocus(findCard(saved?.key),false))enterMain()||navFocus();
    savedFocus=null;return true;
  }
  function arrow(direction) {
    if (modal||typing) {
      const from=document.activeElement;
      const buttons=[...(typing?keyboardBody:dialog).querySelectorAll('button')];
      const dst=window.LiteFlixTVNav.findNext(from.getBoundingClientRect(),
        buttons.filter(x=>x!==from).map(el=>({el,rect:el.getBoundingClientRect()})),direction);
      if (dst) putFocus(dst.el,false); return true;
    }
    if (area==='nav') {
      const i=screens.findIndex(([id])=>id===navKey);
      if(direction==='right') openScreen(navKey);
      if(direction==='up'&&i>0)putFocus(navButtons.get(screens[i-1][0]),false);
      if(direction==='down'&&i<screens.length-1)putFocus(navButtons.get(screens[i+1][0]),false);
      return true;
    }
    const active=document.activeElement, group=active.dataset.focusGroup;
    if (!group) return enterMain();
    if (direction==='left'||direction==='right') {
      if(group==='hero') {changeFeatured(direction==='left'?-1:1);return true;}
      const items=candidates(group), i=items.indexOf(active);
      if(direction==='left'&&i===0)return navFocus();
      const j=i+(direction==='left'?-1:1);
      if (items[j]) putFocus(items[j]);
      return true;
    }
    const groups=groupList(), i=groups.indexOf(group), j=i+(direction==='up'?-1:1), next=groups[j];
    if (next) {
      const remembered=findCard(rowMemory.get(screen+'|'+next));
      putFocus(remembered || candidates(next)[0]);
    }
    return true;
  }
  function key(action) {
    if(local.active())return local.handle(action);
    if (['left','right','up','down'].includes(action)) return arrow(action);
    if (action==='back') {
      if(typing)return closeKeyboard(false);
      if (modal) return closeDetail();
      if (area==='main') return navFocus();
      if (screen!=='home') { rememberScroll(); screen='home'; render(); restoreScroll(); return navFocus(); }
      return false; // let the host handle Back at the root.
    }
    if(action==='activate'&&document.activeElement.id==='query'){openKeyboard(document.activeElement);return true;}
    if(action==='activate' && document.activeElement.tagName==='BUTTON') {
      document.activeElement.click();return true;
    }
    return false;
  }
  const keys={ArrowLeft:'left',ArrowRight:'right',ArrowUp:'up',ArrowDown:'down',Enter:'activate',Escape:'back',BrowserBack:'back',MediaPlayPause:'media'};
  document.addEventListener('keydown',(event)=>{
    const action=keys[event.key]; if(!action)return;
    if (event.repeat && (action==='activate'||action==='media')) {event.preventDefault();return;}
    if (event.target.id==='query' && ['left','right','activate'].includes(action))return;
    if (key(action))event.preventDefault();
  });
  render();enterMain();
  window.LiteFlixTVHome={key,artworkEligible,suspend:()=>local.suspend(),diagnostics:()=>({
    screen,area,opened:modal?.id||null,item:document.activeElement?.dataset.focusKey||document.activeElement?.id,
    group:document.activeElement?.dataset.focusGroup||null,hero:document.querySelector('.hero')?.dataset.artMode,
    featuredIndex, featuredTotal:featured.length, featureId:featured[featuredIndex].id, query,
    routeKind:modal?routes.describe(modal).kind:null,
    library:{mode:library.status().mode,favorites:library.listFavorites().length,history:library.listHistory().length,continues:library.listContinue().length},
    keyboard:!!typing, playback:local.diagnostics(), catalogRevision:window.LiteFlixQaCatalog.revision, catalogCount:data.length,
    width:view.scrollWidth,viewport:view.clientWidth,vertical:view.scrollTop
  })};
})();
