import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash,sign} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {Devices} from '../server/devices.mjs';

test('trusted pairing survives a restart but outstanding challenges do not',t=>{
  const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const der=publicKey.export({format:'der',type:'spki'});
  const id=createHash('sha256').update(der).digest('hex');
  const profile=mkdtempSync(join(tmpdir(),'bedside-reconnect-'));
  t.after(()=>rmSync(profile,{recursive:true,force:true}));
  const first=new Devices(profile);
  assert.equal(first.challenge(id),null);
  assert.equal(first.remember('invalid'),false);
  assert.ok(first.remember(der.toString('base64')));
  assert.deepEqual(first.read(),{[id]:der.toString('base64')});
  const service=new Devices(profile);
  function answer(server=service){
    const nonce=server.challenge(id,0);
    return sign('sha256',Buffer.from('Bedside/v1/'+nonce),privateKey).toString('base64');
  }
  assert.equal(service.accept(id,answer(first),10),false);
  const proof=answer();
  assert.equal(service.accept(id,proof,10),true);
  assert.equal(service.accept(id,proof,11),false);
  assert.equal(service.accept(id,answer(),30001),false);
  const last=answer();
  service.forget();
  assert.equal(service.accept(id,last,10),false);
  assert.equal(new Devices(profile).challenge(id),null);
});
