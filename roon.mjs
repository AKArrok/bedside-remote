import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { createHash } from 'node:crypto';

const registry = 'com.roonlabs.registry:1/';
const transport = 'com.roonlabs.transport:2/';
const ping = 'com.roonlabs.ping:1';
const extension = {
  extension_id: 'local.bedside.remote', display_name: 'Bedside Remote',
  display_version: '0.3.0', publisher: 'Bedside', email: 'local@bedside.invalid',
  required_services: [transport.slice(0,-1)], optional_services: [], provided_services: [ping]
};
export const actions = ['previous', 'play', 'pause', 'next'];
export const loops = ['disabled','loop','loop_one'];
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
    seekable:!!z.is_seek_allowed&&Number.isFinite(n?.length)&&n.length>0,
    loop:loops.includes(z.settings?.loop)?z.settings.loop:null,
    shuffle:typeof z.settings?.shuffle==='boolean'?z.settings.shuffle:null
  };
}
export function portFromLog() {
  try {
    const log = readFileSync(join(process.env.LOCALAPPDATA,'Roon','Logs','Roon_log.txt'),'utf8');
    return Number([...log.matchAll(/\[broker\/distributed\] HTTP server listening on port (\d+)/g)].at(-1)?.[1]) || 9100;
  } catch { return 9100; }
}
function packet(line, id, body) {
  const data = body ? JSON.stringify(body) : '';
  const header = data ? 'Content-Length: '+Buffer.byteLength(data)+'\nContent-Type: application/json\n' : '';
  return Buffer.from('MOO/1 '+line+'\nRequest-Id: '+id+'\n'+header+'\n'+data);
}
export class Remote {
  constructor(directory, port=portFromLog()) {
    this.port = port;
    this.file = join(directory,'bedside.json');
    mkdirSync(directory,{recursive:true});
    this.status = 'offline';
    this.zones = [];
    this.pending = new Map();
    this.queues = new Map();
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
      this.status='offline';this.zones=[];this.queues.clear();
    };
    await new Promise((resolve,reject)=>{
      const timer=setTimeout(()=>{ws.close();reject(Error('timeout'))},5000);
      ws.onopen=()=>{clearTimeout(timer);resolve()};
      ws.onerror=()=>{clearTimeout(timer);reject(Error('offline'))};
    });
    const info=await this.request(registry+'info');
    if(info.name!=='Success'||!info.body.core_id) throw Error('unknown core');
    this.version=info.body.display_version;
    console.log('Core',this.version,'port',this.port);
    const auth={...extension};
    try {
      const stored=JSON.parse(readFileSync(this.file,'utf8'));
      if(stored.core===info.body.core_id) auth.token=stored.token;
    }catch{}
    this.status='authorizing';
    if(!auth.token)console.log('Roon > Settings > Extensions > Bedside Remote > Enable');
    const reply=await this.request(registry+'register',auth,600000);
    if(reply.name!=='Registered') throw Error('register: '+reply.name);
    if(reply.body.token && reply.body.token!==auth.token)
      writeFileSync(this.file, JSON.stringify({core:info.body.core_id,token:reply.body.token}),{mode:0o600});
    await this.refresh();
    this.status='ready';
  }
  async refresh() {
    const r=await this.request(transport+'get_zones');
    if(r.name!=='Success'||!Array.isArray(r.body.zones)) throw Error('zones: '+r.name);
    this.zones=r.body.zones;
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
    const subscription_key=this.sequence+1;
    try {
      const reply=await this.request(transport+'subscribe_queue',{
        zone_or_output_id:id,max_item_count:100,subscription_key
      },3500,'Subscribed');
      if(reply.name!=='Subscribed'||!Array.isArray(reply.body.items))throw Error('queue unavailable');
      return reply.body.items.slice(0,100).map(item=>({
        id:item.queue_item_id,
        title:item.three_line?.line1||item.two_line?.line1||item.one_line?.line1||'',
        artist:item.three_line?.line2||item.two_line?.line2||'',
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
    }else if(action==='playFrom'&&Number.isSafeInteger(value)){
      const items=await this.queue(id);
      if(!items.some(item=>item.id===value))throw Error('queue changed');
      this.zone(id);
      route='play_from_here';args.queue_item_id=value;
    }else throw Error('invalid');
    const reply=await this.request(transport+route,args);
    if(reply.name!=='Success')throw Error(route+': '+reply.name);
  }
}
