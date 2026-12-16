'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const M=require('../app/src/main/assets/tv-model.js');
const sample='tv:local-author';
const orig={schema:1,item:sample,stem:'scene-v1'};
function stem(kit,overrides={},debugIds=[sample]){
  const row={id:sample,type:'series',title:'sample',sample:true,originalArtwork:kit,...overrides};
  return M.parseData({schema:1,items:[row],debugIds}).data[0].artwork;
}
test('artwork references require a native experimental sample, matching row and declaration',()=>{
  assert.equal(stem(orig),'scene-v1');
  assert.equal(stem(orig,{},[]),null);
  assert.equal(stem(orig,{sample:false}),null);
  assert.equal(stem(orig,{type:'live'}),null);
  assert.equal(stem({...orig,item:'movie:other'}),null);
  assert.equal(stem({...orig,schema:'1'}),null);
  assert.equal(stem(undefined,{hero:{src:'art/test.webp'},poster:'art/test.webp'}),null);
});
test('artwork identifiers cannot become remote, traversal, query or uncontrolled file names',()=>{
  for(const value of [undefined,[],0,true,'','/foo','image.jpeg','../file','a?b','a/b','file://',
      'data:image/svg+xml,abc','HTTPS://example.invalid','a\n','a\\x','a#','%20','a'.repeat(25)]){
    assert.equal(stem({...orig,stem:value}),null);
    assert.equal(M.imageSpec(value,'hero',1280,720,1),null);
  }
  assert.equal(M.imageSpec('scene-v1','untrusted',1280,720,1),null);
});
test('horizontal and upright scales use physical pixels, not the CSS viewport',()=>{
  const spec=(w,h,dpr,kind='hero')=>M.imageSpec('scene-v1',kind,w,h,dpr)?.src;
  assert.equal(spec(960,540,2),'art/scene-v1-wide.webp');
  assert.equal(spec(960.1,540,2),'art/scene-v1-uhd.webp');
  assert.equal(spec(1550,410,2),'art/scene-v1-uhd.webp');
  assert.equal(spec(3840,2160,1),'art/scene-v1-uhd.webp');
  assert.equal(spec(3841,410,1),undefined);
  assert.equal(spec(2900,2161,1),undefined);
  assert.equal(spec(360,540,2,'cover'),'art/scene-v1-cover.webp');
  assert.equal(spec(361,540,2,'cover'),undefined);
  assert.equal(spec(350,541,2,'cover'),undefined);
  for(const invalid of [undefined,NaN,Infinity,0,-1,'320']) {
    assert.equal(spec(invalid,320,1),undefined);
    assert.equal(spec(320,invalid,1),undefined);
    assert.equal(spec(320,320,invalid),undefined);
  }
});
