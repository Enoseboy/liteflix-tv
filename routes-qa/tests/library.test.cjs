'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {create,KEY} = require('../app/assets/tv-library-state.js');

function memory(initial){
 const map=new Map(Object.entries(initial || {}));
 return {getItem:k=>map.get(k)??null,setItem(k,v){map.set(k,v);},map};
}
const event=(itemId,positionSeconds,more={})=>({itemId,positionSeconds,durationSeconds:100,confirmed:true,...more});
const ep=(n,positionSeconds,more={})=>event('tv:203',positionSeconds,{episodeId:'s1-e'+n,...more});

test('收藏持久化并按最近操作排列，详情可查询当前收藏状态',()=>{
 const storage=memory(), a=create({storage,now:()=>100});
 assert.equal(a.toggleFavorite('movie:1').persisted,true);
 a.toggleFavorite('tv:203');assert.equal(a.isFavorite('tv:203'),true);
 assert.deepEqual(create({storage}).listFavorites().map(x=>x.itemId),['tv:203','movie:1']);
 assert.equal(a.toggleFavorite('tv:203').active,false);
 assert.deepEqual(create({storage}).listFavorites().map(x=>x.itemId),['movie:1']);
 assert.equal(a.listFavorites()[0].focusKey,'tv-favorite:movie:1');
});
test('真实确认、有限媒体时长、稳定集标识是写入前置条件',()=>{
 const storage=memory(), a=create({storage});
 assert.deepEqual(a.recordConfirmedProgress(event('movie:1',23,{confirmed:false})),{ok:false,reason:'unconfirmed'});
 assert.equal(a.recordConfirmedProgress(event('movie:1',22,{durationSeconds:Infinity})).ok,false);
 assert.equal(a.recordConfirmedProgress(event('movie:1',Number.NaN)).ok,false);
 assert.equal(a.recordConfirmedProgress(event('tv:203',22)).ok,false);
 assert.equal(a.recordConfirmedProgress(event('other:203',22,{kind:'tv'})).ok,false);
 assert.equal(a.recordConfirmedProgress(event('https://some.site/watch',22)).ok,false);
 assert.equal(a.recordConfirmedProgress(ep(1,22,{episodeId:'s1/ep1'})).ok,false);
 assert.equal(a.recordConfirmedProgress(event('movie:1',101)).ok,false);
 assert.equal(storage.getItem(KEY),null);
});
test('只存允许的字段，不写播放 URL、密钥、cookie、广告标识',()=>{
 const storage=memory(), a=create({storage,now:()=>225});
 const input=ep(1,23,{url:'fixture://never',token:'secret',cookie:'private',adId:'tracking'});
 assert.equal(a.recordConfirmedProgress(input).persisted,true);
 const raw=storage.getItem(KEY);assert.doesNotMatch(raw,/fixture|secret|private|tracking|url|token/i);
 const row=JSON.parse(raw).history[0];
 assert.deepEqual(row,{itemId:'tv:203',episodeId:'s1-e1',positionSeconds:23,durationSeconds:100,completed:false,updatedAt:225,seq:1});
});
test('同一集按稳定键覆盖，不同集保留，继续观看按剧取最新一集',()=>{
 const storage=memory(),a=create({storage,now:()=>99});
 a.recordConfirmedProgress(ep(1,10));a.recordConfirmedProgress(ep(1,23));
 a.recordConfirmedProgress(ep(2,56));a.recordConfirmedProgress(event('movie:1',33));
 const fresh=create({storage});
 assert.deepEqual(fresh.listHistory().map(x=>[x.itemId,x.episodeId,x.positionSeconds]),
   [['movie:1',null,33],['tv:203','s1-e2',56],['tv:203','s1-e1',23]]);
 assert.deepEqual(fresh.listContinue().map(x=>[x.itemId,x.episodeId]),[['movie:1',null],['tv:203','s1-e2']]);
 assert.equal(fresh.listContinue({limit:1})[0].focusKey,'tv-continue:movie:1');
 assert.match(fresh.listHistory()[1].focusKey,/^tv-history:/);
});
test('完播保留历史，不从列表复活旧集；显式从头重看可重新出现',()=>{
 const a=create({storage:memory()});
 a.recordConfirmedProgress(ep(1,21));
 a.recordConfirmedProgress(ep(2,98,{ended:true}));
 assert.equal(a.listHistory()[0].completed,true);
 assert.equal(a.listContinue().length,0);
 a.recordConfirmedProgress(ep(2,17));assert.equal(a.listContinue().length,0);
 a.recordConfirmedProgress(ep(2,4,{replay:true}));
 assert.equal(a.listContinue()[0].episodeId,'s1-e2');
});
test('不把很早的 ended 信号或手动拖近尾部当完播写入',()=>{
 const storage=memory(),a=create({storage});
 const early=a.recordConfirmedProgress(ep(1,8,{ended:true}));
 assert.equal(early.entry.completed,false);
 assert.equal(a.recordConfirmedProgress(ep(1,98,{confirmed:false})).ok,false);
 assert.equal(a.listContinue()[0].positionSeconds,8);
});
test('删除单集、删除剧组和清空历史都不改收藏与原来的独立数据键',()=>{
 const storage=memory({'liteflix-existing-favorites':'old-values'}),a=create({storage});
 a.toggleFavorite('tv:203');a.toggleFavorite('movie:1');
 a.recordConfirmedProgress(ep(1,29));a.recordConfirmedProgress(ep(2,30));a.recordConfirmedProgress(event('movie:1',40));
 assert.equal(a.removeHistory('tv:203','s1-e1').removed,1);
 assert.deepEqual(a.listHistory({itemId:'tv:203'}).map(x=>x.episodeId),['s1-e2']);
 assert.equal(a.removeHistory('tv:203').removed,1);
 assert.equal(a.clearHistory().removed,1);
 assert.equal(a.listHistory().length,0);assert.equal(a.listFavorites().length,2);
 assert.equal(storage.getItem('liteflix-existing-favorites'),'old-values');
});
test('本地脏 JSON、旧 schema、新 schema、混杂条目原字节保留且可临时工作',()=>{
 for (const raw of ['{坏}', '{"schema":0,"history":[]}', '{"schema":9,"memo":"future"}',
   '{"schema":1,"seq":1,"favorites":[{"itemId":null,"updatedAt":0,"seq":1}],"history":[]}']){
   const storage=memory({[KEY]:raw}),a=create({storage});
   assert.equal(a.status().mode,'memory');
   assert.equal(a.toggleFavorite('movie:9').persisted,false);
   assert.equal(a.recordConfirmedProgress(event('movie:9',19)).persisted,false);
   assert.equal(a.listContinue()[0].itemId,'movie:9');
   a.clearHistory();
   assert.equal(storage.getItem(KEY),raw);
 }
});
test('localStorage 读取异常和 quota 异常可降级；后续可用不同记录时再写盘',()=>{
 const denied=create({storage:{getItem(){throw new Error('not available');},setItem(){throw new Error('do not call');}}});
 assert.equal(denied.status().reason,'storage-unavailable');
 assert.equal(denied.toggleFavorite('movie:1').persisted,false);
 const storage=memory(), original=storage.setItem;let full=true;
 storage.setItem=(k,v)=>{if(full)throw new Error('quota');original.call(storage,k,v);};
 const a=create({storage});assert.equal(a.toggleFavorite('movie:2').persisted,false);
 assert.equal(a.status().reason,'write-failed');assert.equal(storage.getItem(KEY),null);
 full=false;assert.equal(a.recordConfirmedProgress(event('movie:2',31)).persisted,true);
 assert.equal(create({storage}).isFavorite('movie:2'),true);
});
test('不盲写其它实例刚保存的数据；上限到达不删旧记录',()=>{
 const storage=memory(), a=create({storage,favoriteCap:1,historyCap:1}), b=create({storage});
 a.toggleFavorite('movie:1');assert.equal(a.toggleFavorite('movie:2').reason,'favorites-limit');
 a.recordConfirmedProgress(event('movie:1',10));assert.equal(a.recordConfirmedProgress(event('movie:2',9)).reason,'history-limit');
 const original=storage.getItem(KEY);
 assert.equal(b.toggleFavorite('movie:4').persisted,false);
 assert.equal(b.status().reason,'storage-changed');
 assert.equal(storage.getItem(KEY),original);
});
const catalog=[
 {key:'movie:2',name:'速度与激情 10',year:'2023',aliases:['Fast X','狂野时速１０']},
 {key:'tv:1',name:'三体',aliases:['三体 电视剧','3 Body Problem'],year:2023,type:'tv'},
 {key:'tv:2',name:'三体 动画',aliases:['三体'],year:2022,type:'tv'},
 {key:'movie:1',name:'速度与激情 10',year:'2023',aliases:['素材对照']},
 {key:'bad/id',name:'不进入索引'},
];
test('搜索命中标题、中文别名、数字和全角，并把精确标题排在别名之前',()=>{
 const a=create({storage:null,catalog});
 assert.deepEqual(a.search('三体').map(x=>x.itemId),['tv:1','tv:2']);
 assert.equal(a.search('３ body problem')[0].itemId,'tv:1');
 assert.equal(a.search('狂野时速 10')[0].itemId,'movie:2');
 assert.equal(a.search('Fast X')[0].itemId,'movie:2');
 assert.deepEqual(a.search('三体 2023').map(x=>x.itemId),['tv:1']);
 assert.equal(a.search('不进入索引').length,0);
 assert.deepEqual(a.search('　'),[]);
});
test('同分排序不依赖片库排列，历史和搜索的焦点由稳定键定位',()=>{
 const a=create({storage:null,catalog}),first=a.search('速度与激情 10').map(x=>x.focusKey);
 assert.deepEqual(first,['tv-search:movie:1','tv-search:movie:2']);
 assert.equal(a.replaceCatalog([...catalog].reverse()),4);
 assert.deepEqual(a.search('速度与激情 10').map(x=>x.focusKey),first);
 assert.deepEqual(a.search('速度',{limit:1}).map(x=>x.focusKey),[first[0]]);
});
test('调用方获得副本；修改返回对象不污染保存的数据',()=>{
 const a=create({storage:memory()});
 a.toggleFavorite('movie:1');a.recordConfirmedProgress(event('movie:1',28));
 a.listHistory()[0].positionSeconds=99;a.listFavorites()[0].itemId='movie:2';
 assert.equal(a.listContinue()[0].positionSeconds,28);
 assert.equal(a.isFavorite('movie:1'),true);assert.equal(a.isFavorite('movie:2'),false);
});

test('replacing a catalog revision, title and ordering never reassigns stored episode rows',()=>{
 const storage=memory(),a=create({storage,catalog:[{itemId:'tv:203',title:'旧目录剧名'}]});
 a.recordConfirmedProgress(ep(1,14));a.recordConfirmedProgress(ep(2,29));
 const bytes=storage.getItem(KEY);
 a.replaceCatalog([{itemId:'tv:204',title:'旧目录剧名',type:'tv'},{itemId:'tv:203',title:'新目录剧名',type:'tv'}]);
 assert.equal(a.search('旧目录剧名')[0].itemId,'tv:204');
 assert.equal(a.search('新目录剧名')[0].itemId,'tv:203');
 assert.deepEqual(a.listHistory({itemId:'tv:203'}).map(r=>[r.episodeId,r.positionSeconds]),[['s1-e2',29],['s1-e1',14]]);
 assert.deepEqual(a.listHistory({itemId:'tv:204'}),[]);
 assert.equal(storage.getItem(KEY),bytes);
});
