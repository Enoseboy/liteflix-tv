'use strict';
// Compare the calendar inside this build against an independent day-key grouping
// of a sanitized, local Snapshot.toCompactJson() export. No requests or URL inputs.
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const cp = require('node:child_process');
const crypto = require('node:crypto');
const [fixture,apk='app/build/outputs/apk/debug/app-debug.apk'] = process.argv.slice(2);
if (!fixture) throw new Error('usage: node tools/verify-packed-calendar.cjs compact.json [debug.apk]');
const file = fs.readFileSync(fixture);
assert.ok(file.length<=12*1024*1024);
assert.ok(!/https?:|authorization|bearer |[?&]token=/i.test(file.toString()),'fixture must be sanitized');
const modelFile = path.resolve(__dirname,'../app/src/main/assets/tv-model.js');
const asset = cp.execFileSync('unzip',['-p',path.resolve(apk),'assets/tv-model.js']);
assert.deepEqual(asset,fs.readFileSync(modelFile));
const M=require(modelFile), doc=JSON.parse(file);
const byId=new Map(doc.items.map(x=>[x.id,x]));
const days=new Map(), counts=new Map();
for(const id of doc.calendar){
  const {date}=byId.get(id);
  if(!date)continue;
  assert.match(date,/^\d{4}-\d{2}-\d{2}$/);
  if(!days.has(date))days.set(date,[]);
  days.get(date).push(id);
  const year=date.slice(0,4);
  counts.set(year,(counts.get(year)||0)+1);
}
const detail=[];
for(const today of ['2026-12-16','2026-12-31','2027-01-01']){
  const now=Number(today.slice(0,4));
  const choices=Array.from({length:13},(_,i)=>String(now+1-i));
  choices.push(...Array.from(counts.keys()).filter(y=>Number(y)>1900&&Number(y)<now-11&&counts.get(y)>=10)
    .sort().reverse().slice(0,24-choices.length));
  const d=M.parseData({...doc,discovery:{...doc.discovery,today,yearChoices:choices}}).discovery;
  assert.deepEqual(d.years,choices);
  const ordered=[...days.keys()].sort();
  let checked=0,rows=0;
  for(const selector of ['soon',...choices]){
    const target=selector==='soon'?ordered.filter(v=>v>today):ordered.filter(v=>v.startsWith(selector+'-')).reverse();
    const actual=M.timeline(d,selector);
    const months=[...new Set(target.map(dt=>dt.slice(0,7)))];
    assert.deepEqual(actual.map(g=>g.key),months);
    assert.deepEqual(actual.flatMap(g=>g.days.map(x=>x.key)),target);
    for(const month of actual){
      const dates=target.filter(dt=>dt.startsWith(month.key+'-'));
      assert.deepEqual(month.days.map(x=>x.key),dates);
      assert.deepEqual(month.entries.map(x=>x.id),dates.flatMap(dt=>days.get(dt)));
      for(const day of month.days){
        assert.deepEqual(day.entries.map(x=>x.id),days.get(day.key));
        rows+=day.entries.length;
      }
    }
    checked++;
  }
  detail.push({today,checked,rows});
}
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
console.log(JSON.stringify({case:'calendar-model-vs-day-index',apkSha256:sha(fs.readFileSync(apk)),
  sanitizedSnapshotSha256:sha(file),details:detail,views:detail.reduce((n,row)=>n+row.checked,0),
  originalOrderChecked:true,urls:false,networkRequests:0,errors:0}));
