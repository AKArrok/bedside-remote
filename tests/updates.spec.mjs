import test from 'node:test';
import assert from 'node:assert/strict';
import {latestWindows} from '../desktop/updates.mjs';

const entry=v=>({tag_name:'v'+v, draft:false, prerelease:false,
  assets:[{state:'uploaded',name:'Bedside-Windows-x64-'+v+'.exe'}]});
const mock=data=>async()=>({ok:true,json:async()=>data});

test('find the highest stable Windows build, even with newer Android-only releases',async()=>{
  const entries=[entry('0.9.9'),entry('0.11.10'),entry('0.11.9'),{...entry('0.12.0'),assets:[]},
    {...entry('0.13.0'),prerelease:true},{...entry('1.0.0'),draft:true},entry('1.0.0-rc'),
    {...entry('2.0.0'),assets:entry('1.0.0').assets}];
  assert.equal(await latestWindows(mock(entries)),'0.11.10');
});

test('ignore incomplete uploads, unknown tags and unrelated assets',async()=>{
  const unfinished=entry('1.2.3');
  unfinished.assets[0].state='starter';
  await assert.rejects(latestWindows(mock([unfinished,entry('1.0.0/other'),entry('01.2.3')])));
});

test('failed requests do not imply that the installed version is current',async()=>{
  await assert.rejects(latestWindows(async()=>({ok:false,status:403})));
  await assert.rejects(latestWindows(async()=>{throw Error('offline')}));
  await assert.rejects(latestWindows(mock([])));
});
