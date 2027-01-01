import {createServer} from 'node:net';
import {once} from 'node:events';
import {readFileSync,writeFileSync} from 'node:fs';
import {join} from 'node:path';

export async function bindPort(server,host,profile){
  const file=join(profile,'listen-port');
  let port;
  try{port=Number(readFileSync(file,'utf8'))}catch{}
  if(!Number.isInteger(port)||port<1024||port>65535)port=0;
  try{await once(server.listen(port,host),'listening')}
  catch(e){
    if(!port||!['EADDRINUSE','EACCES'].includes(e.code))throw e;
    await once(server.listen(0,host),'listening');
  }
  const actual=server.address().port;
  if(actual!==port)try{writeFileSync(file,String(actual),{mode:0o600})}catch{}
  return actual;
}

// Roon evicts a registered controller if another transport connects.
export async function listen(server,host,profile){
  const guard=createServer(socket=>socket.destroy());
  const name=process.platform==='win32'?String.raw`\\.\pipe\BedsideRoonController`:'\0BedsideRoonController';
  await once(guard.listen(name),'listening');
  server.once('close',()=>guard.close());
  return bindPort(server,host,profile);
}
