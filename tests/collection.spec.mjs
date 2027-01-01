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
test('legacy hearts remain private and unchanged when history is updated',t=>{
  const {c,z,dir}=setup(t);
  const favorites=[{title:'Old',artist:'Artist',album:'Album',length:120}];
  writeFileSync(c.file,JSON.stringify({favorites,record:false,recent:[]}));
  const loaded=new Collection(dir,'mock');
  assert.equal(loaded.list().favorites,null);
  assert.throws(()=>loaded.update(z,{op:'favorite',track:trackKey(z),value:true}));
  assert.throws(()=>loaded.update(z,{op:'remove',value:loaded.id(favorites[0])}));
  loaded.update(z,{op:'record',value:true});
  loaded.observe([z]);
  assert.deepEqual(JSON.parse(readFileSync(c.file)).favorites,favorites);
});
test('stale track and unrecognized actions cannot change favorites',t=>{
  const {c,z}=setup(t);
  const old=trackKey(z);
  z.now_playing.length++;
  assert.throws(()=>c.update(z,{op:'favorite',track:old,value:true}));
  assert.throws(()=>c.update(z,{op:'record',value:'true'}));
  assert.throws(()=>c.update(z,{op:'play'}));
  assert.deepEqual(c.list(),{favorites:null,recent:[],record:false});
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
