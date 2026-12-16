const test=require('node:test');
const assert=require('node:assert/strict');
const {create,boundSeek}=require('../app/assets/playback-progress.js');
test('paused, seeking and initial decoded frame do not write bookmark',()=>{
  const q=create(1.25);
  assert.equal(q.sample(24,false,false),1.25);
  assert.equal(q.sample(24,true,true),1.25);
  assert.equal(q.sample(24,true,false),1.25);
  assert.equal(q.sample(24.05,true,false),24.05);
});
test('nonlinear discontinuity and duplicate frames do not write bookmark',()=>{
  const q=create(2);
  q.sample(3,true,false);q.sample(30,true,false);
  assert.equal(q.sample(30,true,false),2);
  q.reset();assert.equal(q.sample(0,true,false),2);
  assert.equal(q.sample(.04,true,false),.04);
});
test('jump clamped to duration bounds and invalid actual timeline rejected',()=>{
  assert.equal(boundSeek(5,10,35),15);
  assert.equal(boundSeek(.3,-10,35),0);
  assert.equal(boundSeek(32,10,35),34.75);
  assert.equal(boundSeek(0,10,NaN),null);
  assert.equal(boundSeek(0,10,0),null);
});
