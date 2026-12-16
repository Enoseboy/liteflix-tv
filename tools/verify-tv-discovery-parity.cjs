#!/usr/bin/env node
'use strict';
// Compare TV against the actual pinned phone library, with a frozen date. No network.
const assert = require('node:assert/strict');
const cp = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const [checkout, ref, classes, dependencies, runDir] = process.argv.slice(2);
if (![checkout, ref, classes, dependencies, runDir].every(Boolean))
  throw new Error('usage: verify-tv-discovery-parity.cjs phone_checkout ref classes dependencies run_dir');
assert.match(ref, /^[0-9a-f]{7,40}$/);
const git = (file) => cp.execFileSync('git', ['-C', checkout, 'show', ref + ':' + file], {
  encoding: 'utf8', maxBuffer: 4 * 1024 * 1024,
});
const raw = git('catalog.json');
const phoneLibrary = git('app/library.js');
const phoneUi = git('app/app.js');
const fixture = path.join(runDir, 'real-catalog.fixture.json');
fs.writeFileSync(fixture, raw, { mode: 0o600, flag: 'wx' });
for (const [first, name] of [['calendar', '上映表'], ['rank', '排行榜'], ['topic', '专题']])
  assert.ok(phoneUi.includes("['" + first + "', '" + name + "']"));
assert.ok(phoneUi.includes("L.rails().filter((r) => r.id !== 'trending')"));
assert.ok(phoneUi.includes('rails.slice(0, 12)'));
assert.ok(phoneUi.includes('cur.items.map((m, i)'));
assert.ok(phoneUi.includes('d.items.slice(0, 30)')); // Rendering bound, not inclusion rule

const normalize = (value) => JSON.parse(JSON.stringify(value));
const sources = JSON.parse(raw);
const all = Object.entries(sources.items);
const combos = new Map();
const groups = new Set();
for (const [, row] of all) {
  combos.set(row.length, (combos.get(row.length) || 0) + 1);
  if (row[8]) groups.add(row[8]);
}
assert.deepEqual([...combos.entries()], [[10, all.length]]);
assert.equal(sources.classification, undefined, 'update field audit on a new feed');

let axis = 0;
for (const today of ['2026-12-16', '2026-12-31', '2027-01-01']) {
  const at = Date.parse(today + 'T12:00:00Z');
  class Frozen extends Date {
    constructor(...args) { super(...(args.length ? args : [at])); }
    static now() { return at; }
  }
  const phoneContext = { Date: Frozen, liteflixCatalog: JSON.parse(raw) };
  vm.runInNewContext(phoneLibrary, phoneContext, { timeout: 1000, filename: 'phone/app/library.js' });
  const phone = phoneContext.LiteFlixLibrary;
  assert.equal(phone.today(), today);

  const run = cp.execFileSync('java', ['-ea', '-Xmx96m', '-Djava.io.tmpdir=' + path.resolve(runDir),
    '-cp', classes + path.delimiter + dependencies, 'app.liteflix.tv.data.CatalogDiscoveryProbe', fixture, today],
    { encoding: 'utf8', maxBuffer: 4 * 1024 * 1024, timeout: 30000 });
  const tv = JSON.parse(run);
  assert.equal(tv.today, today);
  assert.deepEqual(tv.years, normalize(phone.years().years));
  assert.deepEqual(tv.rankings, normalize(phone.rankings().map((r) => ({id:r.id, ids:r.items.map((m)=>m.key)}))));
  assert.deepEqual(tv.topics, normalize(phone.rails().filter((r)=>r.id!=='trending').slice(0,12)
    .map((r)=>({id:r.id,ids:r.items.map((m)=>m.key)}))));
  assert.equal(tv.datedCount, phone.all().filter((m)=>m.date).length);
  assert.equal(tv.metadata.state, 'missing');
  for (const [key, code] of [['movies','movie'],['series','tv']]) {
    assert.equal(tv.sections[key].knownCount, all.length);
    assert.deepEqual(tv.sections[key].ids, normalize(phone.all().filter((m)=>m.type===code).map((m)=>m.key)));
  }
  for (const key of ['animation','englishAnimation','documentary','englishDocumentary','youth','children']) {
    assert.deepEqual(tv.sections[key], {state:'unclassified', ids:[], knownCount:0, totalCount:all.length});
  }
  assert.deepEqual(tv.views.map((v)=>v.selector), ['soon',...tv.years]);
  for (const view of tv.views) {
    const target = normalize(phone.calendar(view.selector).map((m)=>({
      key:m.key, label:m.label, days:m.days.map((d)=>({date:d.date, ids:d.items.map((x)=>x.key)}))})));
    assert.deepEqual(view.months, target);
    assert.equal(view.total, target.flatMap((m)=>m.days).reduce((n,d)=>n+d.ids.length,0));
    axis++;
  }
  console.log('project snapshot parity',today,'years',tv.years.length,'days views',tv.views.length,
    'soon',tv.views[0].total,'dated',tv.datedCount,'topics',tv.topics.length,'rankings',tv.rankings.length);
}
fs.unlinkSync(fixture);
console.log('Project snapshot PASS: items',all.length,'tuples',JSON.stringify([...combos]),
  'regionCodes',groups.size,'animation/English/doc/audience data missing; compared',axis,'calendars');

