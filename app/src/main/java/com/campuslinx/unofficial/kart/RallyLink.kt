package com.campuslinx.unofficial.kart

import com.campuslinx.unofficial.physics.LabTransport
import java.io.*

internal class RallyLink(code:String?=null,test:Boolean=false,relay:String=""):LabTransport<Grid>(code,test,0x4b54010d,relay=relay) {
    override fun encode(out:DataOutputStream,snapshot:Grid)=with(out) {
        with(snapshot){
            writeInt(mode.ordinal);writeInt(track);writeFloat(time);writeInt(charge);writeInt(need);writeInt(count);writeInt(start);writeInt(tick)
            for(p in cars)with(p) {
                writeBoolean(human);writeInt(body)
                writeFloat(s);writeFloat(x);writeFloat(speed);writeFloat(sideways);writeFloat(steer);writeFloat(slide)
                writeFloat(turbo);writeFloat(shield);writeFloat(hit);writeFloat(air);writeFloat(vy)
                writeFloat(finish);writeInt(points);writeInt(event);writeInt(cue);writeBoolean(braking);writeBoolean(drifting)
                writeFloat(landing);writeInt(collected)
            }
        }
    }
    override fun decode(src:DataInputStream)=with(src) {
        fun f()=readFloat().also {require(it.isFinite() && it in -1000000f..1000000f)}
        val mode=RaceMode.entries.getOrNull(readInt()) ?: throw IllegalArgumentException("Bad race mode")
        val track=readInt().also {require(it in courses.indices)}
        val time=f();val charge=readInt();val need=readInt();val count=readInt();val start=readInt();val tick=readInt()
        val cars=List(4){Driver(it,readBoolean(),readInt().also {b->require(b in bodies.indices)},
            f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),readInt(),readInt(),readInt(),readBoolean(),readBoolean(),f(),readInt())}
        Grid(mode,track,time,cars,charge,need,count,start,tick)
    }
    override fun timeOf(snapshot:Grid)=snapshot.tick/60f
    fun smooth():Grid? {
        val pair=stream.sample() ?:return frame
        val a=pair.a; val b=pair.b
        if(a.mode!=b.mode || b.mode!=RaceMode.LIVE || b.tick<=a.tick || a.start!=b.start)return b
        val mix=pair.ratio
        fun blend(x:Float,y:Float)=x+(y-x)*mix
        return b.copy(time=blend(a.time,b.time),cars=b.cars.map { q->
            val p=a.cars[q.id];q.copy(s=blend(p.s,q.s),x=blend(p.x,q.x),air=blend(p.air,q.air),steer=blend(p.steer,q.steer),speed=blend(p.speed,q.speed),slide=blend(p.slide,q.slide))
        })
    }
}
