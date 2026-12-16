'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
function source(name) {
  return fs.readFileSync(path.join(__dirname,'../app/src/main/java/app/liteflix/tv',name+'.java'),'utf8');
}
function between(str,first,next) {
  const start=str.indexOf(first),end=str.indexOf(next,start+first.length);
  assert.ok(start>=0&&end>start,first);
  return str.slice(start,end);
}

test('the offline reader has no new external launch, player or account write surface',()=>{
  const display=source('RecoveryPanel'),model=source('RecoveryShelf');
  for(const text of [display,model]){
    assert.doesNotMatch(text,/(?:java\.net|android\.net|android\.webkit|androidx\.media3|Intent|startActivity|loadUrl|setOnClickListener|SharedPreferences|toggleFavorite|forgetHistory|requestPlay)\b/);
    assert.doesNotMatch(text,/\.(?:refresh|openConnection|play|launch|write|save|clearDiskCache)\s*\(/);
  }
  assert.match(display,/\.setAutoLinkMask\(0\)/);
  assert.match(display,/\.setLinksClickable\(false\)/);
  assert.match(model,/CatalogRepository\.Snapshot snapshot/);
  assert.match(model,/snapshot\.toCompactJson\(\)/);
});

test('only explicit recovery selection reads local state; no refresh or destructive actions',()=>{
  const menu=between(source('RecoveryScreen'),'case CACHE:', 'case SAMPLE:');
  assert.match(menu,/action\.inspect\(this,panel\)/);
  assert.doesNotMatch(menu,/\.sample\(|\.retry\(/);
  const task=between(source('MainActivity'),'void inspect(RecoveryScreen owner','void retry()');
  assert.match(task,/worker\.execute\(/);
  assert.match(task,/directory\.inspectCache\(library\.snapshot\(\)\)/);
  assert.doesNotMatch(task,/\.(?:refresh|confirm|write|save|startActivity|clearDiskCache|check|download)\s*\(/);
  const directory=between(source('Directory'),'RecoveryShelf inspectCache','boolean evictDiskOnly');
  assert.match(directory,/RecoveryShelf\.from\(cache\(\)\.snapshot\(\),records\)/);
  assert.doesNotMatch(directory,/\.(?:refresh|write|save|clearDiskCache|download)\s*\(/);
});

test('stale owners or panels cannot replace current screen, and Back restores menu',()=>{
  const ui=source('RecoveryScreen'),home=source('MainActivity');
  assert.match(home,/if\(closing\|\|recovery!=owner\|\|!owner\.accepts\(target\)\)return/);
  assert.match(home,/if\(!closing&&!isFinishing\(\)&&recovery==owner\)owner\.present\(target,result\)/);
  assert.match(ui,/if\(!accepts\(expected\)\)return;\s+menu\.cancel\(\);/);
  assert.match(ui,/if\(!panel\.input\(name\)\)\{panel=null;show\(\);\}/);
  assert.match(ui,/if\(submit&&!menu\.confirm\(e\.getAction\(\),e\.getRepeatCount\(\),e\.getKeyCode\(\),e\.isCanceled\(\)\)\)return true/);
});
