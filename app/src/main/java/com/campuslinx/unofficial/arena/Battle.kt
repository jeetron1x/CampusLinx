package com.campuslinx.unofficial.arena

import com.campuslinx.unofficial.physics.LabTransport
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.*

internal val signatures=listOf("Solar fang","Tidal spiral","Thorn crown","Storm break","Flare rush","Star shower","Honey burst","Moonfall")
internal val hues=intArrayOf(0xfff9ae3d.toInt(),0xff549bff.toInt(),0xff92dc53.toInt(),0xffdde7ff.toInt(),
    0xffff5430.toInt(),0xffffd574.toInt(),0xffff7688.toInt(),0xff9eaaff.toInt())
internal val hpMax=intArrayOf(104,112,122,100,102,106,118,108)
private val speed=intArrayOf(7,5,2,8,6,4,3,5)
internal val moves=listOf("Strike","Pierce","Ward","Signature")
internal fun cost(m:Int)=when(m){1->1;3->3;else->0}
internal const val CONTACT=.68f
internal const val BEAT=1.42f
internal const val CLOCK=14f
internal data class RingFrame(
    val left:Int,val right:Int,val hpA:Int,val hpB:Int,val powerA:Int,val powerB:Int,
    val turn:Int,val phase:Int,val elapsed:Float,val actor:Int,val move:Int,
    val damage:Int,val block:Boolean,val locked:Int,val winner:Int
) {
    fun id(i:Int)=if(i==0) left else right
    fun hp(i:Int)=if(i==0) hpA else hpB
    fun power(i:Int)=if(i==0) powerA else powerB
    val casting get()=phase==1 || phase==2
    val impact get()=casting && elapsed>=CONTACT
}

// Phase -1 entrance, 0 hidden choices, 1 and 2 strikes, 3 finish.
// Only the host resolves moves. A guest can submit one move for the current turn.
internal class Battle(val a:Int,val b:Int) {
    private val ids=intArrayOf(a,b)
    private val hp=IntArray(2){hpMax[ids[it]]}
    private val power=intArrayOf(1,1)
    private val chosen=intArrayOf(-1,-1)
    private val guarded=booleanArrayOf(false,false)
    private var actor=0
    private var damage=0
    private var block=false
    private var t=0f
    private var phase=-1
    private var turn=1
    private var winner=-1
    fun choose(side:Int,round:Int,move:Int):Boolean {
        if(phase!=0 || side !in 0..1 || turn!=round || move !in 0..3 || chosen[side]!=-1 ||
            power[side]<cost(move) || (move==2 && guarded[side]))return false
        chosen[side]=move
        return true
    }
    fun ai() {
        if(phase!=0||chosen[1]!=-1||t<.56f)return
        val m=when {
            power[1]>=3 -> 3
            !guarded[1] && (power[0]>=3 || (turn+b)%4==0) -> 2
            power[1]>0 && (turn+b)%3==0 -> 1
            else -> 0
        }
        choose(1,turn,m)
    }
    private fun attack() {
        val m=chosen[actor]
        block=chosen[1-actor]==2 && m!=1 && m!=2
        val bonus=when(ids[actor]) {0,4->3;2,6->0;else->1}
        val raw=when(m){0->15+bonus;1->if(chosen[1-actor]==2) 32 else 22;3->39+bonus;else->0}
        damage=if(block)raw/4 else raw
        t=0f
    }
    fun step(delta:Float):RingFrame {
        val old=t
        t+=delta.coerceIn(0f,.12f)
        when(phase){
            -1->if(t>=1.45f){phase=0;t=0f}
            0->{
                if(t>=CLOCK) for(i in 0..1) if(chosen[i]<0)chosen[i]=0
                if(chosen.all {it>=0}){
                    fun priority(i:Int)=speed[ids[i]]+when(chosen[i]){2->30;0->10;else->0}
                    actor=when {priority(0)>priority(1)->0;priority(1)>priority(0)->1;else->(turn+1)%2}
                    phase=1;attack()
                }
            }
            1,2->{
                if(old<CONTACT && t>=CONTACT){
                    val m=chosen[actor]
                    val victim=1-actor
                    hp[victim]=max(0,hp[victim]-damage)
                    power[actor]=(power[actor]-cost(m)+when(m){0->1;2->2;else->0}).coerceIn(0,3)
                    if(m==3 && !block){
                        if(ids[actor] in listOf(2,6))hp[actor]=min(hpMax[ids[actor]],hp[actor]+9)
                        if(ids[actor]==1||ids[actor]==7)power[actor]=1
                    }
                    if(hp[victim]==0)winner=actor
                }
                if(t>=BEAT){
                    if(winner>=0){phase=3;t=0f}
                    else if(phase==1){phase=2;actor=1-actor;attack()}
                    else {
                        for(i in 0..1)guarded[i]=chosen[i]==2
                        phase=0;t=0f;turn++;chosen.fill(-1)
                    }
                }
            }
        }
        val lock=(if(chosen[0]>=0)1 else 0)+(if(chosen[1]>=0)2 else 0)+(if(guarded[0])4 else 0)+(if(guarded[1])8 else 0)
        return RingFrame(a,b,hp[0],hp[1],power[0],power[1],turn,phase,t,actor,chosen[actor],damage,block,lock,winner)
    }
}

internal class RingLink(code:String?=null,testing:Boolean=false,relay:String=""):LabTransport<RingFrame>(code,testing,0x52494e01,1,relay=relay) {
    override fun encode(out:DataOutputStream,snapshot:RingFrame)=with(snapshot) {
        with(out) {
            writeByte(left);writeByte(right);writeByte(hpA);writeByte(hpB)
            writeByte(powerA);writeByte(powerB);writeInt(turn);writeByte(phase);writeFloat(elapsed)
            writeByte(actor);writeByte(if(casting)move else -1);writeByte(damage)
            writeBoolean(block);writeByte(locked);writeByte(winner)
        }
    }
    override fun decode(src:DataInputStream)=with(src) {
        fun byte(r:IntRange)=readByte().toInt().also {require(it in r)}
        RingFrame(byte(0..7),byte(0..7),byte(0..122),byte(0..122),byte(0..3),byte(0..3),
            readInt().also {require(it>0)},byte(-1..3),readFloat().also {require(it.isFinite() && it>=0f)},
            byte(0..1),byte(-1..3),byte(0..50),readBoolean(),byte(0..15),byte(-1..1))
            .also { require((!it.casting || it.move>=0) && (it.phase!=3 || it.winner>=0)) }
    }
}
