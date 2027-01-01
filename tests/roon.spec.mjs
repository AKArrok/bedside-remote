import test from 'node:test';
import assert from 'node:assert/strict';
import { SleepTimers } from '../server/sleep.mjs';
import { Remote,capabilities,roonLogPath,portFromLog,dataDirectory } from '../server/roon.mjs';
import { mkdtempSync, mkdirSync, writeFileSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';

test('custom installation never borrows another installation’s port or log',t=>{
  const root=mkdtempSync(join(tmpdir(),'bedside-logs-'));
  t.after(()=>rmSync(root,{recursive:true,force:true,maxRetries:3}));
  const install=join(root,'音乐 软件');
  const env={LOCALAPPDATA:root,BEDSIDE_ROON_DIR:join(install,'Application')};
  const log=join(install,'Logs','Roon_log.txt');
  mkdirSync(join(root,'Roon','Logs'),{recursive:true});
  const line=port=>'[broker/distributed] HTTP server listening on port '+port+'\n';
  writeFileSync(roonLogPath({LOCALAPPDATA:root}),line(9123));
  assert.equal(portFromLog({LOCALAPPDATA:root}),9123);
  assert.equal(roonLogPath(env),log);
  assert.equal(portFromLog(env),9100);
  mkdirSync(join(install,'Logs'),{recursive:true});
  writeFileSync(log,line(9111)+line(9112));
  assert.equal(portFromLog(env),9112);
  assert.equal(roonLogPath(env),log);
  assert.equal(roonLogPath({...env,BEDSIDE_ROON_DIR:install}),log);
});

test('source profile stays in .local and packaged profile uses the explicit data directory',()=>{
  const root=join(tmpdir(),'中文 路径');
  assert.equal(dataDirectory(root,{}),join(root,'.local'));
  assert.equal(dataDirectory(root,{BEDSIDE_DATA_DIR:join(root,'data')}),join(root,'data'));
});

// Keep the transport in memory. No local player or saved credentials are used.
function fixture() {
  const remote = new Remote('.', 9100);
  const packets = [];
  remote.socket = {
    send(packet) { packets.push(packet.toString('utf8')); },
    close() { remote.status = 'offline'; }
  };
  return {remote, packets};
}

test('Roon 1.8 may register an extension with CONTINUE', async () => {
  const { remote } = fixture();
  const reply = remote.request('com.roonlabs.registry:1/register', {});
  remote.receive('MOO/1 CONTINUE Registered\nRequest-Id: 1\n\n{}');
  assert.equal((await reply).name, 'Registered');
  assert.equal(remote.pending.size, 0);
  remote.receive('MOO/1 REQUEST com.roonlabs.ping:1/ping\nRequest-Id: 33\n\n');
  remote.status = 'ready';
  remote.receive('MOO/1 CONTINUE Unregistered\nRequest-Id: 1\n\n');
  assert.equal(remote.status, 'offline');
});

test('only a supported, available action targets the selected zone', async () => {
  const { remote, packets } = fixture();
  remote.status = 'ready';
  remote.zones = [{zone_id:'desk',is_next_allowed:true},{zone_id:'耳机',is_next_allowed:true}];
  await assert.rejects(remote.control('desk','volume'),/invalid/);
  await assert.rejects(remote.control('missing','next'),/unavailable/);
  await assert.rejects(remote.control('desk','previous'),/unavailable/);
  assert.equal(packets.length,0);
  const result = remote.control('耳机','next');
  const [headers,body] = packets[0].split('\n\n');
  assert.match(headers,/transport:2\/control/);
  assert.equal(Number(headers.match(/Content-Length: (\d+)/)[1]),Buffer.byteLength(body));
  assert.deepEqual(JSON.parse(body),{zone_or_output_id:'耳机',control:'next'});
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  await result;
  assert.equal(packets.length,1);
});

test('a timeout never replays a command', async () => {
  const {remote,packets} = fixture();
  await assert.rejects(remote.request('com.roonlabs.transport:2/control',{},10),/timeout/);
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  assert.equal(remote.pending.size,0);
  assert.equal(packets.length,1);
});



function zoneFixture() {
  const {remote,packets}=fixture();
  const zone={zone_id:'z',is_seek_allowed:true,is_pause_allowed:true,state:'playing',
    now_playing:{length:93,three_line:{line1:'Short track'}},
    outputs:[{output_id:'headphones'}],settings:{shuffle:false,loop:'disabled'}};
  remote.status='ready';remote.zones=[zone];
  return {remote,zone,packets};
}

test('seek uses absolute seconds and rejects a changed song, unknown length or out of range',async()=>{
  const {remote,zone,packets}=zoneFixture();
  const {track}=capabilities(zone);
  for(const value of [-1,93,94,0.1,'10',null])await assert.rejects(remote.control('z','seek',value,track));
  await assert.rejects(remote.control('z','seek',40,'other'));
  zone.is_seek_allowed=false;
  await assert.rejects(remote.control('z','seek',40,track));
  zone.is_seek_allowed=true;
  const cmd=remote.control('z','seek',0,track);
  assert.equal(packets.length,1);
  assert.deepEqual(JSON.parse(packets[0].split('\n\n')[1]),{zone_or_output_id:'z',seconds:0,how:'absolute'});
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  await cmd;
  zone.now_playing.length=undefined;
  assert.equal(capabilities(zone).seekable,false);
});

test('Roon Radio and queue estimates require explicit zone support',async()=>{
  const {remote,zone,packets}=zoneFixture();
  assert.equal(capabilities(zone).radio,null);
  await assert.rejects(remote.control('z','radio',true));
  zone.settings.auto_radio=false;
  zone.queue_time_remaining=191.4;
  zone.queue_items_remaining=3;
  const caps=capabilities(zone);
  assert.equal(caps.radio,false);
  assert.equal(caps.queueSeconds,191);
  assert.equal(caps.queueCount,3);
  await assert.rejects(remote.control('z','radio','true'));
  assert.equal(packets.length,0);
  const request=remote.control('z','radio',true);
  assert.match(packets[0],/change_settings/);
  assert.deepEqual(JSON.parse(packets[0].split('\n\n')[1]),{zone_or_output_id:'z',auto_radio:true});
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  await request;
  zone.queue_time_remaining=-1;
  zone.queue_items_remaining=null;
  assert.equal(capabilities(zone).queueSeconds,null);
  assert.equal(capabilities(zone).queueCount,null);
});

test('settings forward only one validated property at a time',async()=>{
  const {remote,packets}=zoneFixture();
  for(const [a,v] of [['loop','loop_one'],['loop','disabled'],['loop','loop'],['shuffle',true],['shuffle',false]]){
    const cmd=remote.control('z',a,v);
    assert.match(packets.at(-1),/change_settings/);
    assert.deepEqual(JSON.parse(packets.at(-1).split('\n\n')[1]),{zone_or_output_id:'z',[a]:v});
    remote.receive('MOO/1 COMPLETE Success\nRequest-Id: '+packets.length+'\n\n');
    await cmd;
  }
  await assert.rejects(remote.control('z','loop','next'));
  await assert.rejects(remote.control('z','shuffle','false'));
  await assert.rejects(remote.control('z','auto_radio',true));
  assert.equal(packets.length,5);
});

test('queue reads share one subscription, strip unused fields and unsubscribe',async()=>{
  const {remote,packets}=zoneFixture();
  const q=remote.queue('z');
  assert.equal(q,remote.queue('z'));
  remote.receive('MOO/1 CONTINUE Subscribed\nRequest-Id: 1\n\n'+JSON.stringify({
    items:[{queue_item_id:17,length:40,two_line:{line1:'A',line2:'B'},image_key:'private'}]
  }));
  assert.deepEqual(await q,[{id:17,length:40,title:'A',artist:'B'}]);
  assert.match(packets[1],/unsubscribe_queue/);
  assert.deepEqual(JSON.parse(packets[1].split('\n\n')[1]),{subscription_key:1});
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 2\n\n');
  assert.equal(remote.queues.size,0);
  assert.equal(remote.pending.size,0);
});

test('a stale queue entry cannot start playback',async()=>{
  const {remote,packets}=zoneFixture();
  remote.queue=async()=>[{id:42}];
  await assert.rejects(remote.control('z','playFrom',41));
  await assert.rejects(remote.control('z','playFrom','42'));
  assert.equal(packets.length,0);
  const result=remote.control('z','playFrom',42);
  await Promise.resolve();
  assert.match(packets[0],/play_from_here/);
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  await result;
});

test('1.8 queue timeout is only confirmed by matching the playing head, no replay',async()=>{
  for(const [state,head,ok] of [['playing',42,true],['paused',42,false],['playing',7,false]]){
    const {remote,zone}=zoneFixture();
    remote.version='1.8 (build 795) stable';
    let reads=0,writes=0;
    remote.queue=async()=>++reads===1?[{id:7},{id:42}]:[{id:head}];
    remote.refresh=async()=>{zone.state=state};
    remote.request=async()=>{writes++;throw Error('timeout')};
    const action=remote.control('z','playFrom',42);
    if(ok)await action;else await assert.rejects(action);
    assert.equal(writes,1);
  }
});

test('sleep timer pauses once on the PC, and never bypasses pause availability',async()=>{
  const {remote,zone}=zoneFixture();
  const timers=new SleepTimers(),calls=[];
  remote.control=async(...args)=>calls.push(args);
  for(const value of [-1,1.25,721,'15',null,NaN,Infinity])assert.throws(()=>timers.set(zone,value));
  for(const minutes of [1,20,87,719,720]){
    timers.set(zone,minutes,0);
    assert.equal(timers.remaining(zone,0),minutes*60);
  }
  timers.set(zone,15,0);
  await timers.check(remote,899000);
  assert.equal(timers.remaining(zone,899000),1);
  assert.equal(calls.length,0);
  await timers.check(remote,901000);
  await timers.check(remote,902000);
  assert.deepEqual(calls,[['z','pause']]);
  assert.equal(timers.remaining(zone,902000),0);
});

test('cancel, power resume, disconnect, changed device and paused zones never send playback commands',async()=>{
  for(const scenario of ['cancel','late','missing','offline','regroup','paused','blocked']){
    const {remote,zone}=zoneFixture();
    const timers=new SleepTimers(),calls=[];
    remote.control=async(...args)=>calls.push(args);
    timers.set(zone,15,0);
    if(scenario==='cancel')timers.set(zone,0);
    if(scenario==='missing')remote.zones=[];
    if(scenario==='offline')remote.status='offline';
    if(scenario==='regroup')zone.outputs[0].output_id='speaker';
    if(scenario==='paused')zone.state='paused';
    if(scenario==='blocked')zone.is_pause_allowed=false;
    await timers.check(remote,scenario==='late'?940000:900100);
    assert.equal(timers.entries.size,0,scenario);
    assert.equal(calls.length,0,scenario);
  }
});

test('only the next queued cover is eligible for preloading and expires on track change',async()=>{
  const {remote,zone}=zoneFixture();
  remote.request=async route=>route.endsWith('get_zones')?
    {name:'Success',body:{zones:[zone]}}:
    {name:'Subscribed',body:{items:[{}, {image_key:'next'}, {image_key:'later'}]}};
  await remote.queue('z');
  assert.equal(remote.nextArt.get('z').art,'next');
  zone.now_playing.length++;
  await remote.refresh();
  assert.equal(remote.nextArt.size,0);
});
