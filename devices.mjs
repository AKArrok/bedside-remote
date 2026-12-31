import {createPublicKey,createHash,randomBytes,verify} from 'node:crypto';
import {readFileSync,writeFileSync,renameSync} from 'node:fs';
import {join} from 'node:path';

// Only a successful PIN exchange may enroll a public key. No reusable bearer on disk.
export class Devices {
  constructor(directory){
    this.file=join(directory,'trusted-devices.json');
    this.pending=new Map();
  }
  read(){
    try{return JSON.parse(readFileSync(this.file,'utf8'))}
    catch(e){if(e.code==='ENOENT')return {};throw e}
  }
  save(data){
    writeFileSync(this.file+'.tmp',JSON.stringify(data),{mode:0o600});
    renameSync(this.file+'.tmp',this.file);
  }
  forget(){this.save({});this.pending.clear()}
  remember(encoded){
    if(!encoded||encoded.length>200)return false;
    try{
      const der=Buffer.from(encoded,'base64');
      const key=createPublicKey({key:der,format:'der',type:'spki'});
      if(key.asymmetricKeyType!=='ec'||key.asymmetricKeyDetails.namedCurve!=='prime256v1')return false;
      const id=createHash('sha256').update(der).digest('hex');
      const data=this.read();
      if(!data[id]&&Object.keys(data).length>=32)return false;
      data[id]=encoded;
      this.save(data);
      return true;
    }catch{return false}
  }
  challenge(id,now=Date.now()){
    if(!/^[a-f0-9]{64}$/.test(id)||!this.read()[id])return null;
    const nonce=randomBytes(32).toString('base64url');
    this.pending.set(id,{nonce,until:now+30000});
    return nonce;
  }
  accept(id,signature,now=Date.now()){
    const item=this.pending.get(id);
    this.pending.delete(id);
    if(!item||item.until<=now||!signature||signature.length>160)return false;
    const value=this.read()[id];
    if(!value)return false;
    return verify('sha256',Buffer.from('Bedside/v1/'+item.nonce),
      {key:Buffer.from(value,'base64'),format:'der',type:'spki'},Buffer.from(signature,'base64'));
  }
}
