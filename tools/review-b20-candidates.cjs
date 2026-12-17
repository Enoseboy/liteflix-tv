'use strict';
// Offline review of a source research bundle. Never makes requests, emits media URLs,
// creates app classification, modifies catalogue files or imports third-party code.
const fs = require('node:fs');
const keys = new Set('category provider title officialId year kind detail ageBands candidate languageEvidence nominalSeconds'.split(' '));
const cats = new Set(['少儿','儿童','英语动画','英语纪录片']);
const allowed = {
 S01: {host:'www.tvokids.com', detail:/^\/show\/[a-z0-9-]+\/season\d+\/[a-z0-9-]+\/?$/i},
 S02: {host:'video.blender.org', detail:/^\/videos\/watch\/[0-9a-f-]{36}$/i},
 S03: {host:'images-assets.nasa.gov', detail:/^\/video\/[^/]+\/metadata\.json$/u}
};
function exactURL(raw) {
 if(typeof raw!=='string'||!raw.startsWith('https://')||/[\\\s]/u.test(raw))throw Error('URL 格式无效');
 const u = new URL(raw);
 if(u.username||u.password||u.port||u.hash)throw Error('URL 无法作为审查证据');
 return u;
}
function evaluate(batch, catalog = null) {
 if(!batch || batch.schema!==1 || !Array.isArray(batch.records)||batch.records.length>1000)throw Error('候选批次格式无效');
 if(catalog && (typeof catalog.version!=='string'||!catalog.items||typeof catalog.items!=='object'||Array.isArray(catalog.items)))throw Error('片库版本或条目索引无效');
 const rows=[], seen=new Set();
 for(const r of batch.records) {
  if(!r||Object.keys(r).some(k=>!keys.has(k))||!Object.hasOwn(allowed,r.provider)||!cats.has(r.category)||typeof r.title!=='string'||!r.title.trim()||typeof r.officialId!=='string'||!r.officialId.trim()||!['movie','series'].includes(r.kind))throw Error('候选条目或字段无效');
  if(r.nominalSeconds!=null&&(!Number.isInteger(r.nominalSeconds)||r.nominalSeconds<=0))throw Error('时长无效');
  const k=JSON.stringify([r.provider,r.officialId]);
  if(seen.has(k))throw Error('同来源节目重复');seen.add(k);
  const u=exactURL(r.detail),p=allowed[r.provider];
  if(u.hostname!==p.host || u.search || !p.detail.test(u.pathname))throw Error('证据必须是对应发布方的节目详情，而不是媒体地址');
  if(r.provider==='S01'&&u.pathname.split('/')[2]!==r.officialId)throw Error('TVOkids 节目 ID 不符');
  if(r.provider==='S02'&&u.pathname.split('/').at(-1)!==r.officialId)throw Error('Blender 节目 ID 不符');
  if(r.provider==='S03'&&decodeURIComponent(u.pathname.split('/')[2])!==r.officialId)throw Error('NASA 节目 ID 不符');
  if(!Array.isArray(r.ageBands)||r.ageBands.some(x=>!['Ages 3-4','Ages 5-6','Ages 7+'].includes(x)))throw Error('年龄标签须保留发布方原档位');
  let state, typedId=null;
  if(r.provider==='S01'){
   if(!['少儿','儿童'].includes(r.category)||r.kind!=='series'||r.languageEvidence!==null)throw Error('年龄证据不能替代题材或原声');
   const low=r.ageBands.some(x=>x!=='Ages 7+'), high=r.ageBands.includes('Ages 7+');
   if(!low&&!high||r.category==='少儿'&&high||r.category==='儿童'&&!high)throw Error('栏目与官方年龄证据不一致');
   state=low&&high?'mixed-age-review':'official-page-only';
  }else if(r.provider==='S02'){
   if(r.category!=='英语动画'||r.kind!=='movie')throw Error('Blender 栏目不符');
   const lang=exactURL(r.languageEvidence);
   const m=lang.hostname==='www.themoviedb.org'&&/^\/movie\/([1-9]\d*)(?:-[a-z0-9-]+)?$/i.exec(lang.pathname);
   if(m)typedId='movie:'+m[1];
   else if(lang.hostname!=='video.blender.org'||lang.pathname!=='/api/v1/video-channels/blender_open_movies/videos')throw Error('Blender 语言证据来源不符');
   state='verify-original-dialogue-and-license';
  }else{
   if(r.category!=='英语纪录片')throw Error('NASA 栏目不符');
   if(r.languageEvidence!==null&&r.languageEvidence!==r.detail)throw Error('NASA 证据必须绑定同一媒体的元数据');
   state=r.languageEvidence===null?'language-undetermined':'verify-documentary-original-audio-and-rights';
  }
  const existing=!!(typedId&&catalog&&Object.hasOwn(catalog.items,typedId));
  rows.push({provider:r.provider,title:r.title,category:r.category,state,typedId,existing,playback:'not-verified'});
 }
 return {batch:batch.batch, catalogVersion:catalog?.version??null, rows, activeAdditions:0, verifiedDevicePlayback:0, verifiedIndependentBackup:0};
}
if(require.main===module){
 const fp=process.argv[2], cp=process.argv[3];
 if(!fp)throw Error('Usage: node tools/review-b20-candidates.cjs CANDIDATES.json [catalog.json]');
 const read=p=>JSON.parse(fs.readFileSync(p,'utf8').replace(/^\uFEFF/,''));
 const out=evaluate(read(fp),cp?read(cp):null);
 const counts={};for(const x of out.rows){counts[x.state]=(counts[x.state]||0)+1;}
 console.log(JSON.stringify({batch:out.batch,catalogVersion:out.catalogVersion,count:out.rows.length,counts,existingTypedIds:out.rows.filter(x=>x.existing).map(x=>x.typedId),activeAdditions:out.activeAdditions,verifiedDevicePlayback:0,verifiedIndependentBackup:0},null,2));
}
module.exports={evaluate};
