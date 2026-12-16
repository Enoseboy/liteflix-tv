'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {parseData}=require('../app/src/main/assets/tv-model.js');
const local={id:'tv:lf-local-signal',title:'test',type:'series',sample:true};
const action={id:'tv:lf-broadcast-lab',episode:'s1:e1',label:'双频道切台实验',note:'本地信号'};
const doc=(extra={})=>({schema:1,items:[local],localAction:action,debugIds:[local.id],...extra});

test('no debug ids or no actual bundled sample: no lab action',()=>{
  assert.equal(parseData(doc({debugIds:[]})).localAction,null);
  assert.equal(parseData(doc({items:[{...local,sample:false}]})).localAction,null);
  assert.equal(parseData(doc({items:[]})).localAction,null);
  assert.equal(parseData(doc({localAction:null})).localAction,null);
  assert.equal(parseData(doc({schema:2})).localAction,null);
});

test('debug action is an id-only local request, never a catalog item or URL',()=>{
  assert.deepEqual(parseData(doc()).localAction,action);
  assert.deepEqual(parseData(doc()).all,[]);
  for(const bad of [{id:local.id},{id:'movie:other'},{id:'https://invalid.invalid'},
                    {episode:'s1:e2'},{id:'tv:lf-a?token=123'},{label:' '},{note:null}]){
    assert.equal(parseData(doc({localAction:{...action,...bad}})).localAction,null);
  }
});
