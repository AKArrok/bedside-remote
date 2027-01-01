import test from 'node:test';
import assert from 'node:assert/strict';
import { Library,initial } from '../server/library.mjs';

const album={title:'Album',item_key:'private-album',hint:'list'};
const track={title:'Track',item_key:'private-song',hint:'action_list'};
const actions=['Play Now','Queue','Add Next','Delete','下一首播放','加入队列'].map((title,i)=>({
  title,item_key:'private-action-'+i,hint:'action'
}));
function setup(version=''){
  const requests=[],responses=[];
  const library=new Library({
    version,
    async request(route,body){
      requests.push({route,body});
      if(!responses.length)throw Error('unexpected call');
      return {name:'Success',body:await responses.shift()};
    }
  });
  const run=(op,data={})=>library.run({id:'zone',op,...data});
  const list=(items,level=0,count=items.length)=>{
    responses.push({action:'list',list:{count,level,title:'Example'}},{items});
  };
  return {run,list,requests,responses};
}

test('initials group digits, Latin accents and Chinese names',()=>{
  assert.deepEqual(['1989','The Beatles','Édith','陈奕迅','周杰伦','王菲',''].map(initial),['#','B','E','C','Z','W','#']);
});
test('continuous navigation keeps earlier and later items addressable until leaving the list',async()=>{
  const {run,list,responses,requests}=setup('1.8 (build 795) stable');
  list(Array(160).fill(album),0,181);
  const home=await run('start',{category:'albums',continuous:true});
  assert.equal(home.more,true);assert.equal(home.next,160);
  await assert.rejects(run('more',{revision:home.revision,offset:0}));
  await assert.rejects(run('more',{revision:'stale',offset:160}));
  responses.push({items:Array(20).fill(album).concat(track),offset:160});
  const tail=await run('more',{revision:home.revision,offset:160});
  assert.equal(tail.revision,home.revision);assert.equal(tail.next,181);
  assert.equal(tail.rows.at(-1).index,180);assert.equal(tail.more,false);
  await assert.rejects(run('more',{revision:home.revision,offset:160}));
  await assert.rejects(run('open',{revision:home.revision,index:181}));
  list(actions,1);
  const next=await run('open',{revision:home.revision,index:180,continuous:true});
  assert.equal(requests.at(-2).body.item_key,'private-song');
  assert.notEqual(next.revision,home.revision);
  await assert.rejects(run('open',{revision:home.revision,index:0}));
});

test('thumbnail access is limited to navigable items on the active page',async()=>{
  const lib=new Library({});
  lib.page={revision:'live',items:[{...album,image_key:'cover'},{...actions[0],image_key:'hidden'}]};
  assert.equal(lib.thumbnail('live',0),'cover');
  for(const index of [1,-1,2,'0'])assert.equal(lib.thumbnail('live',index),null);
  assert.equal(lib.thumbnail('old',0),null);
  lib.page=null;
  assert.equal(lib.thumbnail('live',0),null);
});

test('album details use supplied headings and preserve edition metadata on return',async()=>{
  const {run,list}=setup();
  list([{...album,subtitle:'Artist · 2025 · Studio edition',image_key:'art'}]);
  const home=await run('start',{category:'albums'});
  list([{hint:'header',title:'Disc 1',subtitle:'2025'},track],1);
  const detail=await run('open',{revision:home.revision,index:0});
  assert.equal(detail.album,true);
  assert.equal(detail.subtitle,'Artist · 2025 · Studio edition');
  assert.equal(detail.art,'art');
  assert.equal(detail.rows[0].index,1);
  assert.deepEqual(detail.headings,['Disc 1 · 2025']);
  list(actions,2);
  const menu=await run('open',{revision:detail.revision,index:1});
  list([track],1);
  const back=await run('back',{revision:menu.revision});
  assert.equal(back.subtitle,detail.subtitle);
  assert.equal(back.art,'art');
});

test('browse through a page and restore its offset on back',async()=>{
  const {run,list,requests,responses}=setup();
  list(Array(40).fill(album),0,41);
  const first=await run('start',{category:'albums'});
  assert.equal(first.more,true);
  assert.equal(JSON.stringify(first).includes('private-'),false);
  responses.push({items:[album]});
  const last=await run('forward',{revision:first.revision});
  assert.equal(last.offset,40);
  assert.equal(last.more,false);
  await assert.rejects(run('open',{revision:first.revision,index:0}));
  list([track],1);
  const detail=await run('open',{revision:last.revision,index:0,item_key:'arbitrary'});
  assert.equal(requests.at(-2).body.item_key,album.item_key);
  assert.equal(detail.back,true);
  list([album],0,41);
  const back=await run('back',{revision:detail.revision});
  assert.equal(back.offset,40);
  assert.equal(requests.at(-2).body.pop_levels,1);
  assert.equal(requests.at(-1).body.offset,40);
});

test('search uses only a non-password Roon prompt and trims input',async()=>{
  const {run,list,requests}=setup();
  list([{item_key:'secret',input_prompt:{is_password:true}},{item_key:'prompt',input_prompt:{}}]);
  list([track],1);
  const page=await run('start',{category:'search',query:'  远山  '});
  assert.equal(requests[2].body.input,'远山');
  assert.equal(requests[2].body.item_key,'prompt');
  assert.equal(page.back,false);
  assert.equal(page.rows[0].action,'open');
  list([{item_key:'secret',input_prompt:{is_password:true}}]);
  await assert.rejects(run('start',{category:'search',query:'x'}));
  assert.equal(requests.length,6);
});

test('Roon 1.8 accepts the query at the search root without an input prompt',async()=>{
  const {run,list,requests}=setup('1.8 (build 795) stable');
  list([album]);
  const page=await run('start',{category:'search',query:'  远山  '});
  assert.equal(requests.length,2);
  assert.equal(requests[0].body.input,'远山');
  assert.equal(requests[0].body.pop_all,true);
  assert.equal(page.rows[0].title,album.title);
});

test('1.8 can return the parent list on enqueue, never retry or accept an unrelated list',async()=>{
  for(const level of [0,1,2,undefined]){
    const {run,list,responses,requests}=setup('1.8 (build 795) stable');
    list([track]);
    const root=await run('start',{category:'albums'});
    list(actions,1);
    const {revision}=await run('open',{revision:root.revision,index:0});
    responses.push({action:'list',list:{level,count:1}});
    const submit=()=>run('enqueue',{revision,index:2,position:'next'});
    if(level===0)assert.deepEqual(await submit(),{added:'next'});
    else await assert.rejects(submit());
    await assert.rejects(submit());
    assert.equal(requests.length,5);
  }
});

test('rejects unsupported roots, empty input, unsafe items and fabricated indices',async()=>{
  const {run,list,requests}=setup();
  for(const category of ['settings','browse','internet_radio'])await assert.rejects(run('start',{category}));
  for(const query of ['',{},' '.repeat(50),'x'.repeat(101)])await assert.rejects(run('start',{category:'search',query}));
  assert.equal(requests.length,0);
  list([album,{...album,hint:'header'},{...album,hint:null},{...track,input_prompt:{}},...actions]);
  const {rows,revision}=await run('start',{category:'playlists'});
  assert.deepEqual(rows.map(x=>x.action),['open','end','next','next','end']);
  for(const index of [1,2,3,4,5,-1,100,'0'])await assert.rejects(run('open',{revision,index}));
  for(const index of [0,1,4,5,7,9])await assert.rejects(run('enqueue',{revision,index,position:'next'}));
  await assert.rejects(run('enqueue',{revision,index:6,id:'other',position:'next'}));
  assert.equal(requests.length,2);
});

test('only dispatches the chosen position once and to the correct zone',async()=>{
  const {run,list,requests,responses}=setup();
  list(actions);
  const {revision}=await run('start',{category:'artists'});
  const args={revision,index:1,position:'end'};
  responses.push({action:'message',is_error:false});
  const result=run('enqueue',args);
  await assert.rejects(run('enqueue',args));
  assert.deepEqual(await result,{added:'end'});
  await assert.rejects(run('enqueue',args));
  assert.equal(requests.length,3);
  assert.equal(requests.at(-1).body.zone_or_output_id,'zone');
  assert.equal(requests.at(-1).body.item_key,actions[1].item_key);
});

test('Roon errors, timeouts and unexpected replies consume the action',async()=>{
  for(const reply of [{action:'message',is_error:true},{action:'list'},null]){
    const {run,list,requests,responses}=setup();
    list(actions);
    const {revision}=await run('start',{category:'albums'});
    if(reply)responses.push(reply);
    const args={revision,index:2,position:'next'};
    await assert.rejects(run('enqueue',args));
    await assert.rejects(run('enqueue',args));
    assert.equal(requests.length,3);
  }
});
