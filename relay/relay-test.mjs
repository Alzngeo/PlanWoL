import assert from 'node:assert/strict'
import { broadcastTargets, directedBroadcast, parseArgs, parsePacket } from './wol-relay.mjs'

function magic(macHex) {
  const mac = Buffer.from(macHex.replace(/[^0-9a-fA-F]/g, ''), 'hex')
  const packet = Buffer.alloc(102, 0xff)
  for (let round = 0; round < 16; round++) mac.copy(packet, 6 + round * 6)
  return packet
}

const packet = magic('AA:BB:CC:DD:EE:FF')
assert.equal(parsePacket(packet, '')?.toString('hex'), 'aabbccddeeff')
assert.equal(parsePacket(packet, 'secret'), null)
assert.equal(parsePacket(Buffer.concat([Buffer.from('secret'), packet]), 'secret')?.toString('hex'), 'aabbccddeeff')
assert.equal(parsePacket(Buffer.concat([Buffer.from('wrong!'), packet]), 'secret'), null)
assert.equal(parsePacket(Buffer.concat([Buffer.from('secret'), packet.subarray(0, 100)]), 'secret'), null)

const bad = Buffer.from(packet)
bad[3] = 0
assert.equal(parsePacket(bad, ''), null)

assert.equal(directedBroadcast('192.168.5.46', '255.255.255.0'), '192.168.5.255')
assert.equal(directedBroadcast('10.1.2.3', '255.255.0.0'), '10.1.255.255')
assert.ok(broadcastTargets().includes('255.255.255.255'))

const options = parseArgs(['--token=abc', '--port=19009', '--wake-port=7', '--broadcast=192.168.5.255,10.0.0.255', '--verbose'])
assert.equal(options.token, 'abc')
assert.equal(options.port, 19009)
assert.equal(options['wake-port'], 7)
assert.deepEqual(options.broadcast, ['192.168.5.255', '10.0.0.255'])
assert.equal(options.verbose, true)

console.log('wol-relay checks passed')
