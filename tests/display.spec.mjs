import test from 'node:test';
import assert from 'node:assert/strict';
import {DisplayZones,peaks,RoonDisplay} from '../server/display.mjs';
import {trackKey} from '../server/roon.mjs';

const song=(zone_id,line1)=>({zone_id,now_playing:{length:240,three_line:{line1}}});
const current=z=>({id:z.zone_id,track:trackKey(z),seekable:true});
const packet=(kind,body)=>'MOO/1 CONTINUE '+kind+'\nRequest-Id: 4\n\n'+JSON.stringify(body);
const values=Array(2000).fill(.5);
const frame=(zone_id,waveform=values)=>packet('WaveformChanged',{zone_id,waveform});

test('Display preserves timing and transients in 160 bins and ignores bad data',()=>{
  const samples=Array(2000).fill(0);
  samples[0]=.5;samples[999]=.25;samples[1999]=1.1;
  const points=Buffer.from(peaks(samples),'hex');
  assert.equal(points.length,160);
  assert.deepEqual([points[0],points[79],points[80],points[159]],[128,64,0,255]);
  for(const invalid of [null,{},'foo',[],[-1,...values],[NaN,...values]])assert.equal(peaks(invalid),undefined);
});

test('Only the matching zone and track can use a Display waveform, even when polling is behind',()=>{
  const d=new DisplayZones(),a=song('a','A'),b=song('b','B'),next=song('a','C');
  d.receive(frame('a'));
  d.receive(packet('Subscribed',{zones:[a,b]}));
  assert.equal(d.get(current(a)),undefined);
  d.receive(frame('a'));
  assert.equal(d.get(current(a)),peaks(values));
  assert.equal(d.get({...current(a),seekable:false}),undefined);
  assert.equal(d.get(current(b)),undefined);
  assert.equal(d.get(current(next)),undefined);
  d.receive(packet('Changed',{zones_changed:[{...a,state:'paused'}]}));
  assert.equal(d.get(current(a)),peaks(values));
  d.receive(packet('Changed',{zones_changed:[next]}));
  assert.equal(d.get(current(next)),undefined);
  d.receive(frame('a'));
  assert.equal(d.get(current(a)),undefined);
  assert.equal(d.get(current(next)),peaks(values));
  d.receive(frame('a',null));
  assert.equal(d.get(current(next)),undefined);
});

test('Display reset, removal and shutdown clear cached data',()=>{
  const d=new RoonDisplay('.'),a=song('a','A');
  d.receive(packet('Subscribed',{zones:[a]}));
  d.receive(frame('a'));
  d.receive(packet('Changed',{zones_removed:['a']}));
  assert.equal(d.get(current(a)),undefined);
  d.receive(packet('Changed',{zones_added:[a]}));
  d.receive(frame('a'));
  d.receive(packet('Subscribed',{zones:[a]}));
  assert.equal(d.get(current(a)),undefined);
  d.receive(frame('a'));
  d.close();
  assert.equal(d.get(current(a)),undefined);
});

test('Display lyrics follow zone and track, clear on missing data and stay separate from waveforms',()=>{
  const d=new DisplayZones(),a=song('a','A'),b=song('b','B');
  const send=lrc=>d.receive(packet('LyricsChanged',{zone_id:'a',lrc}));
  d.receive(packet('Subscribed',{zones:[a,b]}));
  send('[00:03.50]test');
  const z=current(a);
  assert.deepEqual(d.lyrics(z),{source:'roon',synced:true,lines:[{at:3500,text:'test'}],instrumental:false});
  assert.equal(d.lyrics(current(b)),undefined);
  assert.equal(d.get(z),undefined);
  send(null);
  assert.equal(d.lyrics(z),undefined);
  send('plain');
  assert.equal(d.lyrics(z).synced,false);
  d.receive(packet('Changed',{zones_changed:[song('a','C')]}));
  assert.equal(d.lyrics(z),undefined);
  assert.equal(d.lyrics(current(song('a','C'))),undefined);
});

test('equal peaks do not flatten different sustained levels',()=>{
  const samples=Array.from({length:1920},(_,i)=>i%12<2?.94:i<960?.45:.8);
  const bars=Buffer.from(peaks(samples),'hex');
  assert.ok(bars[80]-bars[79]>60);
  assert.equal(new Set(Buffer.from(peaks(values),'hex')).size,1);
});
