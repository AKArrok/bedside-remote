import test from 'node:test';
import assert from 'node:assert/strict';
import { Remote } from './roon.mjs';

// Keep the transport in memory. No local player or saved credentials are used.
function fixture() {
  const remote = new Remote('.', 9100);
  const packets = [];
  remote.socket = {
    send(packet) { packets.push(packet.toString('utf8')); },
    close() { remote.status = 'offline'; }
  };
  return {remote, packets};
}

test('Roon 1.8 may register an extension with CONTINUE', async () => {
  const { remote } = fixture();
  const reply = remote.request('com.roonlabs.registry:1/register', {});
  remote.receive('MOO/1 CONTINUE Registered\nRequest-Id: 1\n\n{}');
  assert.equal((await reply).name, 'Registered');
  assert.equal(remote.pending.size, 0);
  remote.receive('MOO/1 REQUEST com.roonlabs.ping:1/ping\nRequest-Id: 33\n\n');
  remote.status = 'ready';
  remote.receive('MOO/1 CONTINUE Unregistered\nRequest-Id: 1\n\n');
  assert.equal(remote.status, 'offline');
});

test('only a supported, available action targets the selected zone', async () => {
  const { remote, packets } = fixture();
  remote.status = 'ready';
  remote.zones = [{zone_id:'desk',is_next_allowed:true},{zone_id:'耳机',is_next_allowed:true}];
  await assert.rejects(remote.control('desk','volume'),/invalid/);
  await assert.rejects(remote.control('missing','next'),/unavailable/);
  await assert.rejects(remote.control('desk','previous'),/unavailable/);
  assert.equal(packets.length,0);
  const result = remote.control('耳机','next');
  const [headers,body] = packets[0].split('\n\n');
  assert.match(headers,/transport:2\/control/);
  assert.equal(Number(headers.match(/Content-Length: (\d+)/)[1]),Buffer.byteLength(body));
  assert.deepEqual(JSON.parse(body),{zone_or_output_id:'耳机',control:'next'});
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  await result;
  assert.equal(packets.length,1);
});

test('a timeout never replays a command', async () => {
  const {remote,packets} = fixture();
  await assert.rejects(remote.request('com.roonlabs.transport:2/control',{},10),/timeout/);
  remote.receive('MOO/1 COMPLETE Success\nRequest-Id: 1\n\n');
  assert.equal(remote.pending.size,0);
  assert.equal(packets.length,1);
});
