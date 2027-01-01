import test from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:net';
import {once} from 'node:events';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {bindPort} from '../server/listener.mjs';

test('allocate a free port, replace an occupied port, then reuse the replacement',async t=>{
  const profile=mkdtempSync(join(tmpdir(),'bedside-port-'));
  const [first,second,restarted]=[createServer(),createServer(),createServer()];
  t.after(()=>{
    for(const s of [first,second,restarted])if(s.listening)s.close();
    rmSync(profile,{recursive:true,force:true});
  });
  const open=s=>bindPort(s,'127.0.0.1',profile);
  const initial=await open(first);
  assert.ok(initial>=1024);
  const replacement=await open(second);
  assert.notEqual(initial,replacement);
  await once(second.close(),'close');
  assert.equal(await open(restarted),replacement);
});
