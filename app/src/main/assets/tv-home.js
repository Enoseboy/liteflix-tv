(function () {
  'use strict';
  if(!Element.prototype.replaceChildren) Element.prototype.replaceChildren=function(...nodes){while(this.firstChild)this.removeChild(this.firstChild);for(const v of nodes)this.appendChild(v);};
  if(!String.prototype.padStart)String.prototype.padStart=function(size,c){let t=String(this);while(t.length<size)t=c+t;return t;};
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
    ['home','首页','home'],['movies','电影','film'],['series','剧集','series'],
    ['zones','内容专区','zones'],['aggregate','影视聚合','discover'],['mine','我的','user']
  ];
  const labels = {wishes:'想看 / 缺片',favorites:'收藏',history:'观看历史',search:'搜索',settings:'设置',samples:'本地样片',all:'全部片库'};
  for(const [code,label] of screens)labels[code]=label;
  const childParent={wishes:'mine',favorites:'mine',history:'mine',settings:'mine',samples:'mine'};
  const scene={zone:'youth',language:{animation:'all',documentary:'all'},aggregate:'live',
    ranking:'',topics:'',calendar:'soon',months:new Map(),days:new Map()};
  const branchStack=[];
  function parentTab(){
    return childParent[screen]||((screen==='all'||screen==='search')&&branchStack.length
        ?branchStack[0].root:screen);
  }
  const styles = [
    ['#273449','#4f7777'],['#2b3552','#674775'],['#3d3748','#93644a'],['#142f46','#337887'],
    ['#403443','#805159'],['#212e58','#4e6897'],['#323d32','#617351'],['#4d3437','#8b4f48']
  ];
  const bridge=window.LiteFlixTV;
  const M=window.LiteFlixModel;
  const routes=M;
  const keyFor=d=>d.id;
  const badgeType=d=>d.type==='series'?'剧集':d.type==='live'?'直播':'电影';
  const epTitle=e=>{const m=/^s(\d+):e(\d+)$/.exec(e||'');return m?'第 '+m[1]+' 季 · 第 '+m[2]+' 集':'';};
  const fmt=seconds=>{const n=Math.max(0,Math.floor(seconds));return Math.floor(n/60)+':'+String(n%60).padStart(2,'0');};
  let doc,data,byKey,featured,lib,queued=false;
  const pager=new Map(), filters=new Map();
  let restoring='', dualEvidenceOnly=false;
  const library={
    listFavorites:()=>lib.favorites.map(itemId=>({itemId})),
    listHistory:()=>lib.history,
    listContinue:()=>lib.history.filter(x=>!x.completed),
    isFavorite:itemId=>lib.favorites.includes(itemId),
    toggleFavorite(itemId) {
      const ok=bridge.toggleFavorite(itemId);
      lib=M.parseLibrary(bridge.library());
      return {ok,active:this.isFavorite(itemId),persisted:ok};
    },
    removeHistory(itemId,episodeId) {
      bridge.forgetHistory(itemId,episodeId);
      lib=M.parseLibrary(bridge.library());
    },
    search:(q,rows)=>M.search(rows,q)
  };
  function load(){
    const before=featured&&featured[featuredIndex];
    doc=M.parseData(bridge.bootstrap());
    data=doc.data;byKey=doc.map;featured=doc.featured;lib=doc.lib;
    featuredIndex=Math.max(0,before?featured.findIndex(x=>x.id===before.id):0);
    $('footer').textContent=doc.version?'v'+doc.version:'本机模式';
  }
  const nav = $('nav'), view = $('view'), shell = $('shell'), detail = $('detail'), dialog = $('dialog-card');
  const keyboard = $('tv-keyboard'), keyboardBody = $('keyboard-body');
  const navButtons = new Map(), memory = new Map(), rowMemory = new Map(), scrollMemory = new Map();
  const railScroll = new Map();
  let screen = 'home', navKey = 'home', modal = null, savedFocus = null, area = 'nav';
  let query = '', featuredIndex = 0, paintFeatured = null;
  let typing = null, scope='';
  let playbackSeq=0, detailPlayback=null;
  const searchHistory=new Map();
  const scopeLabels={movies:'电影',series:'剧集',all:'全部片库',youth:'少儿',children:'儿童',
    animation:'动画',englishAnimation:'英语动画',documentary:'纪录片',englishDocumentary:'英文纪录片'};
  function activeScope(){
    if(screen==='zones'){
      const zone=scene.zone;
      if(scene.language[zone]==='en')return zone==='animation'?'englishAnimation':'englishDocumentary';
      return zone;
    }
    return ['movies','series','all'].includes(screen)?screen:'';
  }
  function scopeData(){return M.scopeItems(doc,scope,filters.get(scope)||{});}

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
      const actual=n.dataset.focusKey||key;
      memory.set(screen,actual);
      rowMemory.set(screen+'|'+group,actual);
    });
    return n;
  }
  function putFocus(n,scroll=true) {
    if (!n || n.disabled) return false;
    n.focus({preventScroll:true});
    if (scroll && view.contains(n)) n.scrollIntoView({block:'nearest',inline:'nearest',behavior:'auto'});
    return document.activeElement===n;
  }
  function scrollByStep(box,direction) {
    if(!box || box.scrollHeight<=box.clientHeight)return false;
    const before=box.scrollTop;
    const step=Math.max(120,Math.round(box.clientHeight*0.35));
    box.scrollTop=Math.max(0,Math.min(box.scrollHeight-box.clientHeight,before+(direction==='down'?step:-step)));
    return box.scrollTop!==before;
  }
  function navFocus() { return putFocus(navButtons.get(parentTab())||navButtons.get("home"),false); }
  function enterMain() {
    return putFocus(findCard(memory.get(screen)) || view.querySelector('[data-entry]') || view.querySelector('[data-focus-group]:not([data-focus-group=toolbar])')||findCard('toolbar|search'));
  }
  function rememberScroll() {
    scrollMemory.set(screen,view.scrollTop);
    for(const rail of view.querySelectorAll('[data-rail]')) railScroll.set(screen+'|'+rail.dataset.rail,rail.scrollLeft);
  }
  function showChoice(rail) {
    if(!rail.classList.contains('chip-track')||rail.scrollWidth<=rail.clientWidth)return;
    const selected=rail.querySelector('[aria-pressed=true]');
    if(!selected)return;
    const item=selected.getBoundingClientRect(),bounds=rail.getBoundingClientRect();
    // Never scroll an ancestor vertically just to reveal a chosen date, chart or topic.
    if(item.left<bounds.left)rail.scrollLeft+=Math.floor(item.left-bounds.left);
    else if(item.right>bounds.right)rail.scrollLeft+=Math.ceil(item.right-bounds.right);
  }
  function restoreScroll() {
    view.scrollTop=scrollMemory.get(screen)||0;
    for(const rail of view.querySelectorAll('[data-rail]')){
      rail.scrollLeft=railScroll.get(screen+'|'+rail.dataset.rail)||0;
      showChoice(rail);
    }
  }
  function openScreen(id) {
    if (!Object.prototype.hasOwnProperty.call(labels,id)) return false;
    if (id!==screen) {
      rememberScroll();
      if(navButtons.has(id))branchStack.length=0;
      else branchStack.push({from:screen,root:parentTab(),area,navKey,key:document.activeElement.dataset.focusKey});
      screen=id; render(); restoreScroll();
    }
    return enterMain() || navFocus();
  }
  function returnToParent(){
    if(!branchStack.length)return false;
    rememberScroll();
    const parent=branchStack.pop();
    screen=parent.from;
    restoring=parent.key||'';
    render();restoreScroll();restoring='';
    if(parent.area==='nav')return putFocus(navButtons.get(parent.navKey),false)||navFocus();
    return putFocus(findCard(parent.key))||enterMain()||navFocus();
  }
  function beginSearch(target){
    if(typing||modal)return true;
    if(scope!==target) {
      searchHistory.set(scope,query);scope=target;query=searchHistory.get(scope)||'';
      pager.set('results',0);memory.delete('search');scrollMemory.delete('search');
      if(screen==='search'){render();view.scrollTop=0;}
    }
    if(screen!=='search')openScreen('search');
    return putFocus(findCard('query|keyboard'))||enterMain();
  }
  function globalSearch(){return beginSearch('');}
  // Local vector poster system. No remote image URL, borrowed cover or blurry upscaled art.
  function abstractPoster(item) {
    const svgNS='http://www.w3.org/2000/svg';
    const node=(type,attrs,parent)=>{
      const n=document.createElementNS(svgNS,type);
      for(const k of Object.keys(attrs))n.setAttribute(k,String(attrs[k]));
      if(parent)parent.appendChild(n);
      return n;
    };
    const svg=node('svg',{viewBox:'0 0 200 300',class:'cover-ink','aria-hidden':'true',preserveAspectRatio:'xMidYMid slice'});
    let seed=Array.from(item.id+item.title).reduce((h,c)=>(Math.imul(31,h)+c.charCodeAt(0))>>>0,437);
    const rand=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296;};
    const palette=['#a7e8e2','#f9cb9d','#d1c2fa','#ffadac','#b6d0ff','#cae0a5'];
    const shine=palette[Math.floor(rand()*palette.length)];
    const shadow='#081323';
    const style=Math.floor(rand()*6), x=36+Math.round(rand()*117), y=62+Math.round(rand()*43);
    if(style===0 || style===1) {
      node('circle',{cx:x,cy:y,r:26+Math.round(rand()*13),fill:shine,opacity:'.83'},svg);
      for(let j=0;j<5;j++) {
        let d='M-10 '+(104+j*27);
        for(let k=0;k<7;k++)d+=' L'+(k*36)+' '+Math.round(111+j*26-rand()*(style?57:21));
        d+=' V310 H-10 Z';
        node('path',{d,fill:j%2?shine:shadow,opacity:j%2?'.16':String(.28+j*.105)},svg);
      }
    }else if(style===2) {
      for(let i=0;i<6;i++)node('path',{d:'M'+(i*15-20)+' 320 V140 Q'+(i*15-20)+' '+(62+i*9)+' 100 '+(62+i*9)+' T'+(220-i*15)+' 140 V320',
        fill:'none',stroke:shine,'stroke-width':5,opacity:.2+i*.07},svg);
      node('circle',{cx:100,cy:120,r:15,fill:shine},svg);
    }else if(style===3){
      node('circle',{cx:x,cy:y,r:40,fill:shine,opacity:'.55'},svg);
      for(let i=0;i<13;i++){
        const h=Math.floor(58+rand()*140), xx=i*18-7;
        node('rect',{x:xx,y:300-h,width:19,height:h,fill:shadow,opacity:.26+rand()*.6},svg);
        for(let j=0;j<3;j++)node('rect',{x:xx+5,y:310-h+j*9,width:3,height:4,fill:shine,opacity:rand()},svg);
      }
    }else if(style===4){
      const g=node('g',{transform:'rotate(-25 100 140)'},svg);
      for(let j=0;j<6;j++)node('ellipse',{cx:100,cy:135,rx:38+j*15,ry:17+j*9,
        fill:'none',stroke:shine,'stroke-width':1.5,opacity:.25+j*.07},g);
      node('circle',{cx:63,cy:78,r:13,fill:shine},g);
      node('circle',{cx:100,cy:135,r:27,fill:shadow,opacity:'.62'},g);
    }else{
      for(let i=0;i<13;i++)node('path',{d:'M-20 '+(85+i*10)+' Q50 '+(10+i*13)+' 98 '+(102+i*10)+' T225 '+(122+i*7),
        fill:'none',stroke:shine,'stroke-width':2.2,opacity:.21+i*.042},svg);
      node('circle',{cx:x,cy:y-12,r:11,fill:shine},svg);
    }
    return svg;
  }
  function smallCard(item,group) {
    const d=item.media||item;
    const progress=item.entry||null;
    const series=item.nextEpisode?'下一集 · '+epTitle(item.nextEpisode):progress&&progress.episodeId ? epTitle(progress.episodeId) : '';
    const watched=progress ? (progress.completed?'已看完':'已看 '+fmt(progress.positionSeconds)+' / '+fmt(progress.durationSeconds)) : '';
    const b=el('button','card');
    b.type='button';
    b.setAttribute('aria-label',[d.title,badgeType(d),series,watched].filter(Boolean).join('，'));
    const a=el('div','card-image');
    const [c1,c2]=styles[d.tone];
    a.style.setProperty('--c1',c1);a.style.setProperty('--c2',c2);
    const status=routes.describe(d);
    append(a,abstractPoster(d),el('small',null,badgeType(d)+' / '+(d.year||'TV')),el('span','cover-title',Array.from(d.title).slice(0,13).join('')));
    attachArt(a,d.artwork);
    const chip=el('span','route-chip',status.label);
    chip.dataset.route=status.kind;
    a.appendChild(chip);
    if(progress && !progress.completed){
      const bar=el('span','progress'),level=el('i');
      level.style.width=Math.round(100*progress.positionSeconds/progress.durationSeconds)+'%';
      append(a,append(bar,level));
    }
    append(b,a,append(el('span','card-info'),el('b',null,d.title),
      el('small',null,M.unique([badgeType(d),series,watched || (d.rating?d.rating+' 分':d.country||d.genre)].filter(Boolean)).join(' · '))));
    markFocusable(b,group,progress ? progress.focusKey : group+'|'+d.id);
    b.addEventListener('click',()=>openDetail(d,progress,group==='history',item.nextEpisode));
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
      naturalW/naturalH>=1.6 && naturalW/naturalH<=2 && naturalW>=1280 && naturalW>=Math.ceil(cssW*dpr) && naturalH>=Math.ceil(cssH*dpr));
  }
  const artwork = new Map();
  const observer = window.ResizeObserver ? new ResizeObserver(entries=>{
    for(const entry of entries)verifyArtwork(entry.target);
  }):null;
  function detachArt(target) {
    const state=artwork.get(target);
    if(!state)return;
    artwork.delete(target);
    if(observer)observer.unobserve(target);
    if(state.img)state.img.remove();
    if(state.poster){
      state.poster.hidden=false;
      requestAnimationFrame(()=>verifyArtwork(state.poster));
      target.dataset.artMode='typographic';
    }
  }
  function verifyArtwork(target) {
    const state=artwork.get(target);
    if(!state)return;
    if(!target.isConnected){detachArt(target);return;}
    const {width,height}=target.getBoundingClientRect();
    if(!width || !height)return; // hidden cover; ResizeObserver will revisit
    const dpr=window.devicePixelRatio||1;
    const spec=M.imageSpec(state.stem,state.poster?'hero':'cover',width,height,dpr);
    if(spec && state.src===spec.src)return;
    state.src=spec?spec.src:'';
    if(state.img)state.img.remove();
    state.img=null;
    if(state.poster){
      state.poster.hidden=false;
      requestAnimationFrame(()=>verifyArtwork(state.poster));
      target.dataset.artMode='typographic';
    }
    if(!spec || !localArtwork(spec))return;
    const img=new Image();
    state.img=img;
    img.className=state.poster?'hero-art':'cover-local';
    img.alt='';img.decoding='async';
    // A late decode from an old selection, old layout or stale screen is inert.
    const current=()=>target.isConnected && artwork.get(target)===state && state.img===img;
    img.addEventListener('load',async ()=>{
      if(!current() || typeof img.decode!=='function')return;
      try {await img.decode();}catch(_){return;}
      if(!current() || !img.complete || img.naturalWidth!==spec.width || img.naturalHeight!==spec.height)return;
      if(state.poster && !artworkEligible(spec,img.naturalWidth,img.naturalHeight,width,height,dpr))return;
      // Re-evaluate physical size before presenting even if resize events coalesced.
      const bounds=target.getBoundingClientRect();
      const now=M.imageSpec(state.stem,spec.kind,bounds.width,bounds.height,window.devicePixelRatio||1);
      if(!now || now.src!==spec.src){state.src='';verifyArtwork(target);return;}
      if(state.poster){
        target.prepend(img);
        state.poster.hidden=true;
        target.dataset.artMode='licensed-native-size';
      }else{
        const ink=target.querySelector('.cover-ink');
        if(ink)target.insertBefore(img,ink.nextSibling);
      }
    },{once:true});
    // With no load, on decode failure, or on an undersized file the original
    // text and upright vector cover are already visible. Never show broken art.
    img.src=spec.src;
  }
  function attachArt(target,stem,poster=null) {
    detachArt(target);
    if(!stem)return;
    artwork.set(target,{stem,poster,img:null,src:''});
    if(observer)observer.observe(target);
    requestAnimationFrame(()=>verifyArtwork(target));
  }
  function measureArtwork(){for(const target of artwork.keys())verifyArtwork(target);}
  window.addEventListener('resize',measureArtwork);
  function changeFeatured(delta) {
    const next=M.nextIndex(featuredIndex,delta,featured.length);
    if(next===featuredIndex)return false;
    featuredIndex=next;
    if(paintFeatured)paintFeatured();
    return true;
  }
  function makeHero() {
    const box=el('section','hero');
    box.setAttribute('aria-label','手动浏览精选片目');
    const kicker=el('p','kicker','今日精选');
    const title=el('h1'), meta=el('p','meta'), desc=el('p','desc');
    const start=button('pill primary','影片详情',()=>{
      const d=featured[featuredIndex];
      if(d.publisher && M.routeCount(d,'s1:e1')){
        hint.textContent=bridge.play(d.id,'s1:e1')
          ? '← → 切换精选　·　确定播放' : '暂时不能打开播放器，请重试。';
      }else openDetail(d);
    },'play');
    start.dataset.entry='true';
    markFocusable(start,'hero','hero|play');
    const hint=el('p','hero-gesture-hint','← → 切换精选　·　确定查看详情');
    const copy=append(el('div','hero-copy'),kicker,title,meta,desc,append(el('div','actions'),start),hint);
    const posterTitle=el('b');
    const poster=append(el('div','stage-poster'),el('small',null,'LITEFLIX TV'),posterTitle);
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
      kicker.textContent=d.test?'本地样片':'今日精选';
      title.textContent=d.title;
      meta.textContent=[d.year,d.genre,d.country,d.rating?d.rating+' 分':'',routes.describe(d).label].filter(Boolean).join('　·　');
      desc.textContent=d.description;
      posterTitle.textContent=d.title;
      const previousInk=poster.querySelector('.cover-ink');
      if(previousInk)previousInk.remove();
      poster.insertBefore(abstractPoster(d),poster.firstChild);
      const official=d.publisher && M.routeCount(d,'s1:e1')>0;
      start.querySelector('span').textContent=official?'播放正片':'影片详情';
      hint.textContent=official?'← → 切换精选　·　确定播放':'← → 切换精选　·　确定查看详情';
      counter.textContent=String(featuredIndex+1).padStart(2,'0')+'/'+String(featured.length).padStart(2,'0');
      prev.disabled=next.disabled=featured.length<=1;
      const [c1,c2]=styles[d.tone];
      box.style.setProperty('--stage-glow',c2);
      box.style.setProperty('--stage-mid',c1);
      poster.style.setProperty('--poster-color',c2);
      detachArt(box);
      box.dataset.artMode='typographic';
      poster.hidden=false;
      attachArt(poster,d.artwork);
      attachArt(box,d.artwork,poster);
    };
    paintFeatured();
    let touch=null, ignoreClickBefore=0;
    box.addEventListener('pointerdown',(e)=>{
      if(e.pointerType!=='touch'||!e.isPrimary)return;
      touch={id:e.pointerId,x:e.clientX,y:e.clientY,at:performance.now()};
    });
    box.addEventListener('pointercancel',(e)=>{if(touch&&touch.id===e.pointerId)touch=null;});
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
    if(queued){queued=false;load();}
    if(go) {
      input.value=draft;
      input.dispatchEvent(new Event('input',{bubbles:true}));
      return putFocus(candidates('results-0')[0]||findCard('query|keyboard'),false);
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
    for(const term of M.unique((scope?scopeData():featured).slice(0,6).map(x=>Array.from(x.title).slice(0,3).join('')))) {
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
    keyboardBody.replaceChildren(el('h2',null,scope?scopeLabels[scope]+' · 栏目内搜索':'遥控器搜索'),preview,examples,keys,actions);
    keyboard.hidden=false;shell.inert=true;
    putFocus(examples.firstElementChild||keys.querySelector("button"),false);
  }
  function makeSearch() {
    const form=el('form','query-row');
    const input=el('input');input.id='query';input.type='search';input.placeholder=doc.pinyin?'中文、拼音、首字母或数字':'中文片名、别名或数字';input.value=query;
    input.setAttribute('aria-label','搜索片名或别名');
    markFocusable(input,'query','query|text');
    const open=button('pill primary','屏幕键盘',()=>openKeyboard(input),'search');
    open.dataset.entry='true';markFocusable(open,'query','query|keyboard');
    const bar=append(el('div','query-tools'),open,input);
    const output=el('div');output.id='search-results';
    function results() {
      const items=scopeData();
      const list=query ? library.search(query,items) : items.slice(0,6);
      output.replaceChildren();
      if(list.length)pageRows(output,'results',list,query?'搜索结果':scope?'栏目推荐':'近期推荐');
      else if(!items.length){
        const invalid=scope&&!['all','movies','series'].includes(scope)&&doc.discovery.metadata.state==='invalid';
        const state=invalid?'error':scope&&scope!=='all'?doc.sections[scope].state:doc.defaultState;
        localStatus(state==='ready'?'empty':state,state==='unclassified'?'上游缺少该栏目的分类标签，暂时不能在此栏搜索。':
          '当前筛选下没有片目。',output);
      }else output.appendChild(empty('没有匹配的片名，可以试试更短的关键词。'));
    }
    input.addEventListener('input',()=>{query=input.value.trim();pager.set("results",0);results();});
    form.addEventListener('submit',(e)=>{e.preventDefault();putFocus(candidates('results-0')[0]||input);});
    append(form,bar,output);
    results(); return form;
  }
  function pageRows(host,key,entries,headline,size=24,ranked=false){
    if(restoring.startsWith(key+'|')) {
      const match=entries.findIndex(x=>key+'|'+x.id===restoring);
      if(match>=0)pager.set(key,Math.floor(match/size));
    }
    const page=M.pages(entries,pager.get(key)||0,size);
    if(!entries.length){host.appendChild(empty('当前条件没有匹配结果。'));return;}
    const section=el('section','paged');
    section.appendChild(append(el('header','row-title'),el('h2',null,headline),
      el('span',null,entries.length+' 项   ·   '+(page.index+1)+' / '+page.total)));
    const band=el('div','grid-body');
    for(let start=0;start<page.items.length;start+=6){
      const rail=el('div','grid-row');
      for(const d of page.items.slice(start,start+6)){
        const b=smallCard(d,key+'-'+start);
        b.dataset.focusKey=key+'|'+d.id;
        if(ranked){
          const rank=page.index*size+start+rail.childNodes.length+1;
          b.dataset.rank=String(rank);
          b.setAttribute('aria-label','第 '+rank+' 名，'+b.getAttribute('aria-label'));
          b.querySelector('.card-image').appendChild(el('em','rank-number',String(rank).padStart(2,'0')));
        }
        rail.appendChild(b);
      }
      band.appendChild(rail);
    }
    section.appendChild(band);
    if(page.total>1) {
      const actions=el('div','actions page-actions');
      const go=offset=>{
        pager.set(key,page.index+offset);
        render();
        const first=view.querySelector('.grid-body button');
        view.scrollTop=0;
        putFocus(first);
      };
      if(page.index>0)actions.appendChild(markFocusable(button('pill','上一页',()=>go(-1)),key+'-pages',key+'|prev'));
      if(page.index+1<page.total)actions.appendChild(markFocusable(button('pill','下一页',()=>go(1)),key+'-pages',key+'|next'));
      section.appendChild(actions);
    }
    host.appendChild(section);
  }
  function makeGrid(kind){
    const list=kind==='all'?doc.all:kind==='live'?data.filter(x=>x.type==='live'&&!x.test):doc.sections[kind].entries;
    if(!list.length){
      const status=doc.counts.live||{};
      const state=kind==='live' ? (doc.refreshing?'loading':status.error?'error':status.lastSuccessMs?'empty':'loading'):
        kind==='all'?doc.defaultState:doc.sections[kind].state;
      localStatus(state,kind==='live'?'当前直播清单为空。':'当前目录没有此类片目。');
      if(kind==='movies'||kind==='series'){
        const links=el('div','actions');allEntry(links,'filters');view.appendChild(links);
      }
      return;
    }
    if(kind==='live'){
      const groups=M.unique(list.map(x=>x.genre).filter(Boolean));
      const value=filters.get('live')||'';
      const selected=groups.includes(value)?value:'';
      // Use numeric focus keys. A channel group's label is data, not a navigation identifier.
      const names=['',...groups];
      if(groups.length)chips('channels',names.map((name,i)=>[String(i),name||'全部频道']),
        String(names.indexOf(selected)),key=>{filters.set('live',names[Number(key)]);pager.set('live',0);});
      const matching=selected?list.filter(x=>x.genre===selected):list;
      pageRows(view,'live',matching,selected||'频道清单');
      return;
    }
    const group=el('div','actions filters');
    const fields=[['year','年份'],['country','地区']];
    const values=filters.get(kind)||{};
    for(const [key,label] of fields){
      const choices=M.unique(list.map(x=>x[key]).filter(Boolean)).sort();
      if(key==='year')choices.reverse();
      choices.unshift('');
      if(choices.length<=2)continue;
      if(!choices.includes(values[key]))values[key]='';
      const focusKey='filter|'+key;
      const b=button('pill',label+' · '+(values[key]||'全部'),()=>{
        values[key]=choices[M.nextIndex(choices.indexOf(values[key]),1,choices.length)];
        filters.set(kind,values);pager.set(kind,0);render();putFocus(findCard(focusKey));
      });
      group.appendChild(markFocusable(b,'filters',focusKey));
    }
    if(kind==='movies'||kind==='series')allEntry(group,'filters');
    if(group.childNodes.length) {
      group.appendChild(markFocusable(button('pill','重置',()=>{
        filters.delete(kind);pager.set(kind,0);render();enterMain();
      }),'filters','filter|clear'));
      view.appendChild(group);
    }
    const matches=list.filter(x=>fields.every(([k])=>!values[k]||x[k]===values[k]));
    pageRows(view,kind,matches,kind==='all'?'全部片库':kind==='movies'?'完整电影片库':'完整剧集片库');
  }
  function localStatus(state,text,host=view){
    const message=state==='loading'?'正在同步目录，请稍候…':
      state==='error'?'目录同步失败。可在「我的 › 设置」中重试。':
      state==='unclassified'?text||'上游尚未提供足够的分类信息。':text||'当前条件没有匹配结果。';
    const node=empty(message);node.dataset.listState=state;node.setAttribute('role','status');host.appendChild(node);
    if(state==='error')host.appendChild(markFocusable(button('pill','同步设置',()=>openScreen('settings'),'settings'),
      'retry','retry|settings'));
  }
  function chips(group,rows,chosen,onPick,entry=false){
    if(!rows.length)return;
    const strip=el('div','chip-track');
    strip.dataset.rail=group;strip.setAttribute('role','group');
    for(const [id,name] of rows){
      const key=group+'|'+id;
      const b=button('chip',name,()=>{
        if(id===chosen)return;
        onPick(id);
        render();
        putFocus(findCard(key))||enterMain();
      });
      b.setAttribute('aria-pressed',String(id===chosen));
      if(entry&&id===chosen)b.dataset.entry='true';
      strip.appendChild(markFocusable(b,group,key));
    }
    view.appendChild(strip);
    showChoice(strip);
  }
  function allEntry(parent,group){
    const b=button('pill shelf-link','全部片库  ·  '+doc.all.length,()=>openScreen('all'),'film');
    parent.appendChild(markFocusable(b,group,group+'|all'));
  }
  function makeZones(){
    const names=[['youth','少儿'],['children','儿童'],['animation','动画'],['documentary','纪录片']];
    chips('zones',names,scene.zone,v=>{scene.zone=v;},true);
    let key=scene.zone, title=names.find(x=>x[0]===key)[1];
    if(key==='animation'||key==='documentary'){
      const kind=key,english=kind==='animation'?'英语动画':'英文纪录片';
      chips('language',[['all','全部'+title],['en',english]],scene.language[kind],v=>{scene.language[kind]=v;});
      if(scene.language[kind]==='en'){
        key=kind==='animation'?'englishAnimation':'englishDocumentary';title=english;
      }
    }
    const selected=doc.sections[key];
    const lang=key==='englishAnimation'||key==='englishDocumentary';
    const reason=lang?'题材和原声语言':key==='youth'||key==='children'?'受众年龄分组':'题材';
    if(selected.entries.length) {
      if(selected.knownCount<selected.totalCount)view.appendChild(el('p','quiet-note',
        '只展示已标注'+reason+'的片目，未标注内容不在此列。'));
      pageRows(view,'zones-'+key,selected.entries,title);
    }else if(doc.discovery.metadata.state==='invalid'&&doc.all.length){
      const warning=empty('分类数据版本或格式不符，已拒绝使用。可先浏览全部片库，或到设置刷新。');
      warning.dataset.listState='error';warning.setAttribute('role','status');view.appendChild(warning);
      view.appendChild(markFocusable(button('pill','同步设置',()=>openScreen('settings'),'settings'),
        'retry','retry|settings'));
    }else localStatus(selected.state,selected.state==='unclassified'
      ?'上游未提供可用于「'+title+'」的'+reason+'标签，暂时无法分类。可先浏览全部片库。'
      :'当前目录没有符合「'+title+'」的片目。');
    const go=el('div','actions zone-library');allEntry(go,'zone-library');view.appendChild(go);
  }
  function choose(current,choices){
    return choices.includes(current)?current:choices[0]||'';
  }
  function makeCalendar(d) {
    if(!d.today&&!d.years.length){localStatus(d.state==='ready'?'unclassified':d.state,
      '片库暂未提供有效的上映日期索引。');return;}
    const spec=(d.today?[['soon','即将上映']]:[]).concat(d.years.map(y=>[y,y+' 年']));
    const filter=scene.calendar=choose(scene.calendar,spec.map(x=>x[0]));
    chips('years',spec,filter,v=>{scene.calendar=v;});
    const months=M.timeline(d,filter);
    if(!months.length){localStatus(d.state==='ready'?'empty':d.state,filter==='soon'
        ?'当前没有晚于今天的上映记录。':'该年度暂无上映记录。');return;}
    const visible=filter==='soon'?months:Array.from({length:12},(_,i)=>{
      const key=filter+'-'+String(12-i).padStart(2,'0');
      return months.find(m=>m.key===key)||{key,entries:[],days:[]};
    });
    const last=scene.months.get(filter);
    const period=visible.some(x=>x.key===last)?last:months[0].key;
    scene.months.set(filter,period);
    chips('months',visible.map(m=>[m.key,(filter==='soon'?m.key.slice(0,4)+' · ':'')+
      Number(m.key.slice(5))+' 月  /  '+m.entries.length]),period,v=>scene.months.set(filter,v));
    const month=visible.find(m=>m.key===period);
    if(!month.days.length){localStatus('empty',period+' 暂无上映记录。');return;}
    const id=filter+'|'+period;
    const date=choose(scene.days.get(id),month.days.map(d=>d.key));scene.days.set(id,date);
    chips('days',month.days.map(day=>[day.key,Number(day.key.slice(8))+' 日 · '+day.entries.length]),date,
      v=>scene.days.set(id,v));
    const day=month.days.find(d=>d.key===date);
    pageRows(view,'day-'+date,day.entries,date+' 上映');
  }
  function makeDiscovery(){
    const d=doc.discovery;
    if(d.state==='loading'||d.state==='error'){localStatus(d.state);return;}
    if(scene.aggregate==='calendar'){makeCalendar(d);return;}
    const type=scene.aggregate,groups=d[type];
    if(!groups.length){localStatus(d.state==='ready'?'empty':d.state,
        type==='ranking'?'暂无可用的榜单。':'暂无已编排的专题。');return;}
    const selected=scene[type]=choose(scene[type],groups.map(g=>g.id));
    chips(type,groups.map(g=>[g.id,g.title]),selected,v=>{scene[type]=v;});
    const group=groups.find(g=>g.id===selected);
    pageRows(view,type+'-'+group.id,group.entries,group.title,24,type==='ranking');
  }
  function makeAggregate(){
    chips('aggregate',[['live','直播'],['calendar','上映表'],['ranking','排行榜'],['topics','专题']],
      scene.aggregate,v=>{scene.aggregate=v;},true);
    if(scene.aggregate==='live'){
      view.appendChild(el('p','quiet-note','频道清单与播放授权分开。官网页面不是直连视频。'));
      makeGrid('live');return;
    }
    makeDiscovery();
  }
  function makeMine(){
    const cards=el('div','mine-menu');
    const choices=[
      ['favorites','我的收藏','favorite',lib.favorites.length+' 部'],
      ['history','观看历史','history',lib.history.length+' 条记录'],
      ['settings','设置','settings','目录、播放与版本'],
      ['wishes','想看 / 缺片','favorite',lib.wishes.length+' 部']
    ];
    if(data.some(x=>x.test))choices.push(['samples','本地样片','play','仅供开发验证']);
    for(const [id,title,ico,caption] of choices){
      const b=button('mine-button',title,()=>openScreen(id),ico);
      b.appendChild(el('small',null,caption));
      if(id==='favorites')b.dataset.entry='true';
      cards.appendChild(markFocusable(b,'mine','mine|'+id));
    }
    view.appendChild(cards);
    const recent=withProgress(library.listContinue());
    if(recent.length)view.appendChild(row('mine-recent','继续观看',recent.slice(0,12)));
  }
  function settingsChanged(){
    if(screen!=='settings'||modal||typing)return;
    const selected=document.activeElement.dataset.focusKey;
    const oldTop=view.scrollTop;
    // Do not deserialize the catalogue or reset shelves during an independent settings update.
    const navWasActive=area==='nav';
    const prior=view.querySelector('.sync');
    if(!prior)return;
    prior.remove();makeSettings();
    if(!navWasActive)putFocus(findCard(selected)||view.querySelector('[data-entry]'),false);
    view.scrollTop=oldTop;
  }
  function makeSettings(){
    const panel=el('div','sync');
    const controls=M.parse(bridge.settings())||{};
    const settings=controls.defaults||{};
    const updateInfo=controls.update||{};
    const details=el('div','sync-summary');
    const field=(group,key,label,run,accent)=>{
      const selector=button('pill'+(accent?' primary':''),label,run);
      return markFocusable(selector,group,'settings|'+key);
    };
    for(const [id,name] of [['catalog','点播片库'],['sources','点播站点'],['live','直播频道']]) {
      const x=doc.counts[id]||{};
      const row=el('section','sync-row');
      const total=typeof x.count==='number'?x.count:'–';
      const sync=x.lastSuccessMs?new Date(x.lastSuccessMs).toLocaleString():'还未成功';
      const state=x.error?({'network':'连接失败','invalid':'格式不符','older':'已拒绝旧版本','cache_read':'缓存异常',
        'timeout':'连接超时','empty':'暂无缓存','cache_write':'缓存写入失败','clock':'时间异常'}[x.error]||'同步异常'):
        x.stale?'等待更新':x.lastSuccessMs?'已同步':'暂无缓存';
      const measure=id==='catalog'?'目录资料，不代表可播':'已验证可播 '+(x.verifiedCount||0);
      const origin=x.bundled?'APK 内置目录 · 未同步':'上次成功同步';
      append(row,el('h2',null,name),el('span','sync-badge',doc.refreshing?'同步中…':state),
        el('b','sync-total',String(total)),el('small','sync-helper',measure),
        el('small','sync-whole','上游检查　'+(x.checked||'暂无')),
        el('small','sync-whole','本机成功　'+sync),el('small','sync-whole','数据版本　'+(x.version||'暂无')),el('small','sync-whole',origin));
      details.appendChild(row);
    }
    const b=field('settings','refresh',doc.refreshing?'正在同步…':'刷新清单',()=>{
      if(bridge.refresh()){b.querySelector('span').textContent='正在同步…';}
    },true);
    b.dataset.entry='true';
    let armedAt=0;
    const clear=field('settings','clear','清理片库缓存',()=>{
      if(controls.cache==='busy')return;
      const now=Date.now();
      if(armedAt&&now>=armedAt&&now-armedAt<5500){
        armedAt=0;
        bridge.clearCatalogCache();
        settingsChanged();
      }else{
        armedAt=now;clear.querySelector('span').textContent='再按确定清理';
        setTimeout(()=>{if(armedAt===now){armedAt=0;clear.querySelector('span').textContent='清理片库缓存';}},5500);
      }
    });
    clear.addEventListener('blur',()=>{armedAt=0;clear.querySelector('span').textContent='清理片库缓存';});
    const cacheNote=({ok:'已清理磁盘目录缓存。本次已载入内容与收藏、历史均保留。',busy:'正在清理缓存…',
      error:'部分缓存未清理，请稍后再试。'}[controls.cache]||'仅清理目录文件，不删除收藏、观看记录和偏好。');
    const group=append(el('div','actions'),b,clear);
    append(panel,details,group,el('p','sync-note',cacheNote));
    const evidence=append(el('section','sync-evidence'),el('h2',null,'APK 内置来源证据 · QA 未准入'),
      el('p','sync-note','质量门槛：整片解码、1080p、独立双线、家庭网真机验证分开；不以目录和清单在线代替可播。'));
    const qualityToggle=field('evidence','quality',dualEvidenceOnly?'证据筛选：仅 1080p 双服务':'证据筛选：全部',()=>{
      dualEvidenceOnly=!dualEvidenceOnly;settingsChanged();
    });
    evidence.appendChild(qualityToggle);
    const evidenceGrid=el('div','evidence-grid');
    evidence.appendChild(evidenceGrid);
    for(const x of doc.embeddedEvidence.filter(x=>!dualEvidenceOnly||(x.height>=1080&&x.services>=2))){
      const card=el('article','evidence-card');
      const frame=append(el('div','evidence-image'),el('span','evidence-placeholder','NASA SVS / '+x.title));
      if(x.artwork){
        const img=el('img');img.alt='NASA 官方静态图：'+x.title;
        img.addEventListener('load',()=>{
          // Check decoded dimensions, cap CSS to native pixels at the actual DPR. No blur-by-upscale.
          if(img.naturalWidth!==x.artwork.width||img.naturalHeight!==x.artwork.height){img.remove();return;}
          img.style.maxWidth=Math.floor(img.naturalWidth/(window.devicePixelRatio||1))+'px';
          img.style.maxHeight=Math.floor(img.naturalHeight/(window.devicePixelRatio||1))+'px';
          frame.dataset.artMode='verified-hd';
        });
        img.addEventListener('error',()=>{img.remove();});
        img.src=x.artwork.file;frame.appendChild(img);
      }
      card.appendChild(frame);card.appendChild(el('h3',null,x.title));
      if(x.artwork)card.appendChild(el('small','evidence-credit',x.artwork.credit));
      evidenceGrid.appendChild(card);
      card.appendChild(el('p','sync-note',x.title+'　·　'+x.width+'×'+x.height+
        ' · '+x.services+' 个实测服务 · 无声 · 真机未验'));
      if(doc.version.endsWith('-debug')&&typeof bridge.playEvidenceDebug==='function'&&
          ['nasa-svs-14319-concert','nasa-svs-4893-shadow','nasa-svs-14320-concert'].includes(x.id)){
        card.appendChild(field('evidence','qa-'+x.id,'开发测试 · '+x.title,()=>{
          if(!bridge.playEvidenceDebug(x.id))return;
        }));
      }
    }
    panel.appendChild(evidence);
    let healthRows=[];
    try{
      const rawHealth=typeof bridge.sourceHealth==='function'?JSON.parse(bridge.sourceHealth()||'[]'):[];
      if(Array.isArray(rawHealth)) healthRows=rawHealth.filter(s=>s&&(s.permanent||s.disableCount>0||s.failStreak>0));
    }catch(ignored){healthRows=[];}
    if(healthRows.length){
      const health=append(el('section','sync-health'),el('h2',null,'片源健康'));
      for(const s of healthRows.slice(0,8)){
        const state=s.permanent?'长期停用':(s.disabledUntil>Date.now()?'暂停中':'失败 '+s.failStreak+' 次');
        health.appendChild(el('p','sync-note',(s.siteId||'片源')+'　·　'+state+(s.disableCount?'　·　降级 '+s.disableCount+' 级':'')));
      }
      panel.appendChild(health);
    }
    const meta=doc.discovery.metadata;
    const quality=({available:'已校验',partial:'部分有效',invalid:'已拒绝',missing:'未提供'})[meta.state];
    const agreement=({none:'无补充字段',classification:'分类主表',meta:'兼容表'})[meta.contract];
    const note=append(el('section','classification-note'),
      el('h3',null,'栏目判定 · '+agreement+' · '+quality),
      el('span',null,'片库版本 '+(meta.version||(doc.counts.catalog||{}).version||'暂无')+'　类别标注 '+meta.records+' 条'+
        (meta.invalidCount?'　无效字段或记录 '+meta.invalidCount:'')+(meta.ignoredMeta?'　已忽略并存的兼容表':'')),
      el('p',null,'动画、纪录片按明确题材；英语专区只认原声英语。少儿、儿童按发布方分龄，不从片名、地区或配音推断。'));
    panel.appendChild(note);
    const prefs=el('div','actions default-row');
    for(const [key,label,options] of [
        ['aspect','画面',['原比例','裁边','拉伸']],['speed','倍速',['1.0×','1.25×','1.5×','2.0×','0.75×']],
        ['caption','字幕',['开启','关闭']],['size','字号',['标准','大','小']]]){
      const title=label+' · '+(options[settings[key]]||options[0]);
      const node=field('defaults',key,title,()=>{if(bridge.cycleDefault(key))settingsChanged();});
      prefs.appendChild(node);
    }
    const pending=updateInfo.state==='checking';
    const head=el('div','actions');
    const check=field('version','version',pending?'正在检查…':'检查更新',()=>{
      if(!pending && bridge.checkUpdate())settingsChanged();
    });
    append(head,check,el('span','tv-version','当前版本 '+(doc.version||'未知')));
    const current=({'idle':'手动检查电视版更新，不会自动安装。','checking':'正在读取电视版发布说明…',
      'absent':'暂未找到公开版本清单。','invalid':'发布信息校验失败，未展示下载地址。',
      'network':'无法连接发布库，稍后可再试。','timeout':'检查超时，稍后可再试。',
      'new':'发现新版本','same':'发布版与当前版本号相同','older':'发布版版本号较低，不建议降级'}[updateInfo.state]||'暂未获取发布信息。');
    const packageInfo=['new','older','same'].includes(updateInfo.state)&&updateInfo.version&&Number.isFinite(updateInfo.size);
    const status=el('p','sync-note',current+(packageInfo?'  ·  v'+updateInfo.version+'  ·  '+
      (updateInfo.size/1048576).toFixed(2)+' MiB':''));
    status.setAttribute('role','status');
    const about=append(el('section','sync-about'),head,status);
    if(packageInfo){
      if(updateInfo.notes)about.appendChild(el('p','release-copy',updateInfo.notes));
      if(updateInfo.url)about.appendChild(el('p','release-link',updateInfo.url));
    }
    append(panel,el('h2','sync-title','默认播放偏好'),prefs,
      el('p','sync-note','新开播放器时生效。播放中临时调整，不会覆盖这里的默认值。'),
      el('h2','sync-title','关于 LiteFlix TV'),about);
    view.appendChild(panel);
  }
  function render(){
    for(const target of artwork.keys())detachArt(target);
    paintFeatured=null;
    const label=screen==='search'&&scope?scopeLabels[scope]+' · 栏目内搜索':labels[screen];
    for(const [k,b] of navButtons) k===parentTab() ? b.setAttribute('aria-current','page') : b.removeAttribute('aria-current');
    view.replaceChildren();
    const noCache=!data.some(d=>!d.test);
    const count=data.filter(d=>!d.test&&d.type!=='live').length;
    const live=data.filter(d=>d.type==='live').length;
    const state=doc.refreshing?'正在同步目录':noCache?'尚未同步正式片库':'点播 '+count+' 部　/　直播 '+live+' 台';
    view.dataset.screen=screen;
    const top=append(el('header','topline'),el('strong',null,label));
    if(screen!=='home')top.appendChild(el('span','sync-state',state));
    const scoped=activeScope();
    if(scoped)top.appendChild(markFocusable(button('global-search local-search','搜本栏',
      ()=>beginSearch(scoped),'search'),'toolbar','toolbar|scope'));
    if(screen!=='search'||scope)top.appendChild(markFocusable(button('global-search',
      scoped||screen==='search'?'全局搜索':'搜索',globalSearch,'search'),'toolbar','toolbar|search'));
    view.appendChild(top);
    if(screen==='home'){
      if((doc.counts.catalog||{}).bundled)view.appendChild(el('p','quiet-note','内置目录 · 不依赖 GitHub 首次加载；资料收录不代表可播。'));
      if(featured.length)view.appendChild(makeHero());
      const rows=[];
      const saved=withProgress(library.listContinue());
      if(saved.length)rows.push(['continue','继续观看',saved.slice(0,16)]);
      const next=M.nextUp(lib.history,byKey,id=>M.parse(bridge.episodes(id))||[]);
      if(next.length)rows.push(['next','下一集 · 待查线路',next]);
      for(const rail of doc.rails){
        if(rows.length>=3)break;
        rows.push([rail.id,rail.title,rail.items]);
      }
      if(!rows.length&&data.length)rows.push(['recent','全部条目',data.slice(0,25)]);
      for(const [id,title,items] of rows)if(items.length)view.appendChild(row(id,title,items));
      if(!data.length){
        const title=el('h1',null,doc.refreshing?'正在加载片库':'片库暂未加载');
        const explanation=el('p',null,'可以留在首页重试，不需要离开当前页面。');
        explanation.setAttribute('role','status');
        const b=button('pill primary',doc.refreshing?'正在重试…':'重试加载',()=>{
          if(!bridge.refresh()){explanation.textContent='未能开始刷新，请稍后再试。';return;}
          explanation.textContent='正在加载，请稍等片刻。';
          b.querySelector('span').textContent='正在重试…';
        });
        b.dataset.entry='true';
        view.appendChild(append(el('section','home-empty'),title,explanation,
          markFocusable(b,'empty','empty|retry')));
      }
      return;
    }
    const hints={
      search:doc.pinyin?'支持中文、拼音、首字母、英文与数字。':'支持中文、英文、数字及目录已有别名。',
      live:'直播与点播分开。官网页面不是直连视频，未验证的频道不自动播放。',
      favorites:'收藏保存在这台设备，不会随着观看历史一起删除。',
      history:'按集记录实际播放进度。拖动进度条不会单独生成历史。',
      settings:'只读同步资料，保留上次可用缓存。',
      samples:'仅含随开发版打包的原创测试素材，不计入线上目录。'
    };
    const title=append(el('div','pagehead'),el('h1',null,label));
    const category=screen==='search'?scope:scoped;
    if(category||screen==='aggregate'){
      const live=screen==='aggregate'&&scene.aggregate==='live';
      const meta=doc.discovery.metadata,stat=doc.counts[live?'live':'catalog']||{};
      const version=live?stat.version:meta.version||stat.version;
      const rule=({movies:'片库类型 · 电影',series:'片库类型 · 剧集',all:'电影及剧集，不含直播和本地样片',
        youth:'发布方明确标注 · 少儿',children:'发布方明确标注 · 儿童',
        animation:'明确动画题材',documentary:'明确纪录片题材',
        englishAnimation:'动画 · 原声英语',englishDocumentary:'纪录片 · 原声英语'})[category]||
        ({live:'频道清单',calendar:'按上映日期',ranking:'上游榜位',topics:'上游编排'})[scene.aggregate];
      title.appendChild(el('span','rule-badge',rule+'　·　版本 '+(version||'待同步')));
    }
    if(hints[screen])title.appendChild(el('p',null,hints[screen]));
    if(screen==='search'&&scope){
      const selected=filters.get(scope)||{};
      const note=[scopeLabels[scope],selected.year,selected.country].filter(Boolean).join(' · ');
      title.appendChild(el('p','scope-note','范围：'+note+'　/　'+scopeData().length+' 部'));
    }
    view.appendChild(title);
    const cache=doc.counts[screen==='aggregate'&&scene.aggregate==='live'?'live':'catalog']||{};
    if(cache.lastSuccessMs&&(cache.stale||cache.error)&&!['settings','mine','samples'].includes(screen))
      view.appendChild(el('p','quiet-note','当前显示上次成功同步的目录，最新数据尚未确认。'));
    if(screen==='zones')makeZones();
    else if(screen==='aggregate')makeAggregate();
    else if(screen==='mine')makeMine();
    else if(screen==='search')view.appendChild(makeSearch());
    else if(screen==='settings')makeSettings();
    else if(screen==='samples'){
      view.appendChild(row('debug','本地验证',data.filter(d=>d.test)));
      if(doc.localAction){
        const test=doc.localAction;
        const status=el('span','sync-badge',test.note);
        const lab=button('pill shelf-link',test.label,()=>{
          const ok=bridge.play(test.id,test.episode);
          status.textContent=ok?'已请求本地播放器，不计入观看历史。':'无法启动本地测试。';
        },'play');
        markFocusable(lab,'lab','lab|air');
        append(view,lab,status);
      }
    }
    else if(screen==='favorites'){
      const items=lib.favorites.map(id=>byKey.get(id)).filter(Boolean);
      view.appendChild(items.length?row('favorites','我的收藏',items):empty(
        lib.favorites.length?'收藏已保留，但当前目录没有对应片目。':'在影片详情选择收藏，这里就能找到。'));
    }else if(screen==='wishes'){
      const items=lib.wishes.map(id=>byKey.get(id)).filter(Boolean);
      view.appendChild(el('p','quiet-note','本机想看清单。缺片表示尚未确认可播放线路，不会自动下载。'));
      view.appendChild(items.length?row('wishes','待观看与补充',items):empty('在作品详情选择想看，之后在此查看。'));
      if(lib.wishes.length>items.length)view.appendChild(el('p','quiet-note','有 '+(lib.wishes.length-items.length)+' 项仍保留，但当前目录缺少对应资料。'));
    }else if(screen==='history'){
      const items=withProgress(lib.history);
      view.appendChild(items.length?row('history','观看记录',items):empty('还没有观看记录。'));
    }else makeGrid(screen);
  }
  const genreLabels={
    action:'动作',adventure:'冒险',animation:'动画',comedy:'喜剧',crime:'犯罪',documentary:'纪录片',drama:'剧情',
    family:'家庭',fantasy:'奇幻',history:'历史',horror:'恐怖',music:'音乐',mystery:'悬疑',romance:'爱情',
    'science-fiction':'科幻','tv-movie':'电视电影',thriller:'惊悚',war:'战争',western:'西部',
    'action-adventure':'动作冒险',kids:'儿童题材',news:'新闻',reality:'真人秀','sci-fi-fantasy':'科幻奇幻',
    soap:'肥皂剧',talk:'访谈','war-politics':'战争政治'
  };
  function openDetail(d, progress=null, fromHistory=false,nextEpisode=''){
    rememberScroll();
    const active=document.activeElement, rail=active&&active.closest('[data-rail]');
    savedFocus={key:active&&active.dataset.focusKey,scroll:view.scrollTop,x:rail?rail.scrollLeft:0,rail:rail&&rail.dataset.rail};
    modal=d;detail.hidden=false;shell.inert=true;dialog.replaceChildren();
    const notice=el('p',null,'');notice.setAttribute('role','status');
    const itemId=keyFor(d);
    const realVod=!d.test&&!d.publisher&&d.type!=='live';
    const liveDirect=M.livePlayable(d);
    const episodes=(M.parse(bridge.episodes(itemId))||[]).filter(x=>/^s[1-9]\d*:e[1-9]\d*$/.test(x));
    const previous=progress||lib.history.find(x=>x.itemId===itemId&&!x.completed);
    const preferred=episodes.includes(nextEpisode)?nextEpisode:previous&&episodes.includes(previous.episodeId)?previous.episodeId:episodes[0];
    const routesBox=el('div','actions detail-routes');routesBox.hidden=true;
    const state=routes.describe(d);
    const summary=el('p','route-summary',d.summary||state.note);
    summary.dataset.route=state.kind;
    append(dialog,el('p','kicker','LITEFLIX TV / '+state.label),el('h2',null,d.title),
      el('p','meta',[badgeType(d),d.date,d.country,d.rating?d.rating+' 分':'',d.type==='series'&&episodes.length?episodes.length+' 集':''].filter(Boolean).join(' · ')),summary);
    if(!d.test&&d.type!=='live'){
      const info=d.metadata;
      const genre=info.genres.map(tag=>genreLabels[tag]||tag).slice(0,4).join('、');
      const label=info.originalLanguage==='en'?'英语':info.originalLanguage.toUpperCase();
      const target=({children:'儿童',youth:'少儿',other:'其他'})[info.audience];
      const text=['题材 '+(genre||'待补'),'原声 '+(label||'待补'),'受众 '+(target||'待补')];
      const tags=el('p','detail-facts',text.join('　·　'));
      if(info.langs.length)tags.appendChild(el('small',null,'音轨标注 '+info.langs.slice(0,3).join('、')+'（不判定原声）'));
      dialog.appendChild(tags);
    }
    const collection=el('div','actions detail-actions');
    let play;
    function routeNote(episode){
      const count=M.routeCount(d,episode);
      return count&&d.sample?'本地样片已绑定 '+count+' 路 · 备用 '+(count-1)+' 路。实际起播以播放器为准。':state.note;
    }
    function launch(episode) {
      const eligible=(d.sample||d.publisher)&&M.routeCount(d,episode)>0;
      if(!eligible||!bridge.play(itemId,episode)){
        notice.textContent=eligible?'当前线路暂不可用。':state.note;
        return;
      }
      notice.textContent='已交给原生播放器，画面持续推进后才记录进度。';
    }
    function startResolve(episode){
      // A route token belongs to one resolution, never keep older choices while resolving.
      routesBox.hidden=true;routesBox.replaceChildren();
      const chosen=episode||(d.type==='movies'?'s1:e1':'');
      if(!chosen){notice.textContent='暂无可查找线路的集数。';return;}
      const requestId='pb'+(++playbackSeq);
      if(detailPlayback&&detailPlayback.timer)clearTimeout(detailPlayback.timer);
      detailPlayback={requestId,itemId,episodeId:chosen,notice,routesBox,timer:0};
      detailPlayback.timer=setTimeout(()=>{
        if(detailPlayback&&detailPlayback.requestId===requestId){
          detailPlayback=null;
          if(modal&&notice.isConnected)notice.textContent='查找线路超时，请重试。';
        }
      },15000);
      notice.textContent='正在查找播放线路…';
      if(typeof bridge.resolvePlayback!=='function' || !bridge.resolvePlayback(itemId,chosen,requestId)){
        clearTimeout(detailPlayback.timer);detailPlayback=null;
        notice.textContent='暂时无法查找播放线路，请稍后重试。';
      }
    }
    if (episodes.length&&d.type==='series'){
      const group=el('div','actions detail-episodes');group.setAttribute('aria-label','选择剧集');
      const pageSize=8;
      const pageAt=(index,first)=>{
        const page=M.pages(episodes,index,pageSize);
        group.replaceChildren();play=null;
        if(page.index>0) group.appendChild(button('pill','上一组',()=>pageAt(page.index-1,true)));
        for(const episode of page.items) {
          const prior=lib.history.find(h=>h.itemId===itemId&&h.episodeId===episode);
          const name=epTitle(episode)+(prior?(prior.completed?' · 完':' · '+fmt(prior.positionSeconds)):'');
          const b=button('pill '+(episode===preferred?'primary':''),name,()=>realVod?startResolve(episode):launch(episode),d.sample?'play':null);
          b.dataset.episode=episode;
          if(d.sample)b.addEventListener('focus',()=>{notice.textContent=routeNote(episode);});
          if(episode===preferred){b.id='detail-play';play=b;}
          group.appendChild(b);
        }
        if(page.index+1<page.total) group.appendChild(button('pill','下一组',()=>pageAt(page.index+1,true)));
        if(first)putFocus(group.querySelector('[data-episode]'),false);
      };
      pageAt(Math.floor(episodes.indexOf(preferred)/pageSize),false);
      dialog.appendChild(group);
    }else {
      const website=state.kind==='web' && d.officialPage===true;
      const liveLabel=liveDirect?'播放直播':d.type==='live'?'查看频道状态':'';
      play=button('pill primary',website?'打开官网':d.publisher?'播放正片':d.sample?'播放样片':realVod?'播放正片':liveLabel||'查看线路状态',
        ()=>{
          if(website){
            if(typeof bridge.openOfficialPage==='function' && bridge.openOfficialPage(itemId)){
              closeDetail();
            }else notice.textContent='官网入口已变化或暂不可用。请返回频道列表刷新。';
            return;
          }
          if(liveDirect){
            if(typeof bridge.playLive==='function' && bridge.playLive(itemId))notice.textContent='正在打开直播…';
            else notice.textContent='该频道暂不可播放。';
            return;
          }
          if(realVod){startResolve(preferred);return;}
          launch(preferred);
        },d.sample?'play':null);
      play.id='detail-play';collection.appendChild(play);
    }
    notice.textContent=realVod?'按确定从共享片源查找播放线路；实际起播以播放器为准。':routeNote(preferred);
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
    collection.appendChild(favorite);
    if(!d.test&&d.type!=='live'&&typeof bridge.toggleWish==='function'){
      const wish=button('pill','加入想看',()=>{
        if(!bridge.toggleWish(itemId)){notice.textContent='想看清单未改动。';return}
        lib=M.parseLibrary(bridge.library());paintWish();
        notice.textContent=lib.wishes.includes(itemId)?'已加入想看，不表示已找到播放线路。':'已移除想看。';
      },'favorite');
      const paintWish=()=>{const yes=lib.wishes.includes(itemId);wish.querySelector('span').textContent=yes?'移除想看':'加入想看';wish.setAttribute('aria-pressed',String(yes));};
      paintWish();wish.id='detail-wish';collection.appendChild(wish);
    }
    if(fromHistory&&progress){
      const remove=button('pill','移除这条历史',()=>{
        library.removeHistory(itemId,progress.episodeId);
        closeDetail();
      },'history');
      remove.id='detail-remove-history';collection.appendChild(remove);
    }
    const back=button('pill','返回栏目',closeDetail,'back');back.id='detail-back';collection.appendChild(back);
    append(dialog,collection,routesBox,notice);
    putFocus(play||favorite||back,false);
  }
  function onPlayback(raw){
    let data;
    try{data=typeof raw==='string'?JSON.parse(raw):raw;}catch(ignored){return;}
    if(!data||!detailPlayback||data.requestId!==detailPlayback.requestId)return;
    if(data.itemId!==detailPlayback.itemId||data.episodeId!==detailPlayback.episodeId)return;
    const current=detailPlayback;
    detailPlayback=null;
    if(current.timer)clearTimeout(current.timer);
    if(data.state==='ready'&&data.token&&Array.isArray(data.routes)&&data.routes.length){
      const rows=data.routes.slice(0,8);
      current.routesBox.replaceChildren();
      rows.forEach((r,i)=>{
        const index=Number.isInteger(r.index)?r.index:i;
        const label=[r.siteName||'线路',r.line||'',r.label||''].filter(Boolean).join(' · ');
        const b=button('pill'+(i===0?' primary':''),label,()=>{
          if(typeof bridge.playRoute==='function'&&bridge.playRoute(data.token,index))current.notice.textContent='正在打开播放器…';
          else current.notice.textContent='无法打开所选线路，请重试。';
        });
        b.classList.add('detail-route');
        b.dataset.routeIndex=String(index);
        current.routesBox.appendChild(b);
      });
      current.routesBox.hidden=false;
      const first=rows[0];
      const firstIndex=Number.isInteger(first.index)?first.index:0;
      if(typeof bridge.playRoute==='function'&&bridge.playRoute(data.token,firstIndex)){
        current.notice.textContent='已找到 '+rows.length+' 条线路，正在打开播放器…';
      }else{
        current.notice.textContent='找到 '+rows.length+' 条线路，按确定播放。';
      }
    }else if(data.state==='empty'){
      current.notice.textContent='暂未找到可用线路，可稍后重试。';
    }else if(data.state==='cancelled'){
      current.notice.textContent='已取消查找线路。';
    }else{
      current.notice.textContent='查找线路失败，请稍后重试。';
    }
  }
  function closeDetail(){
    if(detailPlayback&&detailPlayback.timer)clearTimeout(detailPlayback.timer);
    detailPlayback=null;
    if(!modal)return false;
    modal=null;detail.hidden=true;shell.inert=false;dialog.replaceChildren();
    const saved=savedFocus;
    if(queued){queued=false;restoring=saved&&saved.key||'';load();render();restoring='';}else if(['home','favorites','history','wishes'].includes(screen))render();
    if(saved)scrollMemory.set(screen,saved.scroll||0);
    restoreScroll();
    if(saved&&saved.rail){
      const rail=[...view.querySelectorAll('[data-rail]')].find(x=>x.dataset.rail===saved.rail);
      if(rail)rail.scrollLeft=saved.x;
    }
    if(!putFocus(findCard(saved&&saved.key),true))enterMain()||navFocus();
    savedFocus=null;return true;
  }
  function arrow(direction) {
    if (modal||typing) {
      const from=document.activeElement;
      const buttons=[...(typing?keyboardBody:dialog).querySelectorAll('button')];
      const dst=window.LiteFlixTVNav.findNext(from.getBoundingClientRect(),
        buttons.filter(x=>x!==from).map(el=>({el,rect:el.getBoundingClientRect()})),direction);
      if(dst){putFocus(dst.el,false);dst.el.scrollIntoView({block:'nearest',inline:'nearest'});}
      else if(direction==='up'||direction==='down')scrollByStep(typing?keyboard:dialog,direction);
      return true;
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
      const destination=candidates(next);
      if(!destination.length)return true;
      const column=Math.max(0,candidates(group).indexOf(active));
      const remembered=findCard(rowMemory.get(screen+'|'+next));
      const selected=destination.find(b=>b.getAttribute('aria-pressed')==='true');
      if(selected){putFocus(selected);return true;}
      const originalColumn=destination[Math.min(column,destination.length-1)];
      const fallback=(group==='query'||group==='toolbar')?destination[0]:originalColumn;
      putFocus(remembered&&destination.includes(remembered)?remembered:fallback);
    } else if(direction==='up'||direction==='down') scrollByStep(view,direction);
    return true;
  }
  function key(action) {
    if (['left','right','up','down'].includes(action)) return arrow(action);
    if(action==='search')return globalSearch();
    if (action==='back') {
      if(typing)return closeKeyboard(false);
      if (modal) return closeDetail();
      if (branchStack.length) return returnToParent();
      if (area==='main') return navFocus();
      if (screen!=='home') { rememberScroll(); branchStack.length=0;screen='home'; render(); restoreScroll(); return navFocus(); }
      return false; // let the host handle Back at the root.
    }
    if(action==='activate'&&document.activeElement.id==='query'){openKeyboard(document.activeElement);return true;}
    if(action==='activate' && document.activeElement.tagName==='BUTTON') {
      document.activeElement.click();return true;
    }
    return false;
  }
  const keys={ArrowLeft:'left',ArrowRight:'right',ArrowUp:'up',ArrowDown:'down',Enter:'activate',Escape:'back',BrowserBack:'back',MediaPlayPause:'media',BrowserSearch:'search',Search:'search'};
  document.addEventListener('keydown',(event)=>{
    const action=keys[event.key]; if(!action)return;
    if (event.repeat && (action==='activate'||action==='media'||action==='search')) {event.preventDefault();return;}
    if (event.target.id==='query' && ['left','right','activate'].includes(action))return;
    if (key(action))event.preventDefault();
  });
  function update(){
    if(modal||typing){queued=true;return;}
    queued=false;
    const where=document.activeElement, prior=where&&where.dataset.focusKey;
    const oldArea=area, oldNav=navKey;
    rememberScroll();
    restoring=prior||'';load();render();restoreScroll();restoring='';
    if(oldArea==='nav'){putFocus(navButtons.get(oldNav)||navButtons.get(parentTab())||navButtons.get('home'),false);return;}
    if(!putFocus(findCard(prior),true))enterMain()||navFocus();
  }
  function returned(){
    lib=M.parseLibrary(bridge.library());
    if(modal) {
      const current=lib.history.find(x=>x.itemId===modal.id);
      const label=dialog.querySelector('[role=status]');
      if(current&&label)label.textContent=epTitle(current.episodeId)+(current.completed?' · 已看完':' · 已看 '+fmt(current.positionSeconds));
      for(const b of dialog.querySelectorAll('[data-episode]')){
        const ep=b.dataset.episode;
        const saved=lib.history.find(x=>x.itemId===modal.id&&x.episodeId===ep);
        b.querySelector('span').textContent=epTitle(ep)+(saved?(saved.completed?' · 完':' · '+fmt(saved.positionSeconds)):'');
      }
      queued=true;
    }else update();
  }
  load();
  render();enterMain()||navFocus();
  window.LiteFlixTVHome={key,changed:update,returned,settingsChanged,artworkEligible,onPlayback,
    diagnostics:()=>({screen,area,root:parentTab(),zone:scene.zone,scope:screen==='search'?scope:'',aggregate:scene.aggregate,opened:modal&&modal.id,group:document.activeElement.dataset.focusGroup||null,
      active:document.activeElement.dataset.focusKey||document.activeElement.id,featuredIndex,
      featureId:featured[featuredIndex]&&featured[featuredIndex].id,query,revision:doc.revision,
      count:data.length,scroll:view.scrollTop,library:{favorites:lib.favorites.length,history:lib.history.length}})};
})();
