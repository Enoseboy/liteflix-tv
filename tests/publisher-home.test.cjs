'use strict';
const test=require('node:test'), assert=require('node:assert/strict');
const M=require('../app/src/main/assets/tv-model.js');
const film={id:'movie:lf-official-sintel',title:'Sintel',type:'movies',boundRoutes:{'s1:e1':1}};
test('a native published-film binding is playable without being mislabeled as a fixture',()=>{
 const d=M.parseData({schema:1,items:[film],featured:[film.id],publisherIds:[film.id]}).featured[0];
 assert.equal(d.sample,false);assert.equal(d.test,false);
 assert.equal(M.describe(d).kind,'publisher');assert.equal(M.routeCount(d,'s1:e1'),1);assert.equal(M.routeCount(d,'s1:e2'),0);
});
test('item metadata alone cannot promote a catalogue record into playback',()=>{
 const d=M.parseData({schema:1,items:[{...film,publisher:true}],featured:[film.id]}).featured[0];
 assert.equal(M.describe(d).kind,'catalog');assert.equal(M.routeCount(d,'s1:e1'),0);
});
