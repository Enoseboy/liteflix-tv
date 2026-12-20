'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const root=path.resolve(__dirname,'..');
const assets=path.join(root,'app/src/main/assets');
const M=require(path.join(assets,'tv-model.js'));
const N=require(path.join(assets,'tv-nav.js'));
const build=(n=31)=>({schema:1,items:Array.from({length:n},(_,i)=>({
  id:'movie:'+i,title:'海风 '+i,type:'movies',date:'2026-12-01',country:'CN',
  genre:'电影',keywords:'haifeng hf sea breeze '+i
})),featured:['movie:1','movie:30'],rails:[{id:'summer',title:'夏日',ids:['movie:0','movie:1']}]});
test('does not import executable or malformed values as IDs',()=>{
  const d=build(1);
  d.items.push(d.items[0],{...d.items[0],id:'a/b'},{...d.items[0],id:'https://bad.invalid'},
    {id:'movie:2',title:'bad',type:'other'},null);
  assert.deepEqual(M.parseData(JSON.stringify(d)).data.map(v=>v.id),['movie:0']);
});
test('malformed snapshots produce a stable empty view',()=>{
  for(const raw of [undefined,'bad',null,'"{bad}"',{schema:99,items:[{}]}])
    assert.equal(M.parseData(raw).data.length,0);
});
test('only explicit debug IDs can show sample labels',()=>{
  const d=build(1);d.items[0].sample=true;
  assert.equal(M.describe(M.parseData(d).data[0]).kind,'catalog');
  d.debugIds=['movie:0'];
  assert.equal(M.describe(M.parseData(d).data[0]).kind,'sample');
});
test('web links, live inventory and restricted routes are not native playback claims',()=>{
  assert.equal(M.describe({type:'live',routeKind:'PAGE'}).kind,'web');
  assert.equal(M.describe({type:'live',routeKind:'DIRECT'}).kind,'live');
  assert.equal(M.describe({type:'live',restricted:true}).kind,'rights');
  assert.equal(M.livePlayable({type:'live',routeKind:'DIRECT',restricted:false}),true);
  assert.equal(M.livePlayable({type:'live',routeKind:'DIRECT',restricted:true}),false);
  assert.equal(M.livePlayable({type:'live',routeKind:'DIRECT',restricted:true,runtimePlayable:true}),true);
  assert.equal(M.describe({type:'live',routeKind:'DIRECT',restricted:true,runtimePlayable:true}).kind,'live');
  assert.equal(M.livePlayable({type:'live',routeKind:'PAGE',restricted:false}),false);
  assert.equal(M.livePlayable({type:'movies',routeKind:'DIRECT'}),false);
});
test('hero wraps one title at a time without auto-selecting a live item',()=>{
  const d=build(21);d.items.push({id:'live:1',title:'A',type:'live'});
  d.featured.unshift('live:1');
  const view=M.parseData(d);
  assert.equal(view.featured.length,12);
  assert.ok(view.featured.every(v=>v.type!=='live'));
  assert.equal(M.nextIndex(0,-1,12),11);assert.equal(M.nextIndex(11,1,12),0);
  assert.equal(M.nextIndex(0,-1,0),0);
});
test('no untrusted hero art or arbitrary fields reach poster rendering',()=>{
  const d=build(1);Object.assign(d.items[0],{hero:{src:'https://bad.invalid'},url:'https://bad.invalid',extra:'123'});
  const v=M.parseData(d).data[0];
  assert.equal(v.hero,undefined);assert.equal(v.url,undefined);assert.equal(v.extra,undefined);
});
test('search handles Chinese, case, aliases, punctuation, digits and full-width digits',()=>{
  const rows=M.parseData(build()).data;
  for(const word of ['海 风１２','HAI-FENG','hf','SEA BREEZE','2026'])
    assert.ok(M.search(rows,word).some(x=>x.id==='movie:12'),word);
  assert.equal(M.search(rows,'海风12')[0].id,'movie:12');
  assert.deepEqual(M.search(rows,'xx_q_z'),[]);
});
test('grid pagination cannot duplicate or skip rows',()=>{
  const list=M.parseData(build(1195)).data;
  const ids=[];
  for(let i=0;i<50;i++) ids.push(...M.pages(list,i,24).items.map(x=>x.id));
  assert.deepEqual(ids,list.map(x=>x.id));
  assert.equal(M.pages(list,999,24).index,49);
  assert.equal(M.pages([],999,24).index,0);
});
test('stable library projection preserves same-title different episodes and deduplicates',()=>{
  const h={itemId:'tv:1',episodeId:'s1:e1',positionMs:3300,durationMs:25000};
  const r=M.parseLibrary({favorites:['movie:3','movie:3','tv:1'],history:[h,h,{...h,episodeId:'s1:e2'},
    {...h,itemId:'tv:3',positionMs:0},{...h,itemId:'tv:2',positionMs:30000}]});
  assert.equal(r.favorites.length,2);assert.equal(r.history.length,2);
  assert.equal(r.history[0].positionSeconds,3.3);
  assert.notEqual(r.history[0].focusKey,r.history[1].focusKey);
});
test('horizontal d-pad never jumps diagonally to an action in the following row',()=>{
  const active={left:20,right:310,top:30,bottom:95};
  const right={left:348,right:640,top:30,bottom:95};
  const down={left:205,right:330,top:108,bottom:180};
  assert.equal(N.findNext(active,[{rect:right,id:'same'},{rect:down,id:'below'}],'right').id,'same');
  assert.equal(N.findNext(active,[{rect:down,id:'below'}],'right'),null);
  assert.equal(N.findNext(active,[{rect:down,id:'below'}],'down').id,'below');
});
test('UI assets do not embed proxy, remote player or unsafe HTML assignment',()=>{
  const index=fs.readFileSync(path.join(assets,'index.html'),'utf8');
  const page=fs.readFileSync(path.join(assets,'tv-home.js'),'utf8');
  assert.match(index,/connect-src 'none'/);assert.match(index,/frame-src 'none'/);
  assert.doesNotMatch(index,/<iframe|<video|https?:|qa-catalog/i);
  assert.doesNotMatch(page,/\.innerHTML\s*=|\.outerHTML\s*=|eval\(|\bfetch\(|new XMLHttpRequest|location\.href/);
  assert.ok(!fs.existsSync(path.join(assets,'qa-catalog.js')));
});
test('only debug variant contains sample media; release variant has no binding',()=>{
  const release=fs.readFileSync(path.join(root,'app/src/release/java/app/liteflix/tv/BundledSamples.java'),'utf8');
  assert.match(release,/return new LocalRoute\[0\]/);
  assert.ok(!fs.readdirSync(assets).some(x=>/\.(mp4|m3u8|ts|vtt)$/i.test(x)));
  const playlist=fs.readFileSync(path.join(root,'app/src/debug/assets/signal/main.m3u8'),'utf8');
  assert.match(playlist,/#EXT-X-ENDLIST/);assert.doesNotMatch(playlist,/https?:|\/|\.\./);
});

const listed=(id,title,type='movies',date='2026-03-02')=>({id,title,type,date,country:'US'});
const catalog=()=>({schema:1,items:[
  listed('m:a','英文纪录片 动画 少儿 儿童'),listed('m:b','乙','series','2026-03-03'),
  listed('m:c','丙','movies','2026-03-03'),listed('m:d','丁','series','2026-01-05'),
  listed('m:sample','样片'),listed('live:z','频道','live')],
  debugIds:['m:sample'],calendar:['m:b','m:a','m:c','m:d','live:z','m:sample'],
  rankings:[{id:'abc',title:'榜',ids:['m:c','m:a','m:b','m:d']}],
  discovery:{state:'ready',today:'2026-03-02',yearChoices:['2027','2026','2025'],topics:[
    {id:'week-anime',title:'本周漫剧',ids:['m:d','m:a']}]}
});
test('the full library excludes the development sample and live channels, independent of rails',()=>{
  const d=M.parseData(catalog());
  assert.deepEqual(d.all.map(v=>v.id),['m:a','m:b','m:c','m:d']);
  assert.deepEqual(d.sections.movies.entries.map(v=>v.id),['m:a','m:c']);
  assert.deepEqual(d.sections.series.entries.map(v=>v.id),['m:b','m:d']);
});
test('audience, genre and original language are never inferred from titles, country, or curated topics',()=>{
  const d=M.parseData(catalog());
  for(const id of ['youth','children','animation','englishAnimation','documentary','englishDocumentary']){
    assert.equal(d.sections[id].state,'unclassified');
    assert.equal(d.sections[id].entries.length,0);
  }
  assert.equal(d.discovery.topics[0].entries.length,2);
});
test('only explicit section IDs populate the filters; do not duplicate or promote live or samples',()=>{
  const doc=catalog();
  doc.sections={animation:{state:'ready',ids:['m:b','m:b','live:z','m:sample','missing']},
    englishAnimation:{state:'empty',ids:[]},youth:{state:'ready',ids:['m:d']},
    children:{state:'ready',ids:['m:a']}};
  const d=M.parseData(doc);
  assert.deepEqual(d.sections.animation.entries.map(x=>x.id),['m:b']);
  assert.equal(d.sections.englishAnimation.state,'empty');
  assert.equal(d.sections.children.entries[0].id,'m:a');
  assert.equal(d.sections.youth.entries[0].id,'m:d');
});
test('catalog status distinguishes cold loading, refresh error, empty results and stale data',()=>{
  const err={error:'timeout',stale:true};
  const input={schema:1,items:[],catalogStatus:{catalog:err},refreshing:true};
  assert.equal(M.parseData(input).sections.movies.state,'loading');
  input.refreshing=false;assert.equal(M.parseData(input).sections.movies.state,'error');
  input.catalogStatus.catalog={lastSuccessMs:4400};assert.equal(M.parseData(input).sections.movies.state,'empty');
  assert.equal(M.parseData({...catalog(),catalogStatus:{catalog:err}}).sections.movies.state,'ready');
});
test('calendar excludes invalid dates and today from upcoming, preserving source ties and order',()=>{
  const m=M.parseData(catalog()).discovery;
  assert.deepEqual(M.timeline(m,'soon').flatMap(month=>month.entries.map(x=>x.id)),['m:b','m:c']);
  assert.deepEqual(M.timeline(m,'2026').map(month=>month.days.map(d=>d.key)),[['2026-03-03','2026-03-02'],['2026-01-05']]);
  assert.deepEqual(M.timeline(m,'2026')[0].days[0].entries.map(x=>x.id),['m:b','m:c']);
  assert.deepEqual(M.timeline(m,'2025'),[]);
  assert.equal(M.calendarDate('2024-02-29'),true);
  for(const s of ['2026-02-29','2026-2-28','0000','2026-11-31','2026','12'])assert.equal(M.calendarDate(s),false);
});
test('rankings preserve upstream order and topics stay complete beyond the home rail cutoff',()=>{
  const d=catalog();d.items=Array.from({length:70},(_,i)=>listed('movie:'+i,'电影'+i));
  const ids=d.items.map(x=>x.id).reverse();
  d.rankings=[{id:'rank',title:'榜单',ids:ids.slice(0,20)}];
  d.rails=[{id:'new',title:'新片',ids}];d.discovery.topics=d.rails;
  const m=M.parseData(d);
  assert.deepEqual(m.discovery.ranking[0].entries.map(x=>x.id),ids.slice(0,20));
  assert.equal(m.discovery.topics[0].entries.length,70);
  assert.equal(m.rails[0].items.length,35);
});

test('official action requires explicit PAGE capability and never carries an address in the DTO',()=>{
  const base={id:'live:abc',title:'测试',type:'live',routeKind:'PAGE',restricted:false,
    url:'https://bad.invalid/',page:'https://bad.invalid/',officialPage:true};
  for(const [override,opens] of [[{},true],[{restricted:true},false],[{officialPage:'true'},false],
      [{routeKind:'DIRECT'},false],[{officialPage:1},false],[{type:'movies'},false]]){
    const item=M.parseData({schema:1,items:[{...base,...override}]}).data[0];
    assert.equal(item.officialPage,opens);
    assert.equal(item.url,undefined);assert.equal(item.page,undefined);assert.equal(item.address,undefined);
    if(opens)assert.equal(M.describe(item).kind,'web');
    if(override.restricted)assert.equal(M.describe(item).kind,'rights');
  }
});
test('official viewer is unexported, isolated and cannot execute scripts or break out',()=>{
  const java=path.join(root,'app/src/main/java/app/liteflix/tv');
  const read=name=>fs.readFileSync(path.join(java,name+'.java'),'utf8');
  const viewer=read('OfficialPageActivity');
  assert.doesNotMatch(viewer,/addJavascriptInterface|evaluateJavascript|setJavaScriptEnabled\(true\)|ACTION_VIEW|ACTION_SEND|Uri\.parse|loadData|\.proceed\(\)|setWebContentsDebuggingEnabled\(true\)/);
  for(const option of ['JavaScriptEnabled','AllowFileAccess','AllowContentAccess','AllowFileAccessFromFileURLs',
      'AllowUniversalAccessFromFileURLs','JavaScriptCanOpenWindowsAutomatically','DomStorageEnabled'])
    assert.ok(viewer.includes('.set'+option+'(false)'));
  assert.ok(viewer.includes('MIXED_CONTENT_NEVER_ALLOW'));
  assert.ok(viewer.includes('setAcceptThirdPartyCookies(w,false)'));
  assert.ok(viewer.includes('h.cancel()'));
  assert.equal([...viewer.matchAll(/\.loadUrl\(/g)].length,1);
  assert.ok(viewer.includes('w.loadUrl(page.address())'));
  assert.ok(viewer.includes('!outstanding.compareAndSet(grant,null)'));
  assert.ok(viewer.includes('selected.source.officialPage(selected.id)'));
  const manifest=fs.readFileSync(path.join(root,'app/src/main/AndroidManifest.xml'),'utf8');
  assert.match(manifest,/android:name="\.OfficialPageActivity"[^>]+android:exported="false"/);
  const main=read('MainActivity');
  assert.match(main,/@JavascriptInterface public boolean openOfficialPage\(String id\)/);
  assert.doesNotMatch(main,/openOfficialPage\(String (url|uri|host|address)/);
  assert.match(main,/directory\.officialPage\(id\)==null/);
});

test('within-section search is an allow-list, respects active filters, and never widens an empty scope',()=>{
  const d=catalog();
  d.sections={englishAnimation:{ids:['m:a','live:z','m:sample','m:c','m:c'],state:'ready'}};
  const t=M.parseData(d);
  assert.deepEqual(M.scopeItems(t,'englishAnimation').map(x=>x.id),['m:a','m:c']);
  assert.deepEqual(M.search(M.scopeItems(t,'englishAnimation'),'动画').map(x=>x.id),['m:a']);
  assert.deepEqual(M.scopeItems(t,'series',{year:'2026',country:'US'}).map(x=>x.id),['m:b','m:d']);
  assert.deepEqual(M.scopeItems(t,'movies',{country:'CN'}),[]);
  assert.deepEqual(M.scopeItems(t,'children'),[]);
  assert.deepEqual(M.scopeItems(t,'__proto__'),[]);
  assert.equal(M.scopeItems(t,'all').length,4);
  assert.equal(M.scopeItems(t,'').length,6);
});
test('detail metadata exposes only the narrow display contract, audio labels never set original language',()=>{
  const d=catalog();
  d.items[0].metadata={genres:['animation','动画',3],sourceTypes:['欧美动漫','HTTPS://bad.example'],
    langs:['英语','英语','<b>'],audience:'家庭',raw:'do not display'};
  d.items[1].metadata={originalLanguage:'en',audience:'youth'};
  d.items[5].metadata={originalLanguage:'en',audience:'children'};
  d.discovery.metadata={contract:'classification',version:'2026.12.16.1200',state:'partial',
    ignoredMeta:true,records:2,invalidCount:1,source:'private'};
  const model=M.parseData(d);
  assert.deepEqual(model.data[0].metadata,{genres:['animation'],sourceTypes:['欧美动漫'],langs:['英语'],
    originalLanguage:'',audience:''});
  assert.equal(model.data[1].metadata.originalLanguage,'en');
  assert.equal(model.data[1].metadata.audience,'youth');
  assert.equal(model.data[5].metadata.originalLanguage,'');
  assert.deepEqual(model.discovery.metadata,{contract:'classification',version:'2026.12.16.1200',
    state:'partial',ignoredMeta:true,records:2,invalidCount:1});
  assert.equal(model.sections.animation.state,'unclassified');
});
test('invalid metadata cannot masquerade as accepted, and global detail ids remain stable',()=>{
  const d=catalog();
  d.items[0].metadata={originalLanguage:['en'],langs:'英语',genres:false,audience:['children']};
  d.discovery.metadata={contract:'other',version:'https://invalid.example',state:'success',records:'7'};
  const t=M.parseData(d);
  assert.equal(t.discovery.metadata.version,'');assert.equal(t.discovery.metadata.state,'missing');
  assert.equal(t.discovery.metadata.contract,'none');assert.equal(t.discovery.metadata.records,0);
  assert.equal(t.data[0].metadata.originalLanguage,'');assert.deepEqual(t.data[0].metadata.langs,[]);
  assert.equal(t.data[0].metadata.audience,'');assert.equal(t.data[0].id,'m:a');
});

test('only a native debug binding can report an episode-specific local backup, not CMS counts or page rows',()=>{
  const d=catalog();
  for(const item of d.items){item.sample=true;item.boundRoutes={'s1:e1':2,'s1:e2':'8','s1:e3':-1};}
  const t=M.parseData(d);
  assert.equal(M.routeCount(t.map.get('m:sample'),'s1:e1'),2);
  assert.equal(M.routeCount(t.map.get('m:sample'),'s1:e2'),0);
  assert.equal(M.routeCount(t.map.get('m:sample'),'s1:e3'),0);
  assert.equal(M.routeCount(t.map.get('m:a'),'s1:e1'),0);
  assert.equal(M.routeCount(t.map.get('live:z'),'s1:e1'),0);
  assert.equal(M.routeCount(t.map.get('m:sample'),'constructor'),0);
});
