import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { basename, dirname, join } from 'node:path';
import { createHash } from 'node:crypto';

const registry = 'com.roonlabs.registry:1/';
const transport = 'com.roonlabs.transport:2/';
const ping = 'com.roonlabs.ping:1';
const extension = {
  extension_id: 'local.bedside.remote', display_name: 'Bedside Remote',
  display_version: '0.6.0', publisher: 'Bedside', email: 'local@bedside.invalid',
  required_services: [transport.slice(0,-1)], optional_services: [], provided_services: [ping]
};
export const browseService = 'com.roonlabs.browse:1';
const libraryExtension = {
  ...extension, extension_id:'local.bedside.library', display_name:'Bedside Library',
  required_services:[browseService]
};
export const actions = ['previous', 'play', 'pause', 'next'];
export const loops = ['disabled','loop','loop_one'];
export function trackText(item){
  return {
    title:item?.three_line?.line1||item?.two_line?.line1||item?.one_line?.line1||'',
    artist:item?.three_line?.line2||item?.two_line?.line2||''
  };
}
export function trackKey(z) {
  const now=z.now_playing;
  if(!now)return '';
  return createHash('sha256').update(JSON.stringify([z.zone_id,now.three_line||now.two_line||now.one_line,
    now.length,now.image_key])).digest('hex').slice(0,24);
}
export function capabilities(z) {
  const n=z.now_playing;
  return {
    track:trackKey(z),
    outputs:(z.outputs||[]).map(o=>o.display_name).filter(Boolean),
    seekable:!!z.is_seek_allowed&&Number.isFinite(n?.length)&&n.length>0,
    radio:typeof z.settings?.auto_radio==='boolean'?z.settings.auto_radio:null,
    queueSeconds:Number.isFinite(z.queue_time_remaining)&&z.queue_time_remaining>=0?Math.floor(z.queue_time_remaining):null,
    queueCount:Number.isSafeInteger(z.queue_items_remaining)&&z.queue_items_remaining>=0?z.queue_items_remaining:null,
    loop:loops.includes(z.settings?.loop)?z.settings.loop:null,
    shuffle:typeof z.settings?.shuffle==='boolean'?z.settings.shuffle:null
  };
}
export function dataDirectory(root,env=process.env) {
  return env.BEDSIDE_DATA_DIR || join(root,'.local');
}
export function roonLogPath(env=process.env) {
  const app=env.BEDSIDE_ROON_DIR;
  if(app){
    const root=basename(app).toLowerCase()==='application'?dirname(app):app;
    return join(root,'Logs','Roon_log.txt');
  }
  return join(env.LOCALAPPDATA,'Roon','Logs','Roon_log.txt');
}
export function portFromLog(env=process.env) {
  try {
    const log = readFileSync(roonLogPath(env),'utf8');
    return Number([...log.matchAll(/\[broker\/distributed\] HTTP server listening on port (\d+)/g)].at(-1)?.[1]) || 9100;
  } catch { return 9100; }
}
function packet(line, id, body) {
  const data = body ? JSON.stringify(body) : '';
  const header = data ? 'Content-Length: '+Buffer.byteLength(data)+'\nContent-Type: application/json\n' : '';
  return Buffer.from('MOO/1 '+line+'\nRequest-Id: '+id+'\n'+header+'\n'+data);
}
export class Remote {
  constructor(directory, port=portFromLog(), libraryCore='') {
    this.port = port;
    this.libraryCore=libraryCore;
    this.file = join(directory,libraryCore?'bedside-library.json':'bedside.json');
    mkdirSync(directory,{recursive:true});
    this.status = 'offline';
    this.zones = [];
    this.pending = new Map();
    this.queues = new Map();
    this.nextArt = new Map();
    this.sequence = 0;
    this.version = '';
  }
  request(route, body, timeout=6000, acceptContinue='') {
    return new Promise((resolve,reject)=>{
      const id = String(++this.sequence);
      const timer = setTimeout(()=>{this.pending.delete(id); reject(Error('timeout'))},timeout);
      const done = (result)=>{clearTimeout(timer);this.pending.delete(id);resolve(result)};
      const fail = ()=>{clearTimeout(timer);this.pending.delete(id);reject(Error('offline'))};
      this.pending.set(id,{done,fail,acceptContinue});
      try {this.socket.send(packet('REQUEST '+route,id,body))} catch {fail()}
    });
  }
  receive(data) {
    const raw=Buffer.from(data).toString('utf8');
    const end=raw.indexOf('\n\n');
    if(end<0) return;
    const headers=raw.slice(0,end);
    const [,verb,name]=headers.match(/^MOO\/1 (\w+) ([^\n]+)/)||[];
    const id=headers.match(/Request-Id: *(\d+)/)?.[1];
    if(!id) return;
    if(verb==='REQUEST') {
      this.socket.send(packet(name===ping+'/ping'?'COMPLETE Success':'COMPLETE InvalidRequest',id));
    } else if(name==='Unregistered') {
      this.socket.close();
    } else if(verb==='COMPLETE'||(verb==='CONTINUE'&&(name==='Registered'||this.pending.get(id)?.acceptContinue===name))) {
      const body=raw.slice(end+2);
      this.pending.get(id)?.done({name, body:body?JSON.parse(body):{}});
    }
  }
  async connect() {
    this.status='connecting';
    const ws=this.socket=new WebSocket('ws://127.0.0.1:'+this.port+'/api');
    ws.binaryType='arraybuffer';
    ws.onmessage=e=>{if(ws!==this.socket)return;try{this.receive(e.data)}catch{ws.close()}};
    ws.onclose=()=>{
      if(ws!==this.socket)return;
      for(const entry of this.pending.values()) entry.fail();
      this.status='offline';this.zones=[];this.queues.clear();this.nextArt.clear();
    };
    await new Promise((resolve,reject)=>{
      const timer=setTimeout(()=>{ws.close();reject(Error('timeout'))},5000);
      ws.onopen=()=>{clearTimeout(timer);resolve()};
      ws.onerror=()=>{clearTimeout(timer);reject(Error('offline'))};
    });
    const info=await this.request(registry+'info');
    if(info.name!=='Success'||!info.body.core_id) throw Error('unknown core');
    this.core=info.body.core_id;
    if(this.libraryCore&&this.libraryCore!==this.core)throw Error('different core');
    this.version=info.body.display_version;
    console.log('Core',this.version,'port',this.port);
    const auth={...(this.libraryCore?libraryExtension:extension)};
    try {
      const stored=JSON.parse(readFileSync(this.file,'utf8'));
      if(stored.core===info.body.core_id) auth.token=stored.token;
    }catch{}
    this.status='authorizing';
    if(!auth.token)console.log('Roon > Settings > Extensions > '+auth.display_name+' > Enable');
    const reply=await this.request(registry+'register',auth,600000);
    if(reply.name!=='Registered') throw Error('register: '+reply.name);
    if(reply.body.token && reply.body.token!==auth.token)
      writeFileSync(this.file, JSON.stringify({core:info.body.core_id,token:reply.body.token}),{mode:0o600});
    if(!this.libraryCore)await this.refresh();
    this.status='ready';
  }
  async refresh() {
    const r=await this.request(transport+'get_zones');
    if(r.name!=='Success'||!Array.isArray(r.body.zones)) throw Error('zones: '+r.name);
    this.zones=r.body.zones;
    for(const [id,next] of this.nextArt){
      const z=this.zones.find(z=>z.zone_id===id);
      if(!z||trackKey(z)!==next.track)this.nextArt.delete(id);
    }
    this.zonesAt=performance.now();
  }
  zone(id) {
    const zone=this.zones.find(z=>z.zone_id===id);
    if(this.status!=='ready'||!zone)throw Error('unavailable');
    return zone;
  }
  // One snapshot per distinct request. Always release the Roon stream after the initial response.
  queue(id) {
    this.zone(id);
    if(!this.queues.has(id)){
      const pending=this.readQueue(id).finally(()=>{
        if(this.queues.get(id)===pending)this.queues.delete(id);
      });
      this.queues.set(id,pending);
    }
    return this.queues.get(id);
  }
  async readQueue(id) {
    const socket=this.socket;
    const track=trackKey(this.zone(id));
    const subscription_key=this.sequence+1;
    try {
      const reply=await this.request(transport+'subscribe_queue',{
        zone_or_output_id:id,max_item_count:100,subscription_key
      },3500,'Subscribed');
      if(reply.name!=='Subscribed'||!Array.isArray(reply.body.items))throw Error('queue unavailable');
      const art=reply.body.items[1]?.image_key;
      if(socket===this.socket&&track===trackKey(this.zone(id))){
        if(art&&track)this.nextArt.set(id,{track,art});
        else this.nextArt.delete(id);
      }
      return reply.body.items.slice(0,100).map(item=>({
        id:item.queue_item_id,
        ...trackText(item),
        length:item.length
      }));
    } finally {
      if(socket===this.socket&&this.status==='ready'){
        this.request(transport+'unsubscribe_queue',{subscription_key},2000).catch(()=>{});
      }
    }
  }
  async control(id,action,value,track) {
    const z=this.zone(id);
    const caps=capabilities(z);
    const args={zone_or_output_id:id};
    let route;
    if(actions.includes(action)){
      if(!z['is_'+action+'_allowed'])throw Error('unavailable');
      route='control';args.control=action;
    }else if(action==='seek'){
      if(!caps.seekable||track!==caps.track||!Number.isInteger(value)||value<0||value>=z.now_playing.length)
        throw Error('invalid seek');
      route='seek';args.how='absolute';args.seconds=value;
    }else if(action==='loop'&&caps.loop!==null&&loops.includes(value)){
      route='change_settings';args.loop=value;
    }else if(action==='shuffle'&&caps.shuffle!==null&&typeof value==='boolean'){
      route='change_settings';args.shuffle=value;
    }else if(action==='radio'&&caps.radio!==null&&typeof value==='boolean'){
      route='change_settings';args.auto_radio=value;
    }else if(action==='playFrom'&&Number.isSafeInteger(value)){
      const items=await this.queue(id);
      if(!items.some(item=>item.id===value))throw Error('queue changed');
      this.zone(id);
      route='play_from_here';args.queue_item_id=value;
    }else throw Error('invalid');
    const legacyQueue=action==='playFrom'&&/^1\.8\b/.test(this.version);
    let reply;
    try{
      reply=await this.request(transport+route,args,legacyQueue?1200:6000);
    }catch(error){
      // Build 795 sometimes starts the item without completing play_from_here.
      // Confirm against the live queue once. Never replay a timed-out request.
      if(!legacyQueue||error.message!=='timeout')throw error;
      await this.refresh();
      if(this.zone(id).state==='playing'&&(await this.queue(id))[0]?.id===value)return;
      throw error;
    }
    if(reply.name!=='Success')throw Error(route+': '+reply.name);
  }
}
