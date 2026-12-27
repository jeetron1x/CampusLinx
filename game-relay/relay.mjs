import tls from 'node:tls'
import fs from 'node:fs'
import {pathToFileURL} from 'node:url'

// A waiting host socket becomes one game stream. The phone supplies another
// waiting socket after pairing. Clients cannot select an outbound target.
export function relay(options) {
  function rejectEarlyData(){ this.destroy() }
  const rooms = new Map(), ips = new Map()
  const server = tls.createServer({...options,minVersion:'TLSv1.2',handshakeTimeout:8000}, socket=>{
    socket.on('error',()=>socket.destroy())
    socket.setNoDelay(true)
    const ip=socket.remoteAddress
    if((ips.get(ip)||0)>=128) return socket.destroy()
    ips.set(ip,(ips.get(ip)||0)+1)
    socket.once('close',()=>{
      if(ips.get(ip)===1)ips.delete(ip)
      else ips.set(ip,ips.get(ip)-1)
    })
    socket.setTimeout(8000,()=>socket.destroy())
    let line=''
    function read(chunk) {
      if(line.length+chunk.length>112) return socket.destroy()
      line+=chunk.toString('latin1')
      if(!line.includes('\n'))return
      socket.off('data',read)
      // Waiting clients must wait for our ready byte before sending game data.
      // Continue reading so a disconnected host releases its room immediately.
      socket.on('data',rejectEarlyData)
      const match=/^(HOST|JOIN) ([0-9a-f]{48})(?: ([0-9a-f]{48}))?\n$/.exec(line)
      if(!match)return socket.destroy()
      const [,role,id,secret]=match
      let room=rooms.get(id)
      if(role==='HOST'){
        if(!secret || (room && (room.secret!==secret || room.wait)))return socket.destroy()
        if(!room) {
          if(rooms.size>=512)return socket.destroy()
          room={secret,wait:null,guests:[],active:0}
          rooms.set(id,room)
        }
        room.wait=socket
        socket.setTimeout(0)
        const pulse=setInterval(()=>socket.write(Buffer.from([0])),20000)
        const expiry=setInterval(()=>{if(!room.active)socket.destroy()},30*60*1000)
        socket.stopWaiting=()=>{clearInterval(expiry);clearInterval(pulse)}
        socket.once('close',()=>{
          socket.stopWaiting()
          if(room.wait===socket)room.wait=null
          cleanup()
        })
        socket.write(Buffer.from([1]))
      } else {
        if(secret || !room || room.guests.length+room.active>=14)return socket.destroy()
        room.guests.push(socket)
        socket.once('close',()=>{
          room.guests=room.guests.filter(g=>g!==socket)
          cleanup()
        })
      }
      function cleanup(){
        if(!room.wait && !room.active && !room.guests.length && rooms.get(id)===room)rooms.delete(id)
      }
      if(!room.wait || !room.guests.length)return
      const host=room.wait, guest=room.guests.shift()
      room.wait=null
      room.active++
      host.stopWaiting()
      host.write(Buffer.from([2]))
      guest.write(Buffer.from([1]))
      const expire=setTimeout(()=>host.destroy(),2*60*60*1000)
      host.once('close',()=>{clearTimeout(expire);room.active--;guest.destroy();cleanup()})
      guest.once('close',()=>host.destroy())
      for(const [from,to] of [[host,guest],[guest,host]]){
        from.off('data',rejectEarlyData)
        from.setTimeout(45000)
        let bytes=0, since=Date.now()
        from.on('data',chunk=>{
          if(Date.now()-since>=1000){bytes=0;since=Date.now()}
          bytes+=chunk.length
          if(bytes>2097152)from.destroy()
        })
        from.pipe(to)
      }
    }
    socket.on('data',read)
  })
  server.maxConnections=2048
  return server
}
if(process.argv[1] && import.meta.url===pathToFileURL(process.argv[1]).href){
  const {TLS_CERT,TLS_KEY,PORT='8443',BIND='127.0.0.1'}=process.env
  if(!TLS_CERT||!TLS_KEY)throw new Error('Set TLS_CERT and TLS_KEY to the certificate chain and private key paths')
  relay({cert:fs.readFileSync(TLS_CERT),key:fs.readFileSync(TLS_KEY)}).listen(+PORT,BIND,()=>console.log('Lobby relay listening'))
}
