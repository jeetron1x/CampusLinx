package com.campuslinx.unofficial.depot

import com.campuslinx.unofficial.physics.LabTransport
import java.io.*

internal class DepotLink(code:String?=null,test:Boolean=false,relay:String=""):LabTransport<TrainFrame>(code,test,0x44540701,relay=relay) {
    override fun encode(out:DataOutputStream,snapshot:TrainFrame)=with(out) {
        with(snapshot) {
            writeInt(mode.ordinal);writeBoolean(rail);writeFloat(time)
            for(p in crew) with(p) {
                writeBoolean(active)
                writeFloat(x);writeFloat(z);writeFloat(yaw);writeFloat(pitch)
                writeFloat(stride);writeFloat(sprint);writeFloat(pulse);writeFloat(scare);writeFloat(fallen)
                writeFloat(grace);writeFloat(vx);writeFloat(vz);writeInt(focus);writeFloat(action);writeInt(hint);writeInt(guide)
            }
            writeFloat(mx);writeFloat(mz);writeFloat(angle);writeBoolean(chase);writeFloat(stun)
            writeInt(flags);writeInt(dial);writeInt(code);writeInt(taps);writeFloat(alarm)
            writeInt(signal);writeInt(sound);writeUTF(note);writeFloat(until)
        }
    }
    override fun decode(src:DataInputStream)=with(src) {
        fun f()=readFloat().also {require(it.isFinite() && it in -1000000f..1000000f)}
        val mode=Mode.entries.getOrNull(readInt()) ?: throw IllegalArgumentException("Bad mode")
        val rail=readBoolean();val t=f()
        val crew=List(4){Explorer(it,readBoolean(),f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),f(),readInt(),f(),readInt(),readInt())}
        TrainFrame(mode,rail,t,crew,f(),f(),f(),readBoolean(),f(),readInt(),readInt(),readInt(),readInt(),f(),readInt(),readInt(),readUTF().take(60),f())
    }
    override fun timeOf(snapshot:TrainFrame)=snapshot.time
    fun smooth(yaw:Float,pitch:Float):TrainFrame? {
        val pair=stream.sample() ?:return frame
        val a=pair.a; val b=pair.b
        if(b.mode!=a.mode || b.time<=a.time)return b
        val mix=pair.ratio
        fun lerp(x:Float,y:Float)=x+(y-x)*mix
        return b.copy(mx=lerp(a.mx,b.mx),mz=lerp(a.mz,b.mz),crew=b.crew.map {
            val p=a.crew[it.id]
            it.copy(x=lerp(p.x,it.x),z=lerp(p.z,it.z),yaw=if(it.id==me)yaw else com.campuslinx.unofficial.lobby.blendAngle(p.yaw,it.yaw,mix),pitch=if(it.id==me)pitch else lerp(p.pitch,it.pitch),stride=lerp(p.stride,it.stride))
        })
    }
}
