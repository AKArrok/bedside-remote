import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {Collection} from '../server/collection.mjs';
import {trackKey} from '../server/roon.mjs';

function setup(t){
  const dir=mkdtempSync(join(tmpdir(),'bedside-test-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true,maxRetries:3}));
  const z={zone_id:'a',state:'playing',now_playing:{length:80,image_key:'private-key',
    three_line:{line1:'Sample',line2:'Artist',line3:'First'}}};
  return {c:new Collection(dir,'mock'),z,dir};
}
test('favorites survive restart, deduplicate across zones and isolate Cores',t=>{
  const {c,z,dir}=setup(t);
  const save=()=>c.update(z,{op:'favorite',track:trackKey(z),value:true});
  save();z.zone_id='b';save();
  assert.equal(c.list().favorites.length,1);
  z.now_playing.three_line.line3='Second';
  assert.equal(c.favorite(z),false);
  save();
  const other=new Collection(dir,'mock');
  assert.equal(other.favorite(z),true);
  assert.equal(new Collection(dir,'other').favorite(z),false);
  assert.doesNotMatch(readFileSync(c.file,'utf8'),/private-key/);
  other.update(z,{op:'remove',value:c.list().favorites[0].id});
  assert.equal(other.favorite(z),false);
  assert.equal(other.list().favorites.length,1);
});
test('stale track and unrecognized actions cannot change favorites',t=>{
  const {c,z}=setup(t);
  const old=trackKey(z);
  z.now_playing.length++;
  assert.throws(()=>c.update(z,{op:'favorite',track:old,value:true}));
  assert.throws(()=>c.update(z,{op:'record',value:'true'}));
  assert.throws(()=>c.update(z,{op:'play'}));
  assert.deepEqual(c.list(),{favorites:[],recent:[],record:false});
});
test('history is opt-in, bounded, deduplicated, and clearable during playback',t=>{
  const {c,z,dir}=setup(t);
  c.observe([z]);assert.equal(c.list().recent.length,0);
  c.update(z,{op:'record',value:true});z.state='paused';
  c.observe([z]);assert.equal(c.list().recent.length,0);
  z.state='playing';
  for(let i=0;i<105;i++){
    z.now_playing.three_line.line1='Song '+i;
    c.observe([z]);c.observe([z]);
  }
  assert.equal(c.list().recent.length,100);
  assert.equal(new Collection(dir,'mock').list().recent[0].title,'Song 104');
  c.update(z,{op:'clear'});c.observe([z]);
  assert.equal(c.list().recent.length,0);
  c.update(z,{op:'record',value:false});
  z.now_playing.length++;c.observe([z]);
  assert.equal(c.list().recent.length,0);
});
test('corrupt collections are left untouched',t=>{
  const {c,z,dir}=setup(t);
  writeFileSync(c.file,'corrupt');
  const loaded=new Collection(dir,'mock');
  assert.equal(loaded.unavailable,true);
  assert.throws(()=>loaded.update(z,{op:'record',value:true}));
  assert.equal(readFileSync(c.file,'utf8'),'corrupt');
});
