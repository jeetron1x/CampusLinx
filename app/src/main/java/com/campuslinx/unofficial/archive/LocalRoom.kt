package com.campuslinx.unofficial.archive

import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

private fun DataOutputStream.pos(p:Pos){writeFloat(p.x);writeFloat(p.z)}
private fun DataInputStream.number()=readFloat().also { require(it.isFinite() && it in -1000000f..1000000f) }
private fun DataInputStream.pos()=Pos(number(),number())
private val Mission.agile get()=this==Mission.STAGE || this==Mission.FLOOR7
private fun DataOutputStream.state(s:Scene) {
    writeInt(s.players.size)
    for(e in s.players) {
        writeInt(e.id);pos(e.pos);writeFloat(e.yaw);writeFloat(e.stride);writeFloat(e.pace)
        writeFloat(e.crouch);writeFloat(e.grace);writeFloat(e.recovery)
        if(s.work?.mission?.extended==true) {
            writeFloat(e.altitude);writeFloat(e.vertical);writeInt(e.checkpoint);writeFloat(e.travel);writeFloat(e.lane)
            if(s.work.mission.agile) { writeFloat(e.ability);writeFloat(e.exposure) }
        }
    }
    writeInt(s.mask);writeFloat(s.gate);pos(s.guard);writeFloat(s.facing);writeInt(s.alert)
    writeFloat(s.clock);writeBoolean(s.won);writeInt(s.ping);writeFloat(s.pingTime)
    writeBoolean(s.hunting);writeFloat(s.windup);writeFloat(s.burst)
    s.work?.let { w ->
        writeInt(w.seed);w.hands.forEach { writeInt(it) }
        writeInt(w.progress);writeInt(w.sequence);writeInt(w.lever);writeInt(w.operator)
        writeFloat(w.timer);writeBoolean(w.fault);writeFloat(w.notice);writeInt(w.ready)
        if(w.mission.extended) with(w.world) {
            writeBoolean(complete);writeFloat(counter);writeFloat(momentum);towers.forEach { writeInt(it) }
            writeInt(armor);writeFloat(waveTime);writeFloat(cooldown);writeInt(winner);writeBoolean(started)
            if(w.mission==Mission.FORT) {
                writeBoolean(siege!=null)
                siege?.let { defense ->
                    for(a in defense.lanes) {
                        writeInt(a.hp);writeFloat(a.z);writeFloat(a.speed)
                        writeFloat(a.reload);writeFloat(a.bolt);writeFloat(a.hit)
                    }
                    for(b in defense.shots) { writeInt(b.lane);writeFloat(b.z);writeFloat(b.reload) }
                    writeFloat(defense.rest)
                }
            }
        }
        // After Hours 2.0 sends the race clock statistics after the shared world.
        if(w.mission==Mission.RACE) with(w.race) {
            lapStart.forEach { writeFloat(it) };lastLap.forEach { writeFloat(it) }
            bestLap.forEach { writeFloat(it) };finishTime.forEach { writeFloat(it) }
            laps.forEach { writeInt(it) };hits.forEach { writeInt(it) }
            lapHits.forEach { writeInt(it) };cleanLaps.forEach { writeInt(it) }
            writeFloat(endsAt);writeInt(order.size);order.forEach { writeInt(it) }
            w.street?.scores?.forEach { r ->
                writeInt(r.points);writeInt(r.combo);writeInt(r.best);writeInt(r.passes);writeInt(r.hits)
                writeFloat(r.until);writeFloat(r.charge);writeInt(r.gain);writeBoolean(r.boosting)
            }
        }
    }
}
private fun DataInputStream.state(mission:Mission,express:Boolean):Scene {
    val n=readInt()
    require(n in 1..4)
    val players=List(n) {
        val id=readInt()
        require(id in 0..3)
        val player=Explorer(id,pos(),number(),number(),number(),number(),number(),number())
        if(mission.extended) player.copy(altitude=number(),vertical=number(),checkpoint=readInt().also { require(it in 0..(if(express) 5 else 4)) },
            travel=number(),lane=number(),ability=if(mission.agile) number() else 0f,
            exposure=if(mission.agile) number() else 0f) else player
    }
    return Scene(players,readInt(),number(),pos(),number(),readInt(),number(),readBoolean(),readInt(),number(),
        readBoolean(),number(),number(),if(mission==Mission.ARCHIVE) null else {
            fun field(range:IntRange)=readInt().also { require(it in range) }
            Work(mission,field(0..5),List(4) { field(0..4) },field(0..if(mission==Mission.ECHO || mission.extended) 15 else 4),field(0..6),
                field(-1..8),field(-1..3),number(),readBoolean(),number(),field(0..15),
                if(!mission.extended) World() else World(readBoolean(),number(),number(),List(3){ field(0..2) },
                    field(0..3),number(),number(),field(-1..3),readBoolean(),
                    if(mission==Mission.FORT && readBoolean()) Siege(
                        List(3){ Assault(field(0..12),number(),number(),number(),number(),number()) },
                        List(4){ ShotState(field(-1..2),number(),number()) },number()) else null),
                if(mission!=Mission.RACE) Race() else {
                    fun times()=List(4){ number().also { v -> require(v>=0f) } }
                    fun counts(max:Int)=List(4){ field(0..max) }
                    val lapStart=times();val lastLap=times();val bestLap=times();val finishTime=times()
                    val laps=counts(LAPS);val hits=counts(9999);val lapHits=counts(9999);val cleanLaps=counts(LAPS)
                    val endsAt=number()
                    val size=readInt().also { require(it in 0..4) }
                    val order=List(size){ field(0..3) }
                    require(order.distinct().size==order.size)
                    Race(lapStart,lastLap,bestLap,finishTime,laps,hits,lapHits,cleanLaps,order,endsAt)
                },if(!express) null else Expressway(List(4) {
                    RunScore(field(0..5000000),field(0..8),field(0..8),field(0..5000),field(0..5000),
                        number(),number().also { require(it in 0f..1f) },field(0..2000),readBoolean())
                }))
        })
}

// Stop movement on missing input well before the network timeout. Preserve the
// last look direction, stance and event counters so a stall cannot replay a tap.
internal data class Received(val input:Input,val at:Long=System.nanoTime()) {
    fun current(now:Long)=if(now-at>300_000_000L) input.copy(move=Pos(),run=false) else input
}

private class Peer {
    @Volatile var latest=Received(Input())
    var spawned=false
}

// Opt-in game traffic only. No portal data, Firebase credentials or player names.
// TCP transports only transient input and world snapshots on a trusted local network.
internal class LocalRoom(private val host:Boolean,private val address:String="",private val test:Boolean=false,
                         private val mission:Mission=Mission.ARCHIVE,private val express:Boolean=false):Closeable {
    // Keep the original Archive format. Each additional game has its own handshake.
    // After Hours 2.0 (steered cars + Race statistics) bumps its own protocol so old and new builds refuse each other cleanly.
    private val protocol=0x434C0000+mission.wire+if(express) 0x0300 else if(mission==Mission.RACE) 0x0100
        else if(mission.agile || mission==Mission.FORT || mission==Mission.ORBIT) 0x0400 else 0
    private val pool=Executors.newCachedThreadPool()
    private val stopped=AtomicBoolean()
    private val peers=mutableMapOf<Int,Peer>()
    val connectedGuests get()=synchronized(peers) { peers.size }
    private val sockets=ConcurrentHashMap.newKeySet<Socket>()
    private val slots=Semaphore(3)
    @Volatile private var server:ServerSocket?=null
    @Volatile var invite=""
    @Volatile var error=""
    @Volatile var me=if(host)0 else -1
    @Volatile var controls=Input()
    @Volatile var frame:Scene?=null
    private val core=Archive(mission,express)

    fun start() {
        pool.execute {
            try {
                if(host) listen() else connect()
            } catch (_:Exception) {
                if(!stopped.get()) error=if(host) "Use the same Wi-Fi network or hotspot."
                    else if(me>0) "Lost connection to the host. Rejoin if the room is still open."
                    else "Room unavailable. Check the code and Wi-Fi."
            }
        }
    }
    private fun listen() {
        val ip=if(test) InetAddress.getByName("127.0.0.1") else
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .sortedByDescending { it.name.startsWith("wlan") }.flatMap { it.inetAddresses.toList() }
                .first { it is Inet4Address && it.isSiteLocalAddress }
        val listener=ServerSocket(0,3,ip)
        server=listener
        if(stopped.get()) { listener.close();return }
        val key=100000+SecureRandom().nextInt(900000)
        invite="${ip.hostAddress}:${listener.localPort}/$key"
        while(!stopped.get()) {
            val socket=listener.accept()
            if(!slots.tryAcquire()) { socket.close();continue }
            sockets.add(socket)
            if(stopped.get()) { sockets.remove(socket);socket.close();slots.release();return }
            pool.execute {
                var id=-1
                try {
                    socket.soTimeout=4500;socket.tcpNoDelay=true
                    val src=DataInputStream(socket.getInputStream())
                    val out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    if(src.readInt()!=protocol || src.readInt()!=key) return@execute
                    val peer=Peer()
                    synchronized(peers) {
                        if(frame?.won==true || (express && frame?.work?.world?.started==true)) return@execute
                        id=(1..3).first { !peers.containsKey(it) }
                        peers[id]=peer
                    }
                    out.writeInt(protocol);out.writeInt(id);out.flush()
                    while(!stopped.get()) {
                        peer.latest=Received(Input(src.pos().limit(),src.number()%6.2831855f,src.readBoolean(),src.readBoolean(),src.readInt(),src.readInt(),
                            if(mission==Mission.ARCHIVE) 0 else src.readInt(),mission!=Mission.ARCHIVE && src.readBoolean()))
                        Thread.sleep(32)
                        val s=synchronized(peers) { if(peer.spawned) frame else null }
                        out.writeBoolean(s!=null)
                        if(s!=null) out.state(s)
                        out.flush()
                        if(s?.won==true) break
                    }
                } catch (_:Exception) {
                    // A departing guest never ends the host's game.
                } finally {
                    if(id>=0) synchronized(peers) { peers.remove(id) }
                    sockets.remove(socket);runCatching { socket.close() };slots.release()
                }
            }
        }
    }
    private fun connect() {
        val pieces=address.trim().split(':','/')
        require(pieces.size==3)
        val bytes=pieces[0].split('.').map { it.toInt().also { n->require(n in 0..255) }.toByte() }
        require(bytes.size==4)
        val ip=InetAddress.getByAddress(bytes.toByteArray())
        require(ip.isSiteLocalAddress || (test && ip.isLoopbackAddress))
        val port=pieces[1].toInt()
        require(port in 1024..65535)
        val key=pieces[2].toInt()
        require(key in 100000..999999)
        Socket().use { socket ->
            sockets.add(socket)
            if(stopped.get()) return
            socket.connect(InetSocketAddress(ip,port),3500)
            socket.soTimeout=5000;socket.tcpNoDelay=true
            val src=DataInputStream(socket.getInputStream())
            val out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
            out.writeInt(protocol);out.writeInt(key);out.flush()
            require(src.readInt()==protocol)
            me=src.readInt().also { require(it in 1..3) }
            while(!stopped.get()) {
                val c=controls
                out.pos(c.move);out.writeFloat(c.yaw);out.writeBoolean(c.run);out.writeBoolean(c.sneak)
                out.writeInt(c.action);out.writeInt(c.ping)
                if(mission!=Mission.ARCHIVE) { out.writeInt(c.pass);out.writeBoolean(c.ready) }
                out.flush()
                if(src.readBoolean()) {
                    frame=src.state(mission,express)
                    if(frame?.won==true) return
                }
            }
        }
    }
    fun tick(dt:Float,inp:Input):Scene? {
        controls=inp
        if(host) synchronized(peers) {
            if(frame?.won==true) return frame
            val now=System.nanoTime()
            val commands=mutableMapOf(0 to inp)
            for(i in 1..3) {
                val peer=peers[i]
                // A new socket can reuse a departed slot between consecutive ticks.
                if(peer==null || !peer.spawned) core.remove(i)
                if(peer==null) continue
                if(!peer.spawned) { core.join(i);peer.spawned=true }
                val current=peer.latest.current(now)
                commands[i]=if(express && now-peer.latest.at>300_000_000L) current.copy(sneak=false) else current
            }
            frame=core.update(dt,commands)
        }
        return frame
    }
    override fun close() {
        stopped.set(true)
        runCatching { server?.close() }
        sockets.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }
}
