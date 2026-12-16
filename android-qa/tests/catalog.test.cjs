const test=require('node:test');
const assert=require('node:assert/strict');
const c=require('../app/assets/qa-catalog.js');
const entry={id:'tester',title:'独立元数据测试',genre:'合成',date:'2026',tone:0,progress:0,type:'movies',keywords:'sample'};
const fixture=()=>({source:'original_testing_metadata',revision:'qa-test',items:[{...entry}]});
test('48 original metadata items, no repeated ids, and records immutable',()=>{
  assert.equal(c.get().length,48);
  assert.equal(new Set(c.get().map(x=>x.id)).size,48);
  assert.equal(Object.isFrozen(c.get()[0]),true);
  assert.equal(c.get().filter(x=>x.type==='live').length,3);
});
test('search matches Chinese title and seeded transliteration',()=>{
  assert.deepEqual(c.search('岛屿').map(x=>x.id),['island']);
  assert.deepEqual(c.search(' XINGJI ').map(x=>x.id),['letters']);
  assert.equal(c.search('no matching test string').length,0);
});
test('offline adapter forbids external fields, duplicates, and alternate source',()=>{
  assert.equal(c.validate(fixture()).length,1);
  const cases=[
    {...fixture(),source:'remote'}, {...fixture(),url:'https://outside.invalid/catalog'},
    {...fixture(),items:[{...entry,playUrl:'https://outside.invalid/film.m3u8'}]},
    {...fixture(),items:[{...entry,poster:'https://outside.invalid/file.jpg'}]},
    {...fixture(),items:[entry,entry]},
    {...fixture(),items:[{...entry,id:'https://outside.invalid'}]},
  ];
  for(const d of cases) assert.throws(()=>c.validate(d));
});
