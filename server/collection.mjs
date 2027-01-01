import {readFileSync,writeFileSync,renameSync} from 'node:fs';
import {join} from 'node:path';
import {createHash} from 'node:crypto';

function entry(zone){
  const now=zone.now_playing;
  const lines=now?.three_line||now?.two_line||now?.one_line;
  if(!lines?.line1)return null;
  return {title:lines.line1,artist:lines.line2||'',album:lines.line3||'',length:now.length||0};
}
const same=(a,b)=>a.title===b.title&&a.artist===b.artist&&a.album===b.album&&a.length===b.length;

// Local to this PC and Core. No Roon browse keys, play URLs or credentials.
export class Collection{
  constructor(directory,core){
    const scope=createHash('sha256').update(core).digest('hex').slice(0,20);
    this.file=join(directory,'collection-'+scope+'.json');
    this.data={favorites:[],recent:[],record:false};
    this.last=new Map();
    try{
      const data=JSON.parse(readFileSync(this.file,'utf8'));
      const valid=item=>typeof item?.title==='string'&&typeof item.artist==='string'&&
        typeof item.album==='string'&&Number.isFinite(item.length);
      if(typeof data.record!=='boolean'||!Array.isArray(data.favorites)||!Array.isArray(data.recent)||
        !data.favorites.every(valid)||!data.recent.every(valid))throw Error();
      this.data={favorites:data.favorites,recent:data.recent,record:data.record};
    }catch(e){if(e.code!=='ENOENT')this.unavailable=true}
  }
  save(data){
    if(this.unavailable)throw Error('collection unavailable');
    writeFileSync(this.file+'.tmp',JSON.stringify(data),{mode:0o600});
    renameSync(this.file+'.tmp',this.file);
    this.data=data;
  }
  update(zone,{op,value}){
    const next={...this.data};
    if(op==='record'&&typeof value==='boolean'){
      next.record=value;
    }else if(op==='clear'){
      next.recent=[];
    }else throw Error('invalid');
    this.save(next);
    if(!next.record)this.last.clear();
  }
  id(item){return createHash('sha256').update(JSON.stringify(item)).digest('hex').slice(0,20)}
  list(){
    // Preserve legacy favorites on disk, never report them as Roon hearts.
    return {favorites:null,record:this.data.record,recent:this.data.recent};
  }
  observe(zones){
    if(!this.data.record||this.unavailable)return;
    const seen=new Map();
    let recent=this.data.recent;
    for(const zone of zones){
      if(zone.state!=='playing')continue;
      const item=entry(zone);
      if(!item)continue;
      const key=this.id(item);
      seen.set(zone.zone_id,key);
      if(this.last.get(zone.zone_id)===key)continue;
      recent=[{...item,at:Date.now()},...recent.filter(old=>!same(item,old))].slice(0,100);
    }
    if(recent!==this.data.recent)this.save({...this.data,recent});
    this.last=seen;
  }
}
