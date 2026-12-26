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
test('next up never invents episodes or duplicates in-progress titles',()=>{
 const media={id:'tv:1',type:'series'}, map=new Map([[media.id,media]]);
 const eps=()=>['s1:e1','s1:e2','s2:e1'];
 const done={itemId:'tv:1',episodeId:'s1:e1',completed:true};
 assert.equal(M.nextUp([done],map,eps)[0].nextEpisode,'s1:e2');
 assert.deepEqual(M.nextUp([done,{...done,episodeId:'s1:e2',completed:false}],map,eps),[]);
 assert.deepEqual(M.nextUp([{...done,episodeId:'s99:e1'}],map,eps),[]);
 assert.deepEqual(M.nextUp([{...done,episodeId:'s2:e1'}],map,eps),[]);
});
test('QA artwork accepts only known local publisher asset and native dimensions',()=>{
 const x={id:'nasa-svs-14319-concert',title:'NASA',services:2,width:1920,height:1080,deviceAccepted:false,silent:true};
 const art={file:'art/nasa-earth-concert.jpg',width:3840,height:2160,credit:'NASA SVS'};
 const read=a=>M.parseData({schema:1,embeddedEvidence:[{...x,artwork:a}]}).embeddedEvidence[0].artwork;
 assert.equal(read(art).file,art.file);
 assert.equal(read({...art,file:'https://invalid.example/a.jpg'}),null);
 assert.equal(read({...art,width:1920}),null);
});
