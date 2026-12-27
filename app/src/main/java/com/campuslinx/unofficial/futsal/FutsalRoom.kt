package com.campuslinx.unofficial.futsal

import java.io.*
import java.net.*
import com.campuslinx.unofficial.lobby.*
import kotlin.concurrent.thread

// A single teammate on trusted Wi-Fi or relay. Only the host simulates collisions and awards goals.
internal class FutsalRoom(val hosting:Boolean,private val code:String="",private val loopback:Boolean=false,private val relay:String=""):Closeable {
    @Volatile var invite=""
    @Volatile var error=""
    @Volatile var connected=false
    @Volatile var state:Match?=null
    private val stream=GuestFrames<Match>()
    fun display():Match? {
        val pair=stream.sample() ?:return state
        val a=pair.a;val b=pair.b;val t=pair.ratio
        if(a===b || a.count!=b.count || a.hero!=b.hero || a.home!=b.home || a.away!=b.away ||
            a.waiting!=b.waiting || b.end || state?.end==true)return state
        fun mix(x:Float,y:Float)=x+(y-x)*t
        val game=Match(b.count,b.hero)
        b.human.copyInto(game.human)
        game.owner=b.owner;game.home=b.home;game.away=b.away
        game.remaining=mix(a.remaining,b.remaining);game.stoppage=mix(a.stoppage,b.stoppage)
        game.lastGoal=b.lastGoal;game.waiting=b.waiting;game.sound=b.sound;game.effect=b.effect
        game.ball=b.ball.copy(x=mix(a.ball.x,b.ball.x),z=mix(a.ball.z,b.ball.z),
            y=mix(a.ball.y,b.ball.y),rotation=blendAngle(a.ball.rotation,b.ball.rotation,t))
        for(i in game.team.indices){
            val p=a.team[i];val q=b.team[i]
            with(game.team[i]){
                x=mix(p.x,q.x);z=mix(p.z,q.z);vx=mix(p.vx,q.vx);vz=mix(p.vz,q.vz)
                angle=blendAngle(p.angle,q.angle,t);stride=blendAngle(p.stride,q.stride,t)
                energy=q.energy;kick=mix(p.kick,q.kick);slide=mix(p.slide,q.slide)
                cooldown=q.cooldown;dive=mix(p.dive,q.dive)
            }
        }
        return game
    }
    @Volatile var input=Pad()
    @Volatile private var closed=false
    @Volatile private var peer:Socket?=null
    @Volatile private var server:RoomListener?=null
    private val protocol=0x46555401
    fun start()=thread(isDaemon=true,name="Futsal Wi-Fi") {
        try {
            val key:Int
            val src:DataInputStream
            val out:DataOutputStream
            if(hosting) {
                val listener=RoomListener(loopback,2,relay);server=listener
                if(closed) { listener.close();return@thread }
                key=listener.key
                invite=listener.invite
                var accepted:Socket?=null
                var inStream:DataInputStream?=null
                var outStream:DataOutputStream?=null
                while(!closed && accepted==null) {
                    val candidate=listener.accept()
                    try {
                        candidate.soTimeout=5000;candidate.tcpNoDelay=true
                        val cIn=DataInputStream(BufferedInputStream(candidate.getInputStream()))
                        val cOut=DataOutputStream(BufferedOutputStream(candidate.getOutputStream()))
                        if(cIn.readInt()==protocol && cIn.readInt()==key) {
                            cOut.writeInt(protocol);cOut.flush()
                            accepted=candidate;inStream=cIn;outStream=cOut
                        } else {
                            runCatching { candidate.close() }
                        }
                    } catch(_:Exception) {
                        runCatching { candidate.close() }
                    }
                }
                listener.close()
                if(closed || accepted==null) return@thread
                peer=accepted;src=checkNotNull(inStream);out=checkNotNull(outStream)
            } else {
                val socket=LobbyNet.connect(code,loopback);peer=socket
                if(closed) { socket.close();return@thread }
                key=code.substringAfterLast('/').toInt()
                socket.soTimeout=5000;socket.tcpNoDelay=true
                src=DataInputStream(BufferedInputStream(socket.getInputStream()))
                out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                out.writeInt(protocol);out.writeInt(key);out.flush()
                require(src.readInt()==protocol)
            }
            connected=true
            if(hosting) {
                while(!closed) {
                    input=Pad(src.unit(),src.unit(),src.readBoolean(),src.readInt(),src.unit().coerceAtLeast(0f))
                    val m=state
                    out.writeBoolean(m!=null)
                    if(m!=null) synchronized(m) { out.snapshot(m) }
                    out.flush()
                }
            } else {
                var clock=0f
                guestStream(checkNotNull(peer),{closed},{
                    with(input) { out.writeFloat(x);out.writeFloat(z);out.writeBoolean(run);out.writeInt(action);out.writeFloat(charge) }
                    out.flush()
                }){
                    if(src.readBoolean()){
                        val next=src.snapshot()
                        val old=state
                        if(old!=null) {
                            val step=maxOf(old.remaining-next.remaining,old.stoppage-next.stoppage)
                            clock+=if(step in .001f.. .7f)step else .05f
                        }
                        stream.offer(next,clock)
                        state=next
                    }
                    true
                }
            }
        } catch(e:Exception) {
            if(!closed && state?.end!=true) error=if(connected) "Teammate disconnected" else "Check connection and scan again"
        } finally { connected=false;close() }
    }
    private fun DataInputStream.unit()=readFloat().also { require(it in -1f..1f) }
    private fun DataInputStream.num()=readFloat().also { require(it in -1000000f..1000000f) }
    private fun DataOutputStream.snapshot(m:Match)=with(m) {
        writeInt(count);writeInt(hero);writeInt(human[0]);writeInt(human[1]);writeInt(owner)
        writeInt(home);writeInt(away);writeFloat(remaining);writeFloat(stoppage)
        writeInt(lastGoal);writeBoolean(waiting);writeBoolean(end);writeInt(sound);writeInt(effect)
        with(ball) { writeFloat(x);writeFloat(z);writeFloat(y);writeFloat(rotation) }
        for(p in team) with(p) {
            writeFloat(x);writeFloat(z);writeFloat(vx);writeFloat(vz);writeFloat(angle)
            writeFloat(stride);writeFloat(energy);writeFloat(kick);writeFloat(slide);writeFloat(cooldown);writeFloat(dive)
        }
    }
    private fun DataInputStream.snapshot():Match {
        val m=Match(readInt(),readInt())
        with(m) {
            for(i in 0..1) human[i]=readInt().also { require(it in 0 until count-1) }
            owner=readInt().also { require(it in -1 until team.size) }
            home=readInt();away=readInt();remaining=num();stoppage=num()
            lastGoal=readInt();waiting=readBoolean();end=readBoolean();sound=readInt();effect=readInt()
            ball=BallState(num(),num(),num(),rotation=num())
            for(p in team) with(p) {
                x=num();z=num();vx=num();vz=num();angle=num();stride=num();energy=num()
                kick=num();slide=num();cooldown=num();dive=num()
            }
        }
        return m
    }
    override fun close() {
        closed=true
        runCatching { peer?.close() };runCatching { server?.close() }
    }
}
