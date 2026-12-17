'use strict';
const {test}=require('node:test'),a=require('node:assert/strict');
const {evaluate}=require('../tools/review-b20-candidates.cjs');
const b=require('../docs/intake/b20-candidates.json');
test('40 review candidates never become sources or claimed device playback',()=>{
 const r=evaluate(b);a.equal(r.rows.length,40);a.equal(r.activeAdditions,0);a.equal(r.verifiedDevicePlayback,0);a.equal(r.verifiedIndependentBackup,0);
 const g={};for(const x of r.rows)g[x.state]=(g[x.state]||0)+1;
 a.deepEqual(g,{'official-page-only':14,'mixed-age-review':6,'verify-original-dialogue-and-license':10,'verify-documentary-original-audio-and-rights':7,'language-undetermined':3});
});
test('foreign, direct media, query-bearing details and mismatched publisher identity reject',()=>{
 for(const url of ['https://other.example/show/test/season1/full','https://www.tvokids.com/media/movie.mp4','https://www.tvokids.com/show/paw-patrol/season14/pups-save-the-garboni?token=example','https://www.tvokids.com/show/other/season1/full']){
  const d=structuredClone(b);d.records[0].detail=url;a.throws(()=>evaluate(d));
 }
});
test('do not accept claims of rights or media fields and do not accept title equality as identity',()=>{
 const d=structuredClone(b);d.records[0].playbackUrl='x';a.throws(()=>evaluate(d));
 const r=evaluate(b,{version:'staging',items:{'movie:9761':['any'],'tv:9761':['any'],'movie:7':['Elephants Dream']}});
 a.deepEqual(r.rows.filter(x=>x.existing).map(x=>x.typedId),['movie:9761']);a.equal(r.activeAdditions,0);
});
test('age overlap stays in review; wrong age mapping, duplicate source ID or missing NASA language stay closed',()=>{
 const row=b.records.find(x=>x.candidate==='mixed-age');a.ok(row);
 const d=structuredClone(b);d.records.find(x=>x.officialId===row.officialId).category='少儿';a.throws(()=>evaluate(d));
 const du=structuredClone(b);du.records.push(du.records[0]);a.throws(()=>evaluate(du));
 a.equal(evaluate(b).rows.filter(x=>x.state==='language-undetermined').length,3);
});
