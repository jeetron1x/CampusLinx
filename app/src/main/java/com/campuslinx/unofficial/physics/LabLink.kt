package com.campuslinx.unofficial.physics

import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

private const val PROTOCOL=0x50485901
private fun DataOutputStream.sendFrame(f:LabFrame) {
    writeInt(f.tick);writeInt(f.events);writeUTF(f.note);writeInt(f.hintTime);writeFloat(f.lamp)
    writeBoolean(f.doorOpen);writeBoolean(f.drawerOpen)
    f.targets.forEach(::writeInt);f.actions.forEach(::writeUTF)
    writeInt(f.things.size)
    for(b in f.things) with(b) {
        writeByte(kind.ordinal)
        writeFloat(x);writeFloat(z);writeFloat(w);writeFloat(d);writeFloat(height);writeFloat(mass)
        writeFloat(y);writeFloat(vx);writeFloat(vz);writeFloat(vy);writeFloat(angle)
        writeFloat(stride);writeFloat(stun);writeInt(grip);writeFloat(life)
        writeBoolean(alive);writeBoolean(grounded)
    }
}
private fun DataInputStream.value()=readFloat().also { require(it.isFinite() && it in -1000000f..1000000f) }
private fun DataInputStream.readFrame():LabFrame {
    val time=readInt();val events=readInt();val note=readUTF().take(60);val expiry=readInt();val swing=value()
    val door=readBoolean();val drawer=readBoolean()
    val targets=List(4){ readInt() };val actions=List(4){readUTF().take(16)}
    val bodies=List(readInt().also { require(it in 4..128) }) {
        val kind=Kind.entries.getOrNull(readUnsignedByte()) ?: throw IllegalArgumentException("Bad body kind")
        Body(kind,value(),value(),value(),value(),value(),value(),
            value(),value(),value(),value(),value(),value(),value(),readInt(),value(),readBoolean(),readBoolean())
    }
    require(targets.all { it in -1 until bodies.size })
    return LabFrame(time,bodies,targets,actions,events,note,expiry,swing,door,drawer)
}

// Own protocol, no changes to any mission wire. Guests send inputs only.
internal class LabLink(code:String?=null,testing:Boolean=false):LabTransport<LabFrame>(code,testing,PROTOCOL) {
    override fun encode(out:DataOutputStream,snapshot:LabFrame)=out.sendFrame(snapshot)
    override fun decode(src:DataInputStream)=src.readFrame()
    fun display():LabFrame? {
        val now=frame ?: return null
        val before=previous ?: return now
        return now.between(before,((System.nanoTime()-received)/1e9f)*60f/maxOf(1,now.tick-before.tick))
    }
    fun controls(world:PhysicsWorld,local:Touch):List<Touch> {
        check(host)
        return List(4) { id->
            if(id==0) local else {
                val pad=peers[id]
                world.present(id,pad!=null)
                pad ?: Touch()
            }
        }
    }
}

internal abstract class LabTransport<F:Any>(private val code:String?,private val testing:Boolean,private val protocol:Int,private val maxGuests:Int=3):Closeable {
    @Volatile var accepting=true
    protected abstract fun encode(out:DataOutputStream,snapshot:F)
    protected abstract fun decode(src:DataInputStream):F
    fun playerInput(id:Int)=peers[id]
    val host=code==null
    @Volatile var me=if(host) 0 else -1
    @Volatile var command=Touch()
    @Volatile var invite=""
    @Volatile var error=""
    @Volatile var frame:F?=null
    @Volatile protected var previous:F?=null
    @Volatile protected var received=0L
    @Volatile private var stopped=false
    @Volatile private var server:ServerSocket?=null
    protected val peers=ConcurrentHashMap<Int,Touch>()
    private val sockets=ConcurrentHashMap.newKeySet<Socket>()
    private val slots=Semaphore(maxGuests)
    fun start()=thread(isDaemon=true,name="Physics room") {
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
        val listener=ServerSocket(0,maxGuests,ip);server=listener
        if(stopped) { listener.close();return }
        val key=100000+SecureRandom().nextInt(900000)
        invite="${ip.hostAddress}:${listener.localPort}/$key"
        while(!stopped) {
            val peer=listener.accept()
            if(!accepting || !slots.tryAcquire()) {peer.close();continue}
            sockets.add(peer)
            thread(isDaemon=true,name="Physics peer") {
                var id=-1
                try {
                    peer.tcpNoDelay=true;peer.soTimeout=3600
                    val input=DataInputStream(BufferedInputStream(peer.getInputStream()))
                    val out=DataOutputStream(BufferedOutputStream(peer.getOutputStream()))
                    require(input.readInt()==protocol && input.readInt()==key)
                    synchronized(peers) {
                        require(accepting)
                        id=(1..maxGuests).first { peers.putIfAbsent(it,Touch())==null }
                    }
                    out.writeInt(protocol);out.writeInt(id);out.flush()
                    while(!stopped) {
                        val dx=input.value();val dz=input.value()
                        require(dx in -1f..1f && dz in -1f..1f)
                        peers[id]=Touch(dx,dz,input.readInt(),input.readInt(),input.readInt())
                        val snap=frame
                        out.writeBoolean(snap!=null)
                        if(snap!=null) encode(out,snap)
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
        out.writeInt(protocol);out.writeInt(key);out.flush()
        require(input.readInt()==protocol)
        me=input.readInt().also { require(it in 1..maxGuests) }
        while(!stopped) {
            with(command) {
                out.writeFloat(x);out.writeFloat(z);out.writeInt(use);out.writeInt(toss);out.writeInt(dash)
            }
            out.flush()
            if(input.readBoolean()) {
                val next=decode(input)
                if(next!=frame) { previous=frame;received=System.nanoTime();frame=next }
            }
            Thread.sleep(if(maxGuests>3) 32 else 22)
        }
    }
    override fun close() {
        stopped=true;runCatching { server?.close() }
        for(s in sockets) runCatching { s.close() }
    }
}
