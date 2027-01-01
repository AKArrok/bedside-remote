import { createServer } from 'node:http';
import { createServer as createSocketServer } from 'node:net';
import { once } from 'node:events';
import { networkInterfaces } from 'node:os';
import { randomBytes,randomInt } from 'node:crypto';
import { readFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname,join } from 'node:path';
import { createRequire } from 'node:module';
import { setTimeout as sleep } from 'node:timers/promises';
import { Remote,actions,portFromLog,trackText,capabilities,dataDirectory } from './server/roon.mjs';
import { SleepTimers,durations,maxMinutes,maxTracks,canCount } from './server/sleep.mjs';
import { readSignal } from './server/signal.mjs';
import { resolveLyrics } from './server/lyrics.mjs';
import { Library } from './server/library.mjs';
import { Devices } from './server/devices.mjs';
import { Collection } from './server/collection.mjs';
import { RoonDisplay } from './server/display.mjs';

const root=dirname(fileURLToPath(import.meta.url));
const directory=dataDirectory(root);
const emulator=process.argv[2]==='--emulator';
const profile=emulator?join(directory,'emulator'):directory;
if(emulator)mkdirSync(profile,{recursive:true});
const devices=new Devices(profile);
if(process.argv[2]==='--forget-devices'){devices.forget();console.log('Trusted devices cleared.');process.exit(0)}
const remote=new Remote(directory);
const display=new RoonDisplay(profile);
let library,appLibrary,collection;
function startLibrary(){
  if(!library||library.client.status==='offline'){
    const client=new Remote(directory,remote.port,remote.core);
    library=new Library(client);
    appLibrary=new Library(client);
    client.connect().then(()=>console.log('Library ready')).catch(()=>{
      client.socket?.close();
      client.status='offline';
    });
  }
  return {status:library.client.status};
}
const timers=new SleepTimers();
const commands=[...actions,'seek','shuffle','loop','radio','playFrom','sleep','sleepTracks'];
const token=randomBytes(24).toString('base64url');
const host=emulator?'127.0.0.1':process.argv[2] || '127.0.0.1';
const wifi=Object.entries(networkInterfaces()).flatMap(([nic,ips])=>
  ips.filter(ip=>ip.family==='IPv4'&&!ip.internal&&/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(ip.address))
  .map(ip=>({nic,ip:ip.address}))).sort((a,b)=>Number(/wlan|wi-fi|无线/i.test(b.nic))-Number(/wlan|wi-fi|无线/i.test(a.nic)));
if(host==='--list') {
  wifi.forEach(({nic,ip},i)=>console.log('  '+(i+1)+'   '+nic+'   '+ip));
  process.exit(0);
}
const managed=process.argv[3]==='--managed';
const bind=managed?wifi.find(n=>n.ip===host)?.ip:host==='127.0.0.1'?host:wifi[Number(host)-1]?.ip;
if(!bind){console.error('Choose a local network number.');process.exit(1)}
const base='http://'+(emulator?'10.0.2.2':bind)+':17895';
const panel=managed||process.argv.includes('--panel')||process.argv.includes('--bluetooth');
const phone=process.argv[4];
if(managed){
  if(!phone)process.exit(1);
  // The panel owns the write end. A crashed panel also closes the listener.
  process.stdin.on('end',()=>process.exit(0));
  process.stdin.resume();
}
const pin=String(randomInt(100000,1000000));
let attempts=[];
let paired=false;
function snapshot(){
  const zones=remote.zones.map(z=>({
    id:z.zone_id, name:z.display_name, state:z.state,
    favorite:collection&&!collection.unavailable?collection.favorite(z):null,
    ...trackText(z.now_playing),
    album:z.now_playing?.three_line?.line3||'',art:z.now_playing?.image_key||'',
    length:z.now_playing?.length,position:z.now_playing?.seek_position,
    actions:actions.filter(a=>z['is_'+a+'_allowed']),
    ...capabilities(z),sleep:timers.remaining(z),sleepTracks:timers.count(z),canCount:canCount(z)
  }));
  return {status:remote.status,version:remote.version,zones,
    sampleAgeMs:remote.zonesAt==null?0:Math.round(performance.now()-remote.zonesAt),durations,maxMinutes,maxTracks,api:7,
    library:library?.client.status||'idle'};
}
let busy=false, last=0, lastTimer=0;
const server=createServer(async(req,res)=>{
  res.setHeader('Cache-Control','no-store');
  res.setHeader('Referrer-Policy','no-referrer');
  res.setHeader('Content-Security-Policy',"default-src 'none'; connect-src 'self'; img-src blob:; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'");
  const json=(code,data={})=>{res.writeHead(code,{'Content-Type':'application/json'});res.end(JSON.stringify(data))};
  if(req.headers.host!==base.slice(7))return json(403);
  if(phone&&![phone,bind].includes(req.socket.remoteAddress))return json(403);
  if(req.url==='/'&&req.method==='GET'){
    res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});return res.end(readFileSync(join(root,'web/remote.html')));
  }
  if(req.url==='/pair'&&req.method==='POST'&&req.headers.origin===base){
    attempts=attempts.filter(t=>Date.now()-t<60000);
    if(attempts.length>=5)return json(429);
    attempts.push(Date.now());
    if(req.headers['x-pair-code']!==pin)return json(401);
    const remembered=devices.remember(req.headers['x-bedside-key']);
    return json(200,{token,remembered});
  }
  if(req.method==='POST'&&req.headers.origin===base&&['/challenge','/resume'].includes(req.url)){
    const id=req.headers['x-bedside-id'];
    try{
      if(req.url==='/challenge'){
        const nonce=devices.challenge(id);
        return nonce?json(200,{nonce}):json(401);
      }
      return devices.accept(id,req.headers['x-bedside-signature'])?json(200,{token}):json(401);
    }catch{return json(503)}
  }
  if(req.headers.authorization!=='Bearer '+token)return json(401);
  const browser=req.headers['x-bedside-client']==='android'?appLibrary:library;
  if(req.method==='GET'&&req.url==='/collection'){
    if(remote.status!=='ready'||!collection||collection.unavailable)return json(503);
    return json(200,collection.list());
  }
  const zoneRoute=req.method==='GET'&&req.url.match(/^\/(signal|queue)\/(.*)$/);
  if(zoneRoute){
    const [,route,key]=zoneRoute;
    const zone=remote.zones.find(z=>key===encodeURIComponent(z.zone_id));
    if(!zone||remote.status!=='ready')return json(404);
    if(route==='signal')return json(200,{path:readSignal(remote.zones,zone.zone_id)});
    try{return json(200,{items:await remote.queue(zone.zone_id)})}
    catch{return json(502)}
  }
  const thumb=req.url.match(/^\/thumb\/([a-zA-Z0-9_-]{16})\/(\d{1,7})$/);
  if(req.method==='GET'&&(thumb||req.url.startsWith('/art/'))){
    const key=thumb?(browser?.client.status==='ready'&&browser.thumbnail(thumb[1],Number(thumb[2]))):
      remote.zones.map(z=>z.now_playing?.image_key).concat(browser?.client.status==='ready'?browser.page?.image:null)
      .find(k=>k&&req.url==='/art/'+encodeURIComponent(k));
    if(!key||remote.status!=='ready')return json(404);
    try{
      const size=thumb?144:req.headers['x-bedside-transport']==='bluetooth'?480:800;
      const url='http://127.0.0.1:'+remote.port+'/api/image/'+encodeURIComponent(key)+'?scale=fit&width='+size+'&height='+size+'&format=image/jpeg';
      const image=await fetch(url,{redirect:'error',signal:AbortSignal.timeout(4500)});
      const type=image.headers.get('content-type')?.split(';')[0];
      if(!image.ok||!['image/jpeg','image/png'].includes(type))return json(404);
      const bytes=Buffer.from(await image.arrayBuffer());
      res.writeHead(200,{'Content-Type':type,'X-Content-Type-Options':'nosniff'});
      return res.end(bytes);
    }catch{return json(502)}
  }
  if(req.method==='GET'&&req.url==='/state'){
    if(!paired&&(req.socket.remoteAddress!==bind||req.headers['x-bedside-transport']==='bluetooth')){paired=true;console.log('Mobile connected')}
    const state=snapshot();
    if(state.status==='ready'&&state.zones.some(z=>z.track)){
      display.watch(remote.port);
      for(const z of state.zones)z.waveform=display.get(z);
    }
    return json(200,state);
  }
  if(req.method!=='POST'||!['/command','/library','/collection','/lyrics'].includes(req.url)||req.headers.origin!==base)return json(403);
  if(remote.status!=='ready')return json(503);
  const parts=[];
  let size=0;
  try{
    for await(const chunk of req){size+=chunk.length;if(size>800)return json(413);parts.push(chunk)}
    const input=JSON.parse(Buffer.concat(parts).toString('utf8'));
    const {id,action,value,track,op}=input;
    if(remote.status!=='ready'||!remote.zones.some(z=>z.zone_id===id))return json(400);
    if(req.url==='/lyrics'){
      const z=snapshot().zones.find(z=>z.id===id);
      if(!track||z?.track!==track)return json(409);
      const {title,artist,album,length}=z;
      try{
        const zone=z.outputs.length===1 && remote.zones.flatMap(item=>item.outputs||[])
          .filter(output=>output.display_name===z.outputs[0]).length===1 ? z.outputs[0] : '';
        const lyrics=display.lyrics(z)??await resolveLyrics({title,artist,album,length,zone},input.online===true);
        if(!remote.zones.some(item=>item.zone_id===id&&capabilities(item).track===track))return json(409);
        return json(200,{track,...lyrics});
      }catch{return json(502)}
    }
    if(req.url==='/collection'){
      try{
        collection.update(remote.zone(id),input);
        return json(200,{ok:true});
      }catch{return json(409)}
    }
    if(req.url==='/library'){
      if(op==='connect')return json(200,startLibrary());
      if(browser?.client.status!=='ready'||browser.client!==library?.client)return json(503);
      if(browser.busy)return json(429);
      if(op!=='enqueue'){
        try{return json(200,await browser.run(input))}
        catch{return json(409)}
      }
    }else if(!commands.includes(action))return json(400);
    const timerRequest=req.url==='/command'&&['sleep','sleepTracks'].includes(action);
    if(busy||Date.now()-(timerRequest?lastTimer:last)<450)return json(429);
    busy=true;
    if(timerRequest)lastTimer=Date.now();
    else last=Date.now();
    try{
      if(req.url==='/library')return json(200,await browser.run(input));
      if(action==='sleep')timers.set(remote.zone(id),value);
      else if(action==='sleepTracks'){
        await remote.refresh();
        timers.setTracks(remote.zone(id),value,track);
      }
      else {
        if(action==='seek')await remote.refresh();
        await remote.control(id,action,value,track);
        if(action==='play')timers.resumed(id);
        if(['seek','previous','next','playFrom'].includes(action))timers.cancelTracks(id);
        await remote.refresh().catch(()=>{});
      }
      return json(200,{ok:true});
    }
    catch{return json(409)}finally{busy=false}
  }catch{return json(400)}
});
// Roon unregisters the first controller when a second transport registers.
function listenError(e){
  console.error(e.code==='EADDRINUSE'?'Bedside port 17895 in use. Close the other Bedside window first.':e.code);
  process.exit(e.code==='EADDRINUSE'?98:1);
}
if(bind!=='127.0.0.1'){
  const guard=createSocketServer(socket=>socket.destroy());
  guard.on('error',listenError);
  await once(guard.listen(17895,'127.0.0.1'),'listening');
}
server.on('error',listenError);
server.listen(17895,bind,()=>{
  const link=base+'/#'+token;
  if(process.argv.includes('--bluetooth')){
    if(bind!=='127.0.0.1'){console.error('Bluetooth requires loopback');process.exit(1)}
    console.log('PANEL '+JSON.stringify({pin}));
    return;
  }
  if(!panel)console.log('Bedside Remote  |  Ctrl+C to stop\n'+link+'\nPIN '+pin);
  try {
    const require=createRequire(import.meta.url);
    const lib=join(dirname(process.execPath),'node_modules/npm/node_modules/qrcode-terminal');
    if(panel){
      const QR=require(join(lib,'vendor/QRCode'));
      const qr=new QR(-1,require(join(lib,'vendor/QRCode/QRErrorCorrectLevel')).M);
      qr.addData(link);qr.make();
      console.log('PANEL '+JSON.stringify({base,pin,matrix:qr.modules}));
    }else require(lib).generate(link,{small:true});
  }catch{if(panel)console.log('PANEL '+JSON.stringify({base,pin,matrix:[]}))}
});
await once(server,'listening');
for(;;){
  try{
    remote.port=portFromLog();
    await remote.connect();
    collection=new Collection(profile,remote.core);
    console.log('Ready. Zones:',remote.zones.length);
    while(remote.status==='ready'){
      await sleep(timers.interval());
      if(!busy&&remote.status==='ready'){
        await remote.refresh();
        try{collection.observe(remote.zones)}catch{collection.unavailable=true}
        if(!busy&&timers.entries.size){
          busy=true;
          try{await timers.check(remote)}finally{busy=false}
        }
      }
    }
  }catch(e){
    console.log('Waiting for Roon:',e.message);
    remote.socket?.close();
  }
  library?.client.socket?.close();library=undefined;appLibrary=undefined;collection=undefined;
  display.close();
  remote.status='offline';remote.zones=[];timers.entries.clear();
  await sleep(4000);
}
