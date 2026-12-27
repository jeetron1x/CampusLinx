package com.campuslinx.unofficial.archive

import android.content.Context
import android.media.SoundPool
import com.campuslinx.unofficial.R
import kotlin.math.*

// Compare simulation frames, so a repeated network snapshot or a recomposition can't replay a cue.
internal class RoomFoley(context:Context,private val pool:SoundPool,private val step:Int) {
    private val impact=pool.load(context,R.raw.game_impact,1)
    private val lock=pool.load(context,R.raw.game_lock,1)
    private val jet=pool.load(context,R.raw.game_jet,1)
    private val pass=pool.load(context,R.raw.game_pass,1)
    private val surge=pool.load(context,R.raw.game_surge,1)
    private fun play(sound:Int,volume:Float,rate:Float=1f,pan:Float=0f) {
        pool.play(sound,volume*(1f-max(pan,0f)),volume*(1f+min(pan,0f)),1,0,rate)
    }
    fun tick(prev:Scene,next:Scene,id:Int) {
        if(next.clock<=prev.clock) return
        val p=next.players.find { it.id==id } ?: return
        val before=prev.players.find { it.id==id } ?: return
        val w=next.work
        val old=prev.work
        if(w?.mission==Mission.RACE) {
            val s=w.street?.scores?.get(id) ?: return
            val last=old?.street?.scores?.get(id) ?: return
            if(s.passes>last.passes) play(pass,.85f,.91f+s.combo*.055f)
            if(s.boosting && !last.boosting) play(jet,.72f,.76f)
            return
        }
        if(p.altitude==0f && before.altitude>0f) play(impact,.58f,.87f)
        if(p.vertical>0 && before.vertical<=0) play(jet,.4f,1.44f)
        if(p.altitude==0f && p.pace>.65f && (p.stride/PI).toInt()!=(before.stride/PI).toInt()) {
            val left=(p.stride/PI).toInt()%2==0
            play(step,if(p.crouch>.1f) .075f else .14f+p.pace*.02f,
                (if(left) .97f else 1.04f)+p.pace*.047f,if(left) -.18f else .18f)
        }
        if(next.mask!=prev.mask || next.gate>0f && prev.gate==0f) play(lock,.55f)
        if(w==null || old==null) return
        if(w.notice>old.notice || w.world.armor<old.world.armor || w.fault && !old.fault && w.mission!=Mission.FORT)
            play(surge,.54f)
        else if(w.progress!=old.progress || w.sequence!=old.sequence || w.hands[id]!=old.hands[id] ||
            p.checkpoint!=before.checkpoint || w.lever!=old.lever || next.won) play(lock,.65f,1.22f)
        fun pulse(interval:Float)=(w.timer/interval).toInt()!=(old.timer/interval).toInt()
        when(w.mission) {
            Mission.SYSTEM -> if(pulse(1.43f)) play(jet,.33f,.67f,w.discharge()/7f)
            Mission.FLOOR7 -> if(w.progress==3 && w.sequence<4) {
                if(w.phase>=1.78f && old.phase<1.78f) play(surge,.68f,.68f)
                if(p.ability>before.ability) play(pass,.48f,1.39f)
            }
            Mission.FORT -> w.world.siege?.let { siege ->
                val last=old.world.siege
                for((i,a) in siege.lanes.withIndex()) {
                    val prior=last?.lanes?.get(i) ?: Assault()
                    val pan=(i-1)*.65f
                    if(a.bolt>0 && prior.bolt<=0) play(jet,.31f,1.34f,pan)
                    if(a.hit>prior.hit) play(impact,if(a.hp==0) .72f else .46f,if(a.hp==0) .59f else .91f,pan)
                }
                for((j,b) in siege.shots.withIndex()) if(b.reload>(last?.shots?.get(j)?.reload ?: 0f))
                    play(jet,.6f,.76f,(b.lane-1)*.6f)
            }
            Mission.NIGHT -> if(pulse(.74f)) {
                val d=w.phantom-p.pos
                val amp=(1f-d.length()/10f).coerceIn(0f,1f)
                val side=(d.x*cos(p.yaw)-d.z*sin(p.yaw))/max(.1f,d.length())
                if(amp>0) play(surge,.48f*amp,.72f,side*.8f)
            }
            Mission.RESCUE -> if(w.world.momentum>.32f && pulse(.36f)) play(impact,.33f,.75f)
            Mission.STAGE -> {
                if(p.ability>before.ability) play(pass,.6f,1.2f)
                if(p.exposure>.54f && pulse(.29f)) play(lock,.35f,1f+p.exposure)
                if(pulse(1.6f)) play(pass,.17f,.56f,w.spot(0).x/6f)
            }
            else -> Unit
        }
    }
}
