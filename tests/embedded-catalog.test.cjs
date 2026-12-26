'use strict';
const test=require('node:test'), assert=require('node:assert/strict');
const M=require('../app/src/main/assets/tv-model.js');
test('wish queue is separate from favorite and removes invalid duplicate IDs',()=>{
 const out=M.parseLibrary({favorites:['movie:1'],wishes:['movie:2','movie:2','https://bad.invalid'],history:[]});
 assert.deepEqual(out.wishes,['movie:2']); assert.deepEqual(out.favorites,['movie:1']);
});
test('source evidence is non-playable and projects no URLs or injected fields',()=>{
 const item={title:'NASA',services:2,width:1920,height:1080,deviceAccepted:false,silent:true,url:'https://invalid.test/'};
 const out=M.parseData({schema:1,embeddedEvidence:[item,{...item,deviceAccepted:true}]});
 assert.equal(out.embeddedEvidence.length,1);assert.equal(out.embeddedEvidence[0].url,undefined);assert.equal(out.data.length,0);
});
