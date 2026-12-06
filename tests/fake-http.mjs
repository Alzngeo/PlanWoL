import http from 'node:http'
import fs from 'node:fs'

const port = Number(process.argv[2] ?? 19080)
const capture = process.argv[3] ?? 'http-capture.jsonl'

const server = http.createServer((request, response) => {
  let body = ''
  request.on('data', (chunk) => { body += chunk })
  request.on('end', () => {
    const record = {
      method: request.method,
      url: request.url,
      contentType: request.headers['content-type'] ?? '',
      authorization: request.headers['authorization'] ?? '',
      body,
    }
    fs.appendFileSync(capture, `${JSON.stringify(record)}\n`)
    response.writeHead(200, { 'Content-Type': 'application/json' })
    response.end('{"ok":true}')
  })
})
server.listen(port, '127.0.0.1', () => console.log(`fake http on ${port}`))
