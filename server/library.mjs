import { createHash,randomBytes } from 'node:crypto';
import { browseService } from './roon.mjs';

const pageSize=40;
// Pinyin collation ranges are approximate for polyphonic characters.
const zh=new Intl.Collator('zh-CN-u-co-pinyin');
const initials=Array.from('阿八嚓搭蛾发噶哈击喀垃妈拿哦趴期然撒塌挖昔压匝');
export function initial(title=''){
  const first=Array.from(title.trim().replace(/^[\p{P}\p{S}\s]+/u,'').replace(/^(?:The|An|A)\s+/i,''))[0]||'';
  if(/\p{Script=Han}/u.test(first)){
    let pos=initials.findIndex(ch=>zh.compare(first,ch)<0);
    return 'ABCDEFGHJKLMNOPQRSTWXYZ'[pos<0?initials.length-1:Math.max(0,pos-1)];
  }
  const letter=first.normalize('NFKD').toUpperCase()[0];
  return letter&&/[A-Z]/.test(letter)?letter:'#';
}
const labels=new Map([
  ['add next','next'],['play next','next'],['下一首播放','next'],['下一首播放此曲','next'],
  ['接下来播放','next'],['下一首播放此歌曲','next'],['接下來播放','next'],
  ['queue','end'],['add to queue','end'],['add to end of queue','end'],
  ['加入队列','end'],['添加到队列','end'],['加入佇列','end'],['加到队尾','end']
]);
const key=()=>randomBytes(12).toString('base64url');
function kind(item){
  if(!item?.item_key||item.input_prompt)return null;
  if(item.hint==='action')return labels.get(item.title?.trim().toLowerCase())||null;
  return ['list','action_list'].includes(item.hint)?'open':null;
}

// Roon keeps its own navigation stack. Only the latest page can select a row.
// Never forward a browser-supplied item key, hierarchy or arbitrary Roon action.
export class Library {
  constructor(client){
    this.client=client;
    this.session=key();
  }
  async call(method,options){
    const request={hierarchy:this.hierarchy,multi_session_key:this.session,...options};
    if(method==='browse')request.zone_or_output_id=this.zone;
    const reply=await this.client.request(browseService+'/'+method,request,4500);
    if(reply.name!=='Success'||reply.body.is_error)throw Error('browse failed');
    return reply.body;
  }
  async load(list,offset,count=pageSize){
    if(!Number.isSafeInteger(list?.level)||list.level<0||!Number.isSafeInteger(list.count)||list.count<0)
      throw Error('missing list');
    const {items,offset:actual}=await this.call('load',{level:list.level,offset,count});
    if(actual!=null&&actual!==offset)throw Error('unexpected offset');
    if(!Array.isArray(items))throw Error('missing items');
    return items.slice(0,count);
  }
  async run(input){
    if(this.busy)throw Error('busy');
    this.busy=true;
    try{return await this.navigate(input)}
    finally{this.busy=false}
  }
  thumbnail(revision,index){
    if(this.page?.revision!==revision||!Number.isInteger(index))return null;
    const item=this.page.items[index];
    return kind(item)==='open'?item.image_key||null:null;
  }
  rows(items,offset=0){
    const rows=[];
    for(const [i,item] of items.entries()){
      const action=kind(item);
      if(!action)continue;
      const index=offset+i;
      const image=this.thumbnail(this.page.revision,index);
      rows.push({index,action,title:item.title,subtitle:item.subtitle||'',initial:initial(item.title),
        thumbnail:!!image,thumbId:image?createHash("sha256").update(image).digest("base64url").slice(0,16):undefined});
    }
    return rows;
  }
  async navigate({id,op,category,query,revision,index,position,offset:cursor,continuous}){
    let list,offset=0,selection;
    const legacy=/^1\.8\b/.test(this.client.version);
    if(op==='start'){
      if(!['albums','artists','playlists','genres','composers','search'].includes(category))throw Error('category');
      if(category==='search'&&(typeof query!=='string'||!query.trim()||query.length>100))throw Error('query');
      this.page=null;
      this.hierarchy=category;
      this.zone=id;
      this.parents=[];
      // Build 795 returns a "No Results" row instead of an input prompt.
      const root={pop_all:true};
      if(category==='search'&&legacy)root.input=query.trim();
      list=(await this.call('browse',root)).list;
      if(category==='search'&&!legacy){
        const items=await this.load(list,0);
        const prompt=items.find(i=>i.item_key&&i.input_prompt&&!i.input_prompt.is_password&&i.hint!=='action');
        if(!prompt)throw Error('no search prompt');
        list=(await this.call('browse',{item_key:prompt.item_key,input:query.trim()})).list;
      }
    }else{
      const page=this.page;
      if(!page||page.revision!==revision||id!==this.zone)throw Error('stale page');
      if(op==='more'){
        if(!page.continuous||cursor!==page.items.length||cursor>=page.list.count)throw Error('invalid cursor');
        const batch=await this.load(page.list,cursor,Math.min(160,page.list.count-cursor));
        if(!batch.length)throw Error('empty batch');
        page.items.push(...batch);
        return {revision,rows:this.rows(batch,cursor),next:page.items.length,more:page.items.length<page.list.count};
      }
      if(op==='forward'||op==='previous'){
        if(page.continuous)throw Error('invalid navigation');
        offset=page.offset+(op==='forward'?pageSize:-pageSize);
        list=page.list;
        selection=page.selection;
        if(offset<0||offset>=list.count)throw Error('outside list');
        this.page=null;
      }else if(op==='back'&&this.parents.length){
        this.page=null;
        const parent=this.parents.pop();
        selection=parent.selection;
        offset=parent.offset;
        list=(await this.call('browse',{pop_levels:page.list.level-parent.level})).list;
      }else{
        const item=Number.isInteger(index)&&index>=0?page.items[index]:null;
        const action=kind(item);
        if(op==='enqueue'&&['next','end'].includes(position)&&position===action){
          this.page=null; // consume before dispatch, including on timeout
          const result=await this.call('browse',{item_key:item.item_key});
          // 1.8 also acknowledges Queue / Add Next by popping the action menu.
          const parent=this.parents.at(-1);
          const returned=legacy&&result.action==='list'&&parent&&
            result.list?.level===parent.level&&parent.level<page.list.level&&
            Number.isSafeInteger(result.list.count)&&result.list.count>=0;
          if(!returned&&!['message','none'].includes(result.action))throw Error('unconfirmed');
          return {added:position};
        }
        if(op!=='open'||action!=='open')throw Error('not navigable');
        this.page=null;
        selection={title:item.title,subtitle:item.subtitle,image_key:item.image_key};
        list=(await this.call('browse',{item_key:item.item_key})).list;
        if(list?.level>page.list.level)this.parents.push({level:page.list.level,offset:page.offset,selection:page.selection});
      }
    }
    const items=await this.load(list,offset,continuous?160:pageSize);
    const token=key();
    const image=list.image_key||selection?.image_key;
    this.page={revision:token,items,list,offset,selection,image,continuous:!!continuous};
    const rows=this.rows(items);
    const headings=items.filter(i=>i.hint==='header').map(i=>[i.title,i.subtitle].filter(Boolean).join(' · '));
    return {revision:token,title:list.title||selection?.title,count:list.count,offset,rows,
      subtitle:list.subtitle||selection?.subtitle||'',headings,art:image||'',
      album:this.hierarchy==='albums'&&this.parents.length===1&&list.hint!=='action_list',
      back:this.parents.length>0,next:offset+items.length,more:offset+(continuous?items.length:pageSize)<list.count,actions:list.hint==='action_list'};
  }
}
