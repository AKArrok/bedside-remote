import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { join } from 'node:path';

const registry = 'com.roonlabs.registry:1/';
const transport = 'com.roonlabs.transport:2/';
const ping = 'com.roonlabs.ping:1';
const extension = {
  extension_id: 'local.bedside.remote', display_name: 'Bedside Remote',
  display_version: '0.1.0', publisher: 'Bedside', email: 'local@bedside.invalid',
  required_services: [transport.slice(0,-1)], optional_services: [], provided_services: [ping]
};
export const actions = ['previous', 'play', 'pause', 'next'];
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
    this.sequence = 0;
    this.version = '';
  }
  request(route, body, timeout=6000) {
    return new Promise((resolve,reject)=>{
      const id = String(++this.sequence);
      const timer = setTimeout(()=>{this.pending.delete(id); reject(Error('timeout'))},timeout);
      const done = (result)=>{clearTimeout(timer);this.pending.delete(id);resolve(result)};
      const fail = ()=>{clearTimeout(timer);this.pending.delete(id);reject(Error('offline'))};
      this.pending.set(id,{done,fail});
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
    } else if(verb==='CONTINUE' && name==='Unregistered') {
      this.socket.close();
    } else if(verb==='COMPLETE'||(verb==='CONTINUE'&&name==='Registered')) {
      const body=raw.slice(end+2);
      this.pending.get(id)?.done({name, body:body?JSON.parse(body):{}});
    }
  }
  async connect() {
    this.status='connecting';
    const ws=this.socket=new WebSocket('ws://127.0.0.1:'+this.port+'/api');
    ws.binaryType='arraybuffer';
    ws.onmessage=e=>{try{this.receive(e.data)}catch{ws.close()}};
    ws.onclose=()=>{
      if(ws!==this.socket)return;
      for(const entry of this.pending.values()) entry.fail();
      this.status='offline';this.zones=[];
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
  async control(id,action) {
    if(this.status!=='ready'||!actions.includes(action)) throw Error('invalid');
    const zone=this.zones.find(z=>z.zone_id===id);
    if(!zone?.['is_'+action+'_allowed']) throw Error('unavailable');
    const reply=await this.request(transport+'control',{zone_or_output_id:id,control:action});
    if(reply.name!=='Success')throw Error('control: '+reply.name);
  }
}
