package com.campuslinx.unofficial.kitchen

import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

// Kitchen Chaos Wi-Fi co-op link: one host and up to three guests on the same local network.
// The host owns the simulation; guests send only their joystick/button inputs and receive whole
// world snapshots, so every phone shows the same kitchen. Own protocol - no mission wire changes.
private const val PROTOCOL=0x4B434831   // "KCH1": bump whenever the snapshot layout changes

private fun DataOutputStream.sendFrame(f:KitchenFrame) {
    writeInt(f.tick);writeInt(f.me);writeInt(f.score);writeInt(f.combo);writeInt(f.served);writeInt(f.stars)
    writeFloat(f.timeLeft);writeBoolean(f.roundOver)
    writeInt(f.target);writeUTF(f.action);writeInt(f.targetStation)
    writeInt(f.event);writeFloat(f.eventLeft);writeFloat(f.power);writeFloat(f.fireLeft)
    writeInt(f.events);writeUTF(f.note);writeInt(f.noteUntil);writeInt(f.orderStamp)
    writeInt(f.chefs.size)
    for(c in f.chefs) with(c) {
        writeFloat(x);writeFloat(z);writeFloat(vx);writeFloat(vz);writeFloat(yaw);writeFloat(speed);writeFloat(legPhase)
        writeFloat(distance);writeInt(carry);writeFloat(dash);writeFloat(dashCool);writeFloat(dashYaw);writeFloat(stumble)
        writeFloat(stumbleCool);writeFloat(time);writeFloat(deny);writeBoolean(active)
    }
    writeInt(f.orders.size)
    for(o in f.orders) { writeInt(o.id);writeInt(o.kind);writeFloat(o.left);writeFloat(o.patience) }
    writeInt(f.items.size)
    for(b in f.items) with(b) {
        writeInt(id);writeInt(kind);writeFloat(size);writeFloat(x);writeFloat(y);writeFloat(z)
        writeInt(state);writeInt(stage);writeFloat(squash);writeFloat(yaw);writeFloat(shake)
        writeInt(chop);writeFloat(cook);writeInt(onStation)
    }
    with(f.mommy) { writeFloat(x);writeFloat(z);writeFloat(yaw);writeInt(pose);writeBoolean(active);writeFloat(speed) }
    writeBoolean(f.rat!=null)
    f.rat?.let { writeFloat(it.x);writeFloat(it.z);writeFloat(it.yaw);writeBoolean(it.alive);writeFloat(it.run) }
}

private fun DataInputStream.value()=readFloat().also { require(it.isFinite() && it in -1000000f..1000000f) }
private fun DataInputStream.unit()=value().also { require(it in -1.001f..1.001f) }

private fun DataInputStream.readFrame():KitchenFrame {
    val tick=readInt();val me=readInt();val score=readInt();val combo=readInt();val served=readInt();val stars=readInt()
    val timeLeft=value();val over=readBoolean()
    val target=readInt();val action=readUTF().take(24);val station=readInt()
    val event=readInt();val eventLeft=value();val power=unit();val fireLeft=value()
    val events=readInt();val note=readUTF().take(80);val noteUntil=readInt();val orderStamp=readInt()
    val chefs=List(readInt().also { require(it in 1..MAX_PLAYERS) }) {
        KitchenChef(x=value(),z=value(),vx=value(),vz=value(),yaw=value(),speed=value(),legPhase=value(),
            distance=value(),carry=readInt(),dash=value(),dashCool=value(),dashYaw=value(),stumble=value(),
            stumbleCool=value(),time=value(),deny=value(),active=readBoolean())
    }
    val orders=List(readInt().also { require(it in 0..MAX_ORDERS+1) }) {
        KitchenOrder(readInt(),readInt().also { k->require(k in 0..3) },value(),value())
    }
    val items=List(readInt().also { require(it in 0..64) }) {
        KitchenItem(id=readInt(),kind=readInt().also { k->require(k in 0..3) },size=value(),x=value(),y=value(),z=value(),
            state=readInt().also { s->require(s in 0..GONE) },stage=readInt().also { s->require(s in 0..BURNT) },
            squash=value(),yaw=value(),shake=value(),chop=readInt(),cook=value(),onStation=readInt())
    }
    val mommy=KitchenMommy(value(),value(),value(),readInt().also { require(it in 0..5) },readBoolean(),value())
    val rat=if(readBoolean()) KitchenRat(value(),value(),value(),readBoolean(),value()) else null
    return KitchenFrame(tick,chefs,me.coerceIn(0,chefs.size-1),items,orders,score,combo,served,stars,timeLeft,over,
        target,action,station,mommy,event,eventLeft,power,rat,fireLeft,events,note,noteUntil,orderStamp)
}

internal class KitchenLink(private val code:String?=null,private val testing:Boolean=false):Closeable {
    val host=code==null
    @Volatile var me=if(host) 0 else -1
    @Volatile var command=KitchenInput()
    @Volatile var invite=""
    @Volatile var error=""
    @Volatile var frame:KitchenFrame?=null
    @Volatile private var previous:KitchenFrame?=null
    @Volatile private var received=0L
    @Volatile private var stopped=false
    @Volatile private var server:ServerSocket?=null
    private val peers=ConcurrentHashMap<Int,KitchenInput>()
    private val sockets=ConcurrentHashMap.newKeySet<Socket>()
    private val slots=Semaphore(3)

    /** Number of guests currently connected (host side). */
    val guestCount:Int get()=peers.size

    /** Smoothly interpolated snapshot for a guest screen. */
    fun display():KitchenFrame? {
        val now=frame ?: return null
        val before=previous ?: return now
        return now.between(before,((System.nanoTime()-received)/1e9f)*60f/maxOf(1,now.tick-before.tick))
    }

    /** Rebuild the last snapshot so the local player index and HUD fields are current. */
    fun view(localMe:Int):KitchenFrame? {
        val f=display() ?: return null
        return f.copy(me=localMe.coerceIn(0,f.chefs.size-1))
    }

    /** Host: one input per chef slot. Missing/disconnected guests are parked with present(id,false). */
    fun controls(world:KitchenWorld,local:KitchenInput):List<KitchenInput> {
        check(host)
        return List(world.players) { id->
            if(id==0) local else {
                val pad=peers[id]
                world.present(id,pad!=null)
                pad ?: KitchenInput()
            }
        }
    }

    fun start()=thread(isDaemon=true,name="Kitchen room") {
        try {
            if(host) listen() else joinRoom(checkNotNull(code))
        } catch(e:Exception) {
            if(!stopped) error=if(host) "Wi-Fi unavailable" else "Room lost or unavailable"
        } finally { close() }
    }

    private fun listen() {
        val ip=if(testing) InetAddress.getByName("127.0.0.1") else
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .sortedByDescending { it.name.startsWith("wlan") }.flatMap { it.inetAddresses.toList() }
                .first { it is Inet4Address && it.isSiteLocalAddress }
        val listener=ServerSocket(0,3,ip);server=listener
        if(stopped) { listener.close();return }
        val key=100000+SecureRandom().nextInt(900000)
        invite="${ip.hostAddress}:${listener.localPort}/$key"
        while(!stopped) {
            val peer=listener.accept()
            if(!slots.tryAcquire()) { peer.close();continue }
            sockets.add(peer)
            thread(isDaemon=true,name="Kitchen peer") {
                var id=-1
                try {
                    peer.tcpNoDelay=true;peer.soTimeout=3600
                    val input=DataInputStream(BufferedInputStream(peer.getInputStream()))
                    val out=DataOutputStream(BufferedOutputStream(peer.getOutputStream()))
                    require(input.readInt()==PROTOCOL && input.readInt()==key)
                    id=(1..3).first { peers.putIfAbsent(it,KitchenInput())==null }
                    out.writeInt(PROTOCOL);out.writeInt(id);out.flush()
                    while(!stopped) {
                        val dx=input.unit();val dz=input.unit()
                        peers[id]=KitchenInput(dx,dz,input.readInt(),input.readInt())
                        val snap=frame
                        out.writeBoolean(snap!=null)
                        if(snap!=null) out.sendFrame(snap)
                        out.flush()
                    }
                } catch(_:Exception) {
                    // An invalid handshake or a departed guest must not interrupt the host.
                } finally {
                    peers.remove(id);sockets.remove(peer);runCatching { peer.close() };slots.release()
                }
            }
        }
    }

    private fun joinRoom(text:String) {
        val pieces=text.trim().split(':','/')
        require(pieces.size==3)
        val octets=pieces[0].split('.').map { it.toInt().also { n->require(n in 0..255) }.toByte() }
        require(octets.size==4)
        val ip=InetAddress.getByAddress(octets.toByteArray())
        require(ip.isSiteLocalAddress || testing && ip.isLoopbackAddress)
        val port=pieces[1].toInt().also { require(it in 1024..65535) }
        val key=pieces[2].toInt().also { require(it in 100000..999999) }
        val socket=Socket();sockets.add(socket)
        if(stopped) { sockets.remove(socket);socket.close();return }
        socket.connect(InetSocketAddress(ip,port),4000)
        socket.tcpNoDelay=true;socket.soTimeout=4500
        val input=DataInputStream(BufferedInputStream(socket.getInputStream()))
        val out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
        out.writeInt(PROTOCOL);out.writeInt(key);out.flush()
        require(input.readInt()==PROTOCOL)
        me=input.readInt().also { require(it in 1..3) }
        while(!stopped) {
            with(command) { out.writeFloat(x);out.writeFloat(z);out.writeInt(action);out.writeInt(dash) }
            out.flush()
            if(input.readBoolean()) {
                val next=input.readFrame()
                if(next.tick!=frame?.tick) { previous=frame;received=System.nanoTime();frame=next }
            }
            Thread.sleep(22)
        }
    }

    override fun close() {
        stopped=true;runCatching { server?.close() }
        for(s in sockets) runCatching { s.close() }
    }
}
