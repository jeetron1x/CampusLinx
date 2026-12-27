import tls from 'node:tls'
import {once} from 'node:events'
import assert from 'node:assert/strict'
import {randomBytes} from 'node:crypto'
import {execFileSync} from 'node:child_process'
import {readFileSync,rmSync,mkdtempSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {relay} from './relay.mjs'
const tmp=mkdtempSync(join(tmpdir(),'clx-'))
let cert,key
try{
  execFileSync(process.env.OPENSSL||'openssl',['req','-x509','-newkey','rsa:2048','-nodes','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost','-days','1','-keyout',join(tmp,'test.key'),'-out',join(tmp,'test.crt')],{stdio:'ignore'})
  key=readFileSync(join(tmp,'test.key'));cert=readFileSync(join(tmp,'test.crt'))
}finally{rmSync(join(tmp,'test.key'),{force:true});rmSync(join(tmp,'test.crt'),{force:true});(await import('node:fs')).rmdirSync(tmp)}
const service=relay({key,cert}).listen(0,'127.0.0.1')
await once(service,'listening')
const id=()=>randomBytes(24).toString('hex')
const room=id(),owner=id(),peers=[]
async function send(line){
  const s=tls.connect({host:'127.0.0.1',servername:'localhost',port:service.address().port,ca:cert})
  peers.push(s)
  await once(s,'secureConnect')
  s.write(line+'\n')
  return s
}
async function read(s,size){
  for(;;){
    const bytes=s.read(size)
    if(bytes)return bytes
    if(s.destroyed || s.readableEnded)throw new Error('Stream closed unexpectedly')
    await once(s,'readable')
  }
}
async function byte(s,n){assert.equal((await read(s,1))[0],n)}
const timeout=setTimeout(()=>{throw new Error('Relay timed out')},15000)
try{
  for(let n=0;n<14;n++){
    const a=await send('HOST '+room+' '+owner)
    await byte(a,1)
    if(n===0){
      await once(await send('JOIN '+id()),'close')
      await once(await send('HOST '+room+' '+id()),'close')
    }
    const b=await send('JOIN '+room)
    await Promise.all([byte(a,2),byte(b,1)])
    for(const [src,dst] of [[a,b],[b,a]]){
      const bytes=randomBytes(8192)
      const result=read(dst,bytes.length)
      src.write(bytes)
      assert.deepEqual(await result,bytes)
    }
  }
  await once(await send('JOIN '+room),'close')
  // Multiple guests may scan the same QR before the phone has re-armed its listener.
  const burstRoom=id()
  let waiting=await send('HOST '+burstRoom+' '+owner)
  await byte(waiting,1)
  const guests=await Promise.all(Array.from({length:14},()=>send('JOIN '+burstRoom)))
  const delivered=new Set()
  for(let i=0;i<guests.length;i++){
    if(i){
      waiting=await send('HOST '+burstRoom+' '+owner)
      await byte(waiting,1)
    }
    await byte(waiting,2)
    waiting.write(Buffer.from([i]))
  }
  for(const guest of guests){
    await byte(guest,1)
    delivered.add((await read(guest,1))[0])
  }
  assert.equal(delivered.size,14)
  const left=id()
  const idle=await send('HOST '+left+' '+owner)
  await byte(idle,1)
  idle.end()
  await once(idle,'close')
  await once(await send('JOIN '+left),'close')
  console.log('PASS TLS, duplex streams, 14 concurrent joins, unknown room, duplicate host, room cap, abandoned room')
}finally{clearTimeout(timeout);for(const s of peers)s.destroy();service.close()}
