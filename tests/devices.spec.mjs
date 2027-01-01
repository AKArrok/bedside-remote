import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash,sign} from 'node:crypto';
import {Devices} from '../server/devices.mjs';

test('PIN enrollment persists a public key, restores once, expires and can be revoked',()=>{
  const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const der=publicKey.export({format:'der',type:'spki'});
  const id=createHash('sha256').update(der).digest('hex');
  let stored={};
  class Store extends Devices {read(){return {...stored}} save(data){stored=data}}
  const first=new Store('.');
  assert.equal(first.challenge(id),null);
  assert.equal(first.remember('invalid'),false);
  assert.ok(first.remember(der.toString('base64')));
  assert.deepEqual(Object.keys(stored),[id]);
  const service=new Store('.');
  function answer(){
    const nonce=service.challenge(id,0);
    return sign('sha256',Buffer.from('Bedside/v1/'+nonce),privateKey).toString('base64');
  }
  const proof=answer();
  assert.equal(service.accept(id,proof,10),true);
  assert.equal(service.accept(id,proof,11),false);
  assert.equal(service.accept(id,answer(),30001),false);
  const last=answer();
  service.forget();
  assert.equal(service.accept(id,last,10),false);
  assert.equal(service.challenge(id),null);
});
