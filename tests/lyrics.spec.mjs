import test from 'node:test';
import assert from 'node:assert/strict';
import {parseLyrics,resolveLyrics} from '../server/lyrics.mjs';

test('time codes, repeated lines, translations and signed offset',()=>{
  assert.deepEqual(parseLyrics('[ti:demo]\n[offset:-150]\n[00:02.2][00:04.050]A\n[00:02.20]B\n[00:00.1]C'),
    [{at:0,text:'C'},{at:2050,text:'A\nB'},{at:3900,text:'A'}]);
  assert.deepEqual(parseLyrics('first\n\nsecond'),[{text:'first'},{text:'second'}]);
});
test('only invoke the online provider if requested and locally missing',async()=>{
  let called=0;
  const online=async()=>{called++;return {source:'lrclib',text:'[00:12.24]C'}};
  for(const source of ['tags','lrc']){
    const found=await resolveLyrics({},true,async()=>({source,text:'demo'}),online);
    assert.equal(found.source,source);
    assert.equal(found.synced,false);
  }
  await resolveLyrics({},false,async()=>({}),online);
  assert.equal(called,0);
  const found=await resolveLyrics({},true,async()=>({}),online);
  assert.equal(found.synced,true);assert.equal(called,1);
});
