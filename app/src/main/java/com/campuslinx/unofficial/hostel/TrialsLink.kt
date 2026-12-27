package com.campuslinx.unofficial.hostel

import com.campuslinx.unofficial.physics.LabTransport
import java.io.*

internal class TrialsLink(code:String?=null,test:Boolean=false,relay:String=""):LabTransport<MatchFrame>(code,test,0x4853020c,MAX_PLAYERS-1,relay=relay) {
    override fun encode(out:DataOutputStream,snapshot:MatchFrame)=with(out) {
        with(snapshot) {
            writeInt(mode.ordinal);writeInt(game.ordinal);writeFloat(t);writeFloat(countdown);writeBoolean(practice)
            writeInt(wave);writeInt(number);writeInt(pattern);writeFloat(tension)
            writeUTF(note);writeFloat(noteUntil);writeInt(event);writeInt(cue);writeInt(seq);writeInt(winner)
            for(p in players) with(p) {
                writeFloat(x);writeFloat(y);writeFloat(z);writeFloat(vx);writeFloat(vy);writeFloat(vz)
                writeFloat(face);writeFloat(stride);writeBoolean(active);writeBoolean(done);writeFloat(hit)
                writeInt(square);writeInt(target);writeFloat(progress);writeFloat(boost);writeInt(transition);writeInt(choice);writeBoolean(outOfPlay);writeInt(side)
            }
        }
    }
    override fun decode(src:DataInputStream)=with(src) {
        fun f()=readFloat().also { require(it.isFinite() && it in -1000000f..1000000f) }
        val mode=Phase.entries.getOrNull(readInt()) ?: throw IllegalArgumentException("Bad phase")
        val game=Round.entries.getOrNull(readInt()) ?: throw IllegalArgumentException("Bad round")
        val t=f();val countdown=f();val practice=readBoolean()
        val wave=readInt();val number=readInt();val pattern=readInt();val tension=f()
        val note=readUTF().take(64);val until=f();val event=readInt();val cue=readInt();val seq=readInt();val winner=readInt().also { require(it in -1 until MAX_PLAYERS) }
        val players=List(MAX_PLAYERS){ Runner(it,f(),f(),f(),f(),f(),f(),f(),f(),readBoolean(),readBoolean(),f(),
            readInt(),readInt(),f(),f(),readInt(),readInt(),readBoolean(),readInt()) }
        MatchFrame(mode,game,t,countdown,practice,players,wave,number,pattern,tension,note,until,event,cue,seq,winner)
    }
    override fun timeOf(snapshot:MatchFrame)=snapshot.seq/60f
    fun smooth():MatchFrame? {
        val pair=stream.sample() ?:return frame
        val prev=pair.a; val next=pair.b
        if(next.mode!=Phase.LIVE || next.mode!=prev.mode || next.game!=prev.game || next.wave!=prev.wave)return next
        val a=pair.ratio
        return next.copy(players=next.players.map { p->
            val start=prev.players[p.id]
            p.copy(x=p.x*a+start.x*(1-a),y=p.y*a+start.y*(1-a),z=p.z*a+start.z*(1-a),face=com.campuslinx.unofficial.lobby.blendAngle(start.face,p.face,a),stride=com.campuslinx.unofficial.lobby.blendAngle(start.stride,p.stride,a))
        })
    }
}
