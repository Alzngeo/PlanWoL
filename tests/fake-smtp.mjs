import net from 'node:net'
import fs from 'node:fs'

const port = Number(process.argv[2] ?? 2525)
const capture = process.argv[3] ?? 'smtp-capture.txt'

const server = net.createServer((socket) => {
  let buffer = ''
  let inData = false
  let authStep = 0
  let data = []
  const send = (line) => socket.write(`${line}\r\n`)
  send('220 fake-smtp ready')
  socket.on('data', (chunk) => {
    buffer += chunk.toString('utf8')
    let index
    while ((index = buffer.indexOf('\r\n')) >= 0) {
      const line = buffer.slice(0, index)
      buffer = buffer.slice(index + 2)
      if (inData) {
        if (line === '.') {
          inData = false
          fs.writeFileSync(capture, data.join('\n'))
          data = []
          send('250 queued')
        } else {
          data.push(line)
        }
        continue
      }
      const upper = line.toUpperCase()
      if (upper.startsWith('EHLO')) send('250-fake-smtp\r\n250 AUTH LOGIN')
      else if (upper === 'AUTH LOGIN') {
        authStep = 1
        send('334 VXNlcm5hbWU6')
      } else if (authStep === 1) {
        authStep = 2
        send('334 UGFzc3dvcmQ6')
      } else if (authStep === 2) {
        authStep = 3
        send('235 ok')
      } else if (upper.startsWith('MAIL FROM')) send('250 ok')
      else if (upper.startsWith('RCPT TO')) send('250 ok')
      else if (upper === 'DATA') {
        inData = true
        send('354 end with dot')
      } else if (upper === 'QUIT') {
        send('221 bye')
        socket.end()
      } else send('500 unknown')
    }
  })
})
server.listen(port, '127.0.0.1', () => console.log(`fake smtp on ${port}`))
