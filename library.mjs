import { randomBytes } from 'node:crypto';
import { browseService } from './roon.mjs';

const pageSize=40;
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
  async load(list,offset){
    if(!Number.isSafeInteger(list?.level)||list.level<0||!Number.isSafeInteger(list.count)||list.count<0)
      throw Error('missing list');
    const {items}=await this.call('load',{level:list.level,offset,count:pageSize});
    if(!Array.isArray(items))throw Error('missing items');
    return items.slice(0,pageSize);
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
  async navigate({id,op,category,query,revision,index,position}){
    let list,offset=0,selection;
    if(op==='start'){
      if(!['albums','artists','playlists','genres','composers','search'].includes(category))throw Error('category');
      if(category==='search'&&(typeof query!=='string'||!query.trim()||query.length>100))throw Error('query');
      this.page=null;
      this.hierarchy=category;
      this.zone=id;
      this.parents=[];
      list=(await this.call('browse',{pop_all:true})).list;
      if(category==='search'){
        const items=await this.load(list,0);
        const prompt=items.find(i=>i.item_key&&i.input_prompt&&!i.input_prompt.is_password&&i.hint!=='action');
        if(!prompt)throw Error('no search prompt');
        list=(await this.call('browse',{item_key:prompt.item_key,input:query.trim()})).list;
      }
    }else{
      const page=this.page;
      if(!page||page.revision!==revision||id!==this.zone)throw Error('stale page');
      if(op==='forward'||op==='previous'){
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
          if(!['message','none'].includes(result.action))throw Error('unconfirmed');
          return {added:position};
        }
        if(op!=='open'||action!=='open')throw Error('not navigable');
        this.page=null;
        selection={title:item.title,subtitle:item.subtitle,image_key:item.image_key};
        list=(await this.call('browse',{item_key:item.item_key})).list;
        if(list?.level>page.list.level)this.parents.push({level:page.list.level,offset:page.offset,selection:page.selection});
      }
    }
    const items=await this.load(list,offset);
    const token=key();
    const image=list.image_key||selection?.image_key;
    this.page={revision:token,items,list,offset,selection,image};
    const rows=[];
    for(const [index,item] of items.entries()){
      const action=kind(item);
      if(!action)continue;
      rows.push({index,action,title:item.title,subtitle:item.subtitle||'',thumbnail:!!this.thumbnail(token,index)});
    }
    const headings=items.filter(i=>i.hint==='header').map(i=>[i.title,i.subtitle].filter(Boolean).join(' · '));
    return {revision:token,title:list.title||selection?.title,count:list.count,offset,rows,
      subtitle:list.subtitle||selection?.subtitle||'',headings,art:image||'',
      album:this.hierarchy==='albums'&&this.parents.length===1&&list.hint!=='action_list',
      back:this.parents.length>0,more:offset+pageSize<list.count,actions:list.hint==='action_list'};
  }
}
