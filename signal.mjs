import {openSync,readSync,closeSync,fstatSync} from 'node:fs';
import {join} from 'node:path';

// Roon 1.8 logs the path by device, with no stable track id. It is a
// timestamped device record, never a guarantee about the current track.
const stages={
  UpgradeBitDepth:'提升处理位深',Truncate:'位深转换',SampleRateConversion:'采样率转换',
  DsdToPcm:'DSD 转 PCM',VolumeNormaliation:'音量标准化',VolumeNormalization:'音量标准化',
  CrossFade:'交叉淡化',HeadroomGain:'余量管理',ParametricEq:'参数均衡器',
  Convolution:'卷积处理',Crossfeed:'交叉馈送',Raat:'RAAT 传输',Output:'音频输出'
};
const qualities={Lossless:'无损',Enhanced:'增强',HighQuality:'高品质',LowQuality:'低品质'};
const sampleRate=n=>Number(n)/1000+' kHz';
function stage(line){
  const kind=line.split(' ')[0];
  const field=name=>line.match(new RegExp(' '+name+'=(-?\\d+(?:\\.\\d+)?)(?: |$)'))?.[1];
  let detail='';
  if(!Object.hasOwn(stages,kind))return {name:'其他处理',detail:''};
  if(field('FromBitsPerSample')&&field('ToBitsPerSample'))
    detail=field('FromBitsPerSample')+' → '+field('ToBitsPerSample')+' bit';
  else if(field('FromSampleRate')&&field('ToSampleRate'))
    detail=sampleRate(field('FromSampleRate'))+' → '+sampleRate(field('ToSampleRate'));
  else if(field('GainDb'))detail=Number(Number(field('GainDb')).toFixed(2))+' dB';
  else if(field('Milliseconds'))detail=field('Milliseconds')+' ms';
  else if(kind==='Output'){
    const type=line.match(/ OutputType=(\w+)/)?.[1]||'';
    if(/SharedMode_Wasapi/i.test(type))detail='WASAPI 共享';
    else if(/ExclusiveMode_Wasapi/i.test(type))detail='WASAPI 独占';
    else if(/asio/i.test(type))detail='ASIO';
    else if(/wasapi/i.test(type))detail='WASAPI';
  }
  return {name:stages[kind],detail};
}
export function latestPath(text,zones,id){
  const zone=zones.find(z=>z.zone_id===id);
  if(zone?.outputs?.length!==1)return null;
  const name=zone.outputs[0].display_name;
  if(!name||zones.flatMap(z=>z.outputs||[]).filter(o=>o.display_name===name).length!==1)return null;
  const lines=text.replaceAll('\r','').split('\n');
  for(let i=lines.length-1;i>0;i--){
    if(!/^--\[ SignalPath \]-+$/.test(lines[i]))continue;
    const at=lines[i-1].match(/^(\d\d\/\d\d \d\d:\d\d:\d\d) Info:\s*$/)?.[1];
    const steps=[];
    let j=i+3;
    while(j<lines.length&&j<i+64&&lines[j].startsWith('    '))steps.push(lines[j++].trim());
    if(!steps.includes('Raat Device='+name))continue;
    if(!at||!/^---+$/.test(lines[j])||steps.filter(s=>s.startsWith('Raat ')).length!==1||
       !steps.at(-1)?.startsWith('Output '))return null;
    const source=steps.shift()?.match(/^Source Format=(Flac|Alac|Mp3|Aac|Dsf|Dff|Dsd|Wav|Pcm|Aiff|Ogg|Opus) (\d{4,9})\/(\d{1,2})\/(\d{1,2})\b/i);
    if(!source)return null;
    const quality=lines[i+1].match(/^SignalPath Quality = (Lossless|Enhanced|HighQuality|LowQuality)$/)?.[1];
    const [,format,hz,bits,channels]=source;
    const dsd=Number(bits)===1&&Number(hz)%44100===0;
    return {at,quality:qualities[quality]||'',format:format.toUpperCase(),
      rate:dsd?'DSD'+Number(hz)/44100:sampleRate(hz),bits:Number(bits),channels:Number(channels),
      stages:steps.map(stage)};
  }
  return null;
}
export function readSignal(zones,id){
  let fd;
  try{
    fd=openSync(join(process.env.LOCALAPPDATA,'Roon','Logs','Roon_log.txt'),'r');
    const size=fstatSync(fd).size;
    const buffer=Buffer.alloc(Math.min(size,3*1024*1024));
    const bytes=readSync(fd,buffer,0,buffer.length,size-buffer.length);
    return latestPath(buffer.toString('utf8',0,bytes),zones,id);
  }catch{return null}
  finally{if(fd!==undefined)closeSync(fd)}
}
