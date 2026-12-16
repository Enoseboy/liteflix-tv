'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const R=require('../app/assets/tv-routes.js');
const C=require('../app/assets/qa-catalog.js');
const rows=C.get(), item=id=>rows.find(x=>x.id===id);
const tv=item('island'), film=item('letters'), e1='s1:e1',e2='s1:e2';

test('only two out of 48 records offer sample candidates; no static "playable" claim',()=>{
  const counts={};
  for(const d of rows){
    const k=R.describe(d).kind;
    counts[k]=(counts[k]||0)+1;
    const plan=R.resolve(d);
    assert.equal(plan.routes.length,d.id==='letters'?1:0);
    assert.notEqual(plan.status,'playable');
    assert.ok(Object.isFrozen(plan));
  }
  assert.deepEqual(counts,{sample:2,rights:1,web:1,metadata:40,fault:1,live:3});
});
test('live, web, unknown rights, unavailable and metadata are separate, non-playback states',()=>{
  for(const [id,reason] of [['light','live'],['wave','live'],['sky','live'],['snow','rights'],
    ['river','web'],['yesterday','metadata'],['night','fault']]){
    const s=R.makeSession(item(id));
    assert.equal(s.begin(),null);assert.equal(s.snapshot().attempt,0);
    assert.equal(s.snapshot().phase,'blocked');assert.equal(s.snapshot().reason,reason);
  }
});
test('exact identity only: no title, catalogue position, episode guess or type conversion',()=>{
  for(const [d,ep] of [[tv,null],[tv,1],[tv,'1'],[tv,'s1:e3'],[tv,'s2:e1'],[film,e1],[null,null],
     [{...tv,type:'movies'},e1],[{...film,type:'live'},null],[{...film,id:'other'},null],
     [{...film,id:['letters']},null],[{...film,id:'__proto__'},null],[{...film,type:'episode'},null]]){
    assert.equal(R.resolve(d,ep).routes.length,0);
  }
  assert.equal(R.resolve({...tv,title:'改名不串集'},e2).routes[0].key,'coastHD');
});
test('foreign URL/asset, wrong rights, cut, episode and duplicate rows are not routes',()=>{
  const {select,allow}=R.test;
  const ok=allow[2];
  const bad=[{asset:'https://outside.invalid/test.mp4'},{url:'https://outside.invalid/'},{asset:'../../foo.mp4'},
    {asset:'signal'},{rights:'unknown'},{kind:'web'},{kind:'live'},{cut:'signal-35'},
    {itemId:'movie:letters'},{episodeId:e1},{asset:'__proto__'}].map(diff=>({...ok,...diff}));
  assert.equal(select(tv,e2,[...bad,null,{},false]).routes.length,0);
  assert.equal(select(tv,e2,[...bad,ok,ok]).routes.length,1);
  assert.equal(select(item('snow'),null,[{...ok,itemId:'movie:snow',episodeId:null}]).routes.length,0);
});
test('fixed local assets are frozen, no catalogue field can override the transport',()=>{
  const plan=R.resolve({...tv,url:'https://external.invalid',file:'garbage',asset:'signal'},e2);
  assert.deepEqual(plan.routes.map(r=>r.file),['fixture-island-e2-720.mp4','fixture-island-e2-360.mp4']);
  assert.throws(()=>{plan.routes[0].file='other';},TypeError);
  assert.throws(()=>plan.routes.pop(),TypeError);
  assert.equal(plan.status,'candidate');
});
test('a resolved plan, loaded metadata or a stale attempt is not playback',()=>{
  const s=R.makeSession(tv,e2);assert.equal(s.snapshot().phase,'resolving');
  const a=s.begin();assert.equal(s.snapshot().phase,'starting');assert.equal(s.begin(),null);
  assert.equal(s.confirm({...a}),false);
  assert.equal(R.matches(a.route,{videoWidth:1280,videoHeight:720,duration:24}),true);
  assert.equal(s.snapshot().phase,'starting');
  assert.equal(s.confirm(a),true);assert.equal(s.snapshot().phase,'confirmed');
  s.stop();assert.equal(s.confirm(a),false);assert.equal(s.fail(a,'error'),null);
});
test('measured dimensions and duration must match the fixed sample before seeking',()=>{
  const route=R.resolve(tv,e2).routes[0];
  const media={videoWidth:1280,videoHeight:720,duration:24};
  for(const patch of [{duration:NaN},{duration:Infinity},{duration:35},{duration:24.2},
      {videoWidth:640},{videoHeight:0},{duration:'24'}]){
    assert.equal(R.matches(route,{...media,...patch}),false);
  }
  assert.equal(R.matches(route,{...media,duration:24.012}),true);
});
test('stale failures ignored, fallback is same episode and cut only, no automatic cycle',()=>{
  for(const err of ['timeout','play-rejected','error','incompatible','seek']){
    const s=R.makeSession(tv,e2),hd=s.begin(),sd=s.fail(hd,err);
    assert.equal(hd.route.cut,sd.route.cut);assert.equal(hd.route.episodeId,sd.route.episodeId);
    assert.equal(sd.route.key,'coastSD');assert.equal(s.confirm(hd),false);assert.equal(s.fail(hd,err),null);
    assert.equal(s.confirm(sd),true);
    assert.equal(s.fail(sd,err),null);assert.equal(s.snapshot().phase,'failed');
    assert.equal(s.snapshot().attempt,2);assert.equal(s.begin(),null);assert.equal(s.confirm(sd),false);
  }
});
test('manual quality change invalidates old ticket; no accidental movie or episode-one alternative',()=>{
  const s=R.makeSession(tv,e2),a=s.begin();s.confirm(a);
  const b=s.switchToOther(a);
  assert.equal(s.snapshot().phase,'starting');assert.equal(s.snapshot().reason,'manual');
  assert.equal(b.route.itemId,a.route.itemId);assert.equal(b.route.cut,a.route.cut);
  assert.equal(s.switchToOther(a),null);assert.equal(s.confirm(a),false);assert.equal(s.confirm(b),true);
  const replay=s.switchToOther(b);assert.equal(replay.route.key,a.route.key);assert.notEqual(replay,a);
  for(const [d,ep] of [[tv,e1],[film,null]]){
    const only=R.makeSession(d,ep),one=only.begin();
    assert.equal(only.switchToOther(one),null);assert.equal(only.fail(one,'error'),null);
    assert.equal(only.snapshot().attempt,1);
  }
});
test('a cancelled resolver does not open media or mutate a later selection',()=>{
  const a=R.makeSession(tv,e1);a.stop();a.stop();
  const b=R.makeSession(tv,e2);const ticket=b.begin();
  assert.equal(a.begin(),null);assert.equal(a.confirm(ticket),false);
  assert.equal(b.accepts(ticket),true);assert.equal(a.snapshot().attempt,0);
  assert.deepEqual(a.snapshot().trace.map(x=>x.stage),['resolving','closed']);
});
const Nav=require('../app/assets/tv-nav.js');
test('horizontal remote navigation stays on the current visual row across viewport scales',()=>{
  for(const scale of [.78,1,1.25,2]){
    const rect=(x,y,w)=>({left:x*scale,right:(x+w)*scale,top:y*scale,bottom:(y+49)*scale});
    const e1=rect(0,0,228),e2={rect:rect(242,0,228)},lower={rect:rect(112,61,130)};
    assert.equal(Nav.findNext(e1,[lower,e2],'right'),e2);
    assert.equal(Nav.findNext(e1,[lower],'right'),null);
    assert.equal(Nav.findNext(e1,[lower,e2],'down'),lower);
  }
});
