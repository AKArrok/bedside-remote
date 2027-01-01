import {execFile} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {roonLogPath} from './roon.mjs';

const script=fileURLToPath(new URL('local_lyrics.py',import.meta.url));
export function localLyrics(info){
  return new Promise(resolve=>{
    const env={...process.env,BEDSIDE_ROON_LOG:roonLogPath()};
    const child=execFile(process.env.BEDSIDE_PYTHON || 'python',['-I','-B',script],{env,windowsHide:true,timeout:6500,maxBuffer:256*1024},(err,out)=>{
      try{resolve(err?{}:JSON.parse(out))}catch{resolve({})}
    });
    child.stdin.on('error',()=>{});
    child.stdin.end(JSON.stringify(info));
  });
}
export function parseLyrics(text){
  if(typeof text!=='string'||text.length>131072)return [];
  const shift=Number(text.match(/\[offset:([+-]?\d+)\]/i)?.[1]||0);
  const timed=[],plain=[];
  for(const row of text.replace(/^\uFEFF/,'').split(/\r?\n/)){
    const stamp=/\[(\d{1,3}):([0-5]?\d)(?:[.:](\d{1,3}))?\]/g;
    const stamps=Array.from(row.matchAll(stamp));
    const content=row.replace(stamp,'').replace(/<\d+:\d+(?:\.\d+)?>/g,'').trim();
    if(!content||/^\[(?:ar|al|ti|by|offset|re|ve|length|au):/i.test(content))continue;
    if(!stamps.length)plain.push({text:content});
    for(const [,m,s,ms] of stamps){
      const at=Math.max(0,(Number(m)*60+Number(s))*1000+Number((ms||'').padEnd(3,'0'))+shift);
      timed.push({at,text:content});
    }
    if(timed.length+plain.length>3000)return [];
  }
  if(!timed.length)return plain;
  const lines=[];
  for(const line of timed.sort((a,b)=>a.at-b.at)){
    const last=lines.at(-1);
    if(last?.at===line.at)last.text+='\n'+line.text;
    else lines.push(line);
  }
  return lines;
}
export async function onlineLyrics(info){
  if(!info.title||!info.artist||!info.album||!(info.length>0))return {};
  const params=new URLSearchParams({track_name:info.title,artist_name:info.artist,album_name:info.album,
    duration:String(Math.round(info.length))});
  const response=await fetch('https://lrclib.net/api/get?'+params,{
    headers:{'User-Agent':'Bedside/0.11 (Roon remote; local@bedside.invalid)'},redirect:'error',signal:AbortSignal.timeout(7500)
  });
  if(response.status===404)return {};
  if(!response.ok)throw Error('lyrics unavailable');
  const result=await response.json();
  if(Math.abs(result.duration-info.length)>3)return {};
  return {source:'lrclib',instrumental:!!result.instrumental,text:result.syncedLyrics||result.plainLyrics};
}
export async function resolveLyrics(info,allowOnline,local=localLyrics,online=onlineLyrics){
  let found=await local(info);
  let lines=parseLyrics(found.text);
  if(!lines.length&&allowOnline){
    found=await online(info);
    lines=parseLyrics(found.text);
  }
  return {source:found.source||'',synced:lines[0]?.at!=null,lines,instrumental:!!found.instrumental};
}
