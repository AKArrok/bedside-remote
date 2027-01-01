import {spawn} from 'node:child_process';
import {existsSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {parseLyrics} from './lyrics.mjs';
import {trackKey} from './roon.mjs';

// Roon 1.8 Web Display sends linear amplitudes, not audio. Keep transients
// when reducing its 2000 samples to the width of a phone.
export function peaks(values){
  if(!Array.isArray(values)||values.length<160||values.length>65536||
      !values.every(v=>Number.isFinite(v)&&v>=0))return;
  const result=Buffer.alloc(160);
  for(let bin=0;bin<result.length;bin++){
    const start=Math.ceil(bin*values.length/result.length);
    const end=Math.ceil((bin+1)*values.length/result.length);
    let sum=0,high=0,second=0;
    for(let i=start;i<end;i++){
      const v=Math.min(1,values[i]);
      sum+=v;
      if(v>high){second=high;high=v}
      else if(v>second)second=v;
    }
    // A repeated limiter ceiling hides the envelope. Keep isolated transients.
    result[bin]=Math.round(255*Math.max(sum/(end-start),high-second));
  }
  return result.toString('hex');
}

export class DisplayZones {
  zones=new Map();
  receive(raw){
    const type=raw.match(/^MOO\/1 CONTINUE (Subscribed|Changed|WaveformChanged|LyricsChanged)\r?\n/)?.[1];
    if(!type)return;
    const data=JSON.parse(raw.split(/\r?\n\r?\n/,2)[1]);
    if(type==='LyricsChanged'||type==='WaveformChanged'){
      const current=this.zones.get(data.zone_id);
      if(!current)return;
      if(type==='WaveformChanged')current.waveform=peaks(data.waveform);
      else {
        const lines=parseLyrics(data.lrc);
        current.lyrics=lines.length?{source:'roon',lines,synced:lines[0].at!=null,instrumental:false}:undefined;
      }
      return;
    }
    if(type==='Subscribed')this.zones.clear();
    for(const id of data.zones_removed||[])this.zones.delete(id);
    for(const z of [...data.zones||[],...data.zones_added||[],...data.zones_changed||[]]){
      const track=trackKey(z);
      if(this.zones.get(z.zone_id)?.track!==track)this.zones.set(z.zone_id,{track});
    }
  }
  current(z){
    const entry=this.zones.get(z.id);
    if(z.track&&entry?.track===z.track)return entry;
  }
  lyrics(z){return this.current(z)?.lyrics}
  get(z){if(z.seekable)return this.current(z)?.waveform}
}

function browser(){
  for(const folder of [process.env.ProgramFiles,process.env['ProgramFiles(x86)'],process.env.LOCALAPPDATA]){
    if(!folder)continue;
    for(const name of ['Google/Chrome/Application/chrome.exe','Microsoft/Edge/Application/msedge.exe']){
      const file=join(folder,name);
      if(existsSync(file))return file;
    }
  }
}

// A dedicated browser profile and private pipes keep this separate from the
// user's browser. No debugging port, credentials or custom display identity.
export class RoonDisplay extends DisplayZones {
  constructor(profile){
    super();
    this.profile=resolve(profile,'web-display');
    this.retry=0;
  }
  watch(port){
    if(!Number.isInteger(port)||port<1||port>65535)return;
    clearTimeout(this.idle);
    this.idle=setTimeout(()=>this.close(),60000).unref();
    if(this.child||Date.now()<this.retry)return;
    this.retry=Date.now()+30000;
    const exe=browser();
    if(!exe)return;
    const proc=this.child=spawn(exe,['--headless','--disable-background-networking','--no-first-run',
      '--no-default-browser-check','--disable-sync','--user-data-dir='+this.profile,
      '--remote-debugging-pipe','about:blank'],{windowsHide:true,stdio:['ignore','ignore','ignore','pipe','pipe']});
    const pipe=proc.stdio[3],events=proc.stdio[4];
    let seq=0,buffer='',sessionId;
    function send(method,params={}){
      if(pipe.writable)pipe.write(JSON.stringify({id:++seq,method,params,sessionId})+'\0');
    }
    this.stop=()=>{sessionId=undefined;send('Browser.close');setTimeout(()=>{if(proc.exitCode===null)proc.kill()},2500).unref()};
    const reset=()=>{
      if(this.child!==proc)return;
      this.child=null;this.stop=null;this.zones.clear();
      clearTimeout(this.startup);
    };
    proc.once('error',reset);
    proc.once('exit',reset);
    pipe.on('error',()=>proc.kill());
    events.on('error',()=>proc.kill());
    this.startup=setTimeout(()=>this.close(),12000).unref();
    const message=m=>{
      if(m.id===1){
        const page=m.result.targetInfos.find(t=>t.type==='page');
        send('Target.attachToTarget',{targetId:page.targetId,flatten:true});
      }else if(m.id===2){
        sessionId=m.result.sessionId;
        send('Network.enable');
        send('Network.setCacheDisabled',{cacheDisabled:true});
      }else if(m.id===4){
        send('Page.navigate',{url:'http://127.0.0.1:'+port+'/display/'});
      }else if(m.id===5&&m.result?.errorText){
        this.retry=Date.now()+3000;this.close();
      }else if(m.sessionId===sessionId&&m.method==='Network.webSocketFrameReceived'){
        const frame=m.params.response;
        const raw=frame.opcode===2?Buffer.from(frame.payloadData,'base64').toString():frame.payloadData;
        this.receive(raw);
        if(this.zones.size)clearTimeout(this.startup);
      }else if(m.method==='Network.webSocketClosed'){
        this.close();
      }
    };
    events.setEncoding('utf8').on('data',chunk=>{
      if(this.child!==proc)return;
      buffer+=chunk;
      if(buffer.length>8*1024*1024)return this.close();
      let end;
      while((end=buffer.indexOf('\0'))>=0){
        const line=buffer.slice(0,end);
        buffer=buffer.slice(end+1);
        try{message(JSON.parse(line))}catch{this.close();break}
      }
    });
    send('Target.getTargets');
  }
  close(){
    clearTimeout(this.idle);clearTimeout(this.startup);
    this.zones.clear();
    this.stop?.();this.stop=null;
  }
}
