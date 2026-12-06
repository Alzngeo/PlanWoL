#!/usr/bin/env node
/**
 * Wake-on-LAN relay for machines that are not on the same LAN as the phone.
 *
 * A sleeping NIC only listens on its local segment, so the phone cannot reach
 * it across NAT or IPv6. Run this relay on an always-on device inside the LAN
 * (NAS, mini PC, another computer, a supported router). The phone sends a
 * normal magic packet (optionally prefixed with a shared token) to this relay
 * over IPv4/IPv6; the relay validates it and rebroadcasts it locally.
 *
 * Usage:
 *   node wol-relay.mjs --token=change-me [--port=9] [--wake-port=9]
 *                      [--broadcast=192.168.5.255,10.0.0.255] [--allow-any] [--verbose]
 *
 * Security: without --token (or with --allow-any) anyone who can reach the
 * listening port can wake your machines. Prefer a long random token and only
 * open the port to trusted networks (VPN, IPv6 firewall allow-list).
 */

import dgram from 'node:dgram'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const MAGIC_LENGTH = 102
const MAX_TOKEN_BYTES = 64

/** Parse `--key=value` / `--flag` arguments. */
export function parseArgs(argv) {
  const options = {
    port: 9,
    'wake-port': 9,
    token: '',
    broadcast: [],
    'allow-any': false,
    verbose: false,
  }
  for (const entry of argv) {
    if (!entry.startsWith('--')) continue
    const body = entry.slice(2)
    const index = body.indexOf('=')
    const key = index === -1 ? body : body.slice(0, index)
    const value = index === -1 ? true : body.slice(index + 1)
    if (key === 'broadcast') {
      options.broadcast.push(...String(value).split(',').map(item => item.trim()).filter(Boolean))
    } else if (key in options) {
      options[key] = value
    }
  }
  options.port = Number(options.port)
  options['wake-port'] = Number(options['wake-port'])
  return options
}

/**
 * Validate one datagram: optional token prefix followed by a 102-byte magic
 * packet with a repeated MAC. Returns the MAC or null.
 */
export function parsePacket(buffer, token) {
  let packet = buffer
  if (token) {
    const tokenBytes = Buffer.from(token, 'utf8')
    if (packet.length < tokenBytes.length + MAGIC_LENGTH) return null
    if (!packet.subarray(0, tokenBytes.length).equals(tokenBytes)) return null
    packet = packet.subarray(tokenBytes.length)
  }
  if (packet.length !== MAGIC_LENGTH) return null
  for (let index = 0; index < 6; index++) {
    if (packet[index] !== 0xff) return null
  }
  const mac = packet.subarray(6, 12)
  for (let repeat = 0; repeat < 16; repeat++) {
    if (!packet.subarray(6 + repeat * 6, 12 + repeat * 6).equals(mac)) return null
  }
  return mac
}

/** Directed broadcast address of one IPv4 interface, or null. */
export function directedBroadcast(address, netmask) {
  const parts = address.split('.').map(Number)
  const mask = netmask.split('.').map(Number)
  if (parts.length !== 4 || mask.length !== 4) return null
  if (parts.some(part => !Number.isInteger(part) || part < 0 || part > 255)) return null
  return parts.map((part, index) => (part | (~mask[index] & 0xff)) >>> 0).join('.')
}

/** Every IPv4 broadcast target: global plus each interface's directed one. */
export function broadcastTargets(extra = []) {
  const targets = new Set(['255.255.255.255'])
  for (const entry of Object.values(os.networkInterfaces())) {
    for (const item of entry ?? []) {
      if (item.internal) continue
      if (item.family !== 'IPv4' && item.family !== 4) continue
      const directed = directedBroadcast(item.address, item.netmask)
      if (directed && directed !== '0.0.0.0') targets.add(directed)
    }
  }
  for (const value of extra) targets.add(value)
  return [...targets]
}

function log(verbose, message) {
  if (verbose) console.log(`[${new Date().toISOString()}] ${message}`)
}

/** Bind one listener; resolves the socket or a reason. */
function listen(type, host, options, state) {
  const socket = dgram.createSocket({ type, ipv6Only: type === 'udp6' })
  socket.on('error', (error) => {
    console.error(`[relay] ${type} ${host}: ${error.message}`)
    try { socket.close() } catch { /* already closed */ }
  })
  socket.on('message', (message, remote) => {
    const mac = parsePacket(message, options.token)
    if (!mac) {
      log(options.verbose, `ignored ${message.length} bytes from ${remote.address}`)
      return
    }
    const label = [...mac].map(byte => byte.toString(16).padStart(2, '0').toUpperCase()).join(':')
    const targets = state.targets
    for (const target of targets) {
      try {
        state.sender.send(message.subarray(message.length - MAGIC_LENGTH), options['wake-port'], target)
      } catch (error) {
        console.error(`[relay] send to ${target} failed: ${error.message}`)
      }
    }
    log(options.verbose, `woke ${label} via ${targets.join(', ')}:${options['wake-port']} (from ${remote.address})`)
  })
  socket.bind(options.port, host)
  state.sockets.push(socket)
}

function startServer(options) {
  if (!options.token && !options['allow-any']) {
    console.error('refusing to start without --token (use --allow-any only on a trusted network)')
    process.exit(1)
  }
  if (!options.token) {
    console.warn('[relay] --allow-any: anyone who can reach this port can wake your machines')
  }
  if (Buffer.byteLength(options.token ?? '') > MAX_TOKEN_BYTES) {
    console.error(`[relay] token longer than ${MAX_TOKEN_BYTES} bytes`)
    process.exit(1)
  }

  const state = { sockets: [], targets: broadcastTargets(options.broadcast) }
  const sender = dgram.createSocket('udp4')
  sender.bind(() => sender.setBroadcast(true))
  state.sender = sender

  listen('udp4', '0.0.0.0', options, state)
  try {
    listen('udp6', '::', options, state)
  } catch (error) {
    console.error(`[relay] udp6 unavailable: ${error.message}`)
  }

  console.log(`[relay] listening on udp ${options.port}, broadcasting to ${state.targets.join(', ')}:${options['wake-port']}`)
  const stop = () => {
    for (const socket of state.sockets) { try { socket.close() } catch { /* ignore */ } }
    try { sender.close() } catch { /* ignore */ }
    process.exit(0)
  }
  process.on('SIGINT', stop)
  process.on('SIGTERM', stop)
}

const isMain = process.argv[1] !== undefined
  && path.resolve(process.argv[1]) === path.resolve(fileURLToPath(import.meta.url))
if (isMain) startServer(parseArgs(process.argv.slice(2)))
