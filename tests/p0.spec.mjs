import test from 'node:test';
import assert from 'node:assert/strict';
import {trackKey} from '../server/roon.mjs';
import {SleepTimers,canCount} from '../server/sleep.mjs';
import {latestPath} from '../server/signal.mjs';

const record=[
 '01/02 21:30:44 Info: ',
 '--[ SignalPath ]---------------------------',
 'SignalPath Quality = Enhanced',
 'Elements:',
 '    Source Format=Dsf 2822400/1/2 BitRate=2756 Quality=Lossless',
 '    DsdToPcm FromSampleRate=2822400 ToSampleRate=352800 Quality=HighQuality',
 '    HeadroomGain GainDb=-3 Quality=Enhanced',
 '    UnknownStage Secret=private',
 '    Raat Device=Test USB',
 '    Output OutputType=Local_SharedMode_Wasapi Quality=HighQuality SubType= Model=private',
 '-----------------------------------------'
].join('\r\n');
function fixture(count=1){
  const zone={zone_id:'z',state:'playing',outputs:[{output_id:'out',display_name:'Test USB'}],
    is_pause_allowed:true,now_playing:{one_line:{line1:'Sample'},length:80,seek_position:79}};
  const calls=[],remote={zones:[zone],status:'ready',control:async(...args)=>calls.push(args)};
  const timers=new SleepTimers();
  timers.setTracks(zone,count,trackKey(zone),0);
  return {timers,remote,calls,zone,n:zone.now_playing};
}

test('device log extracts DSD, conversion and gain, not raw metadata',()=>{
  const {remote}=fixture();
  const p=latestPath(record,remote.zones,'z');
  assert.equal(p.format,'DSF');
  assert.equal(p.rate,'DSD64');
  assert.equal(p.bits,1);
  assert.equal(p.at,'01/02 21:30:44');
  assert.equal(p.stages[0].detail,'2822.4 kHz → 352.8 kHz');
  assert.equal(p.stages[1].detail,'-3 dB');
  assert.equal(p.stages.at(-1).detail,'WASAPI 共享');
  assert.doesNotMatch(JSON.stringify(p),/private|Test USB|Secret/);
});

test('latest device match wins and unknown, grouped or ambiguous outputs are hidden',()=>{
  const {remote,zone}=fixture();
  const pcm=record.replace('Dsf 2822400/1','Flac 44100/16');
  const logs=[record,pcm,record.replace('Test USB','Other')].join('\n');
  assert.equal(latestPath(logs,remote.zones,'z').rate,'44.1 kHz');
  assert.equal(latestPath(record.slice(0,-45),remote.zones,'z'),null);
  assert.equal(latestPath(record.replace('Dsf','Other'),remote.zones,'z'),null);
  assert.equal(latestPath(record,remote.zones,'x'),null);
  assert.equal(latestPath(record,[zone,zone],'z'),null);
  zone.outputs.push({display_name:'Other'});
  assert.equal(latestPath(record,remote.zones,'z'),null);
});

test('end-of-track pauses only once, even after loading and missing position',async()=>{
  const {timers,zone,n,remote,calls}=fixture();
  assert.equal(timers.interval(),300);
  zone.state='loading';await timers.check(remote,300);
  zone.state='playing';n.one_line.line1='Second';delete n.seek_position;
  await timers.check(remote,600);
  assert.equal(calls.length,0);
  n.seek_position=0;await timers.check(remote,900);await timers.check(remote,1200);
  assert.deepEqual(calls,[['z','pause']]);
  assert.equal(timers.count(zone),0);
});

test('includes current song and recognizes repeat-one across consecutive boundaries',async()=>{
  const {timers,zone,n,remote,calls}=fixture(2);
  n.seek_position=0;await timers.check(remote,1000);
  assert.equal(timers.count(zone),1);
  assert.equal(timers.interval(),1200);
  assert.equal(calls.length,0);
  for(let i=1;i<80;i++){
    n.seek_position=i;await timers.check(remote,1000+i*1000);
  }
  n.one_line.line1='Third';n.seek_position=0;
  await timers.check(remote,81000);
  assert.deepEqual(calls,[['z','pause']]);
});

test('1.8 may advance immediately when Play resumes inside the final crossfade',async()=>{
  for(const [left,resume,expected] of [[4,true,1],[4,false,0],[14,true,0]]){
    const {timers,zone,n,remote,calls}=fixture();
    n.seek_position=n.length-left;
    zone.state='paused';
    timers.setTracks(zone,1,trackKey(zone),0);
    if(resume)timers.resumed('z',1000);
    zone.state='playing';n.one_line.line1='Other';n.seek_position=0;
    await timers.check(remote,1300);
    assert.equal(calls.length,expected);
  }
});

test('Build 795 can switch from 170/177 to 1/287 before the nominal end',async()=>{
  for(const [position,gap,next,expected] of [[170,1398,1,1],[170,300,0,1],[169,300,0,0],[170,300,8,0]]){
    const {timers,zone,n,remote,calls}=fixture();
    Object.assign(n,{length:177,seek_position:position});
    timers.setTracks(zone,1,trackKey(zone),0);
    n.one_line.line1='Second';
    Object.assign(n,{length:287,seek_position:next});
    await timers.check(remote,gap);
    await timers.check(remote,gap+300);
    assert.deepEqual(calls,expected?[['z','pause']]:[],JSON.stringify({position,gap,next}));
    assert.equal(timers.count(zone),0);
  }
});

test('cancel or replace a timer and reject stale tracks, invalid counts and live streams',()=>{
  const {timers,zone,n}=fixture();
  for(const count of [0,100,2.5,-1,'2',null])assert.throws(()=>timers.setTracks(zone,count,trackKey(zone)));
  assert.throws(()=>timers.setTracks(zone,1,'stale'));
  timers.set(zone,10,0);timers.cancelTracks('z');
  assert.equal(timers.count(zone),0);
  assert.equal(timers.remaining(zone,0),600);
  timers.setTracks(zone,99,trackKey(zone));
  assert.equal(timers.remaining(zone),0);
  timers.set(zone,0);
  assert.equal(timers.count(zone),0);
  delete n.length;
  assert.equal(canCount(zone),false);
  assert.throws(()=>timers.setTracks(zone,1,trackKey(zone)));
});

test('discontinuities and missing permission never pause another track or device',async()=>{
  for(const reason of ['jump','offline','resume','zone','regroup','blocked','stopped','paused','manual','missing']){
    const {timers,zone,n,remote,calls}=fixture();
    if(reason==='jump'){n.seek_position=21;await timers.check(remote,1000)}
    if(reason==='offline')remote.status='offline';
    if(reason==='zone')remote.zones=[];
    if(reason==='regroup')zone.outputs[0].output_id='other';
    if(reason==='blocked')zone.is_pause_allowed=false;
    if(reason==='stopped'||reason==='paused')zone.state=reason;
    if(reason==='manual')timers.cancelTracks('z');
    n.one_line.line1='Changed';n.seek_position=0;
    if(reason==='missing')delete n.seek_position;
    await timers.check(remote,reason==='resume'||reason==='missing'?12000:2000);
    assert.equal(calls.length,0,reason);
    assert.equal(timers.count(zone),0,reason);
  }
});
