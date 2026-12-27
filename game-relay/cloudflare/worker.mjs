// One hibernatable Durable Object per private lobby. No route accepts an outbound destination.
// Room credentials are carried in headers, never in a request URL or an application log.
const token=/^[0-9a-f]{48}$/
const reject=status=>new Response(null,{status})
const maxGuests=14, maxAge=2*60*60*1000
const ready=new Uint8Array([1]), paired=new Uint8Array([2])
export default {
  async fetch(request,env) {
    const url=new URL(request.url)
    if(request.method!=='GET'||url.search)return reject(400)
    if(url.pathname==='/health')return Response.json({service:'campuslinx-qr',protocol:1},{headers:{'Cache-Control':'no-store'}})
    if(url.pathname!=='/v1/game')return reject(404)
    if(request.headers.get('Upgrade')?.toLowerCase()!=='websocket'||request.headers.has('Origin'))return reject(400)
    const room=request.headers.get('X-Campus-Room'), owner=request.headers.get('X-Campus-Owner')
    if(!token.test(room)||owner!==null&&!token.test(owner))return reject(400)
    const ip=request.headers.get('CF-Connecting-IP') || 'local'
    if(!(await env.CONNECTS.limit({key:ip})).success)return reject(429)
    return env.LOBBIES.get(env.LOBBIES.idFromName(room)).fetch(request)
  }
}
function close(ws,code=1000) {
  try { ws.close(code,'') } catch {}
}
export class GameLobby {
  constructor(ctx) {
    this.ctx=ctx
    this.rates=new WeakMap()
  }
  fetch(request) {
    const owner=request.headers.get('X-Campus-Owner')
    const all=this.ctx.getWebSockets().filter(s=>s.readyState===1)
    const hosts=all.filter(s=>s.deserializeAttachment().host)
    const waiting=hosts.find(s=>!s.deserializeAttachment().peer)
    const guests=all.filter(s=>!s.deserializeAttachment().host)
    if(owner) {
      if(waiting || (hosts.length && hosts[0].deserializeAttachment().owner!==owner))return reject(409)
      if(!hosts.length && guests.length)return reject(409)
    }else if(!hosts.length || guests.length>=maxGuests)return reject(404)
    const {0:client,1:ws}=new WebSocketPair()
    const id=crypto.randomUUID()
    this.ctx.acceptWebSocket(ws,[id])
    ws.serializeAttachment({id,host:!!owner,owner,peer:null})
    if(!all.length)this.ctx.waitUntil(this.ctx.storage.setAlarm(Date.now()+maxAge))
    if(owner)ws.send(ready)
    const host=owner?ws:waiting
    const guest=owner?guests.find(s=>!s.deserializeAttachment().peer):ws
    if(host && guest) {
      const h=host.deserializeAttachment(),g=guest.deserializeAttachment()
      host.serializeAttachment({...h,peer:g.id})
      guest.serializeAttachment({...g,peer:h.id})
      host.send(paired)
      guest.send(ready)
    }
    return new Response(null,{status:101,webSocket:client})
  }
  webSocketMessage(ws,bytes) {
    const state=ws.deserializeAttachment()
    if(!(bytes instanceof ArrayBuffer) || !bytes.byteLength || bytes.byteLength>65536 || !state.peer) {
      close(ws,1008)
      return
    }
    const now=Date.now()
    let rate=this.rates.get(ws)
    if(!rate || now-rate.start>=1000) {
      rate={start:now,count:0,bytes:0}
      this.rates.set(ws,rate)
    }
    rate.bytes+=bytes.byteLength
    if(++rate.count>120 || rate.bytes>2097152){close(ws,1008);return}
    const target=this.ctx.getWebSockets(state.peer)[0]
    if(!target || target.readyState!==1){close(ws);return}
    try{target.send(bytes)}catch{close(ws,1011);close(target,1011)}
  }
  webSocketClose(ws) {
    const state=ws.deserializeAttachment()
    if(state?.peer)for(const other of this.ctx.getWebSockets(state.peer))close(other)
    if(state?.host && !this.ctx.getWebSockets().some(s=>s!==ws && s.readyState===1 && s.deserializeAttachment().host)){
      for(const other of this.ctx.getWebSockets())if(other!==ws)close(other)
    }
    close(ws)
  }
  webSocketError(ws){this.webSocketClose(ws)}
  alarm(){for(const s of this.ctx.getWebSockets())close(s,1000)}
}
