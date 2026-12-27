package com.campuslinx.unofficial.archive

import kotlin.math.*

// One attacker and one automatic bolt per lane. Each defender also has a separate launcher.
data class Assault(val hp:Int=0,val z:Float=17f,val speed:Float=0f,
    val reload:Float=0f,val bolt:Float=0f,val hit:Float=0f)
data class ShotState(val lane:Int=-1,val z:Float=0f,val reload:Float=0f)
data class Siege(val lanes:List<Assault> = List(3){Assault()},
    val shots:List<ShotState> = List(4){ShotState()},val rest:Float=0f)

internal const val GATE=7.05f
internal const val FIRE_DELAY=.94f
internal val laneNames=listOf("West","Center","East")
internal fun Work.waveLane(i:Int)=((i-seed-sequence).mod(3))
internal fun Work.strength(i:Int)=when(sequence) {
    0->4
    1->5
    2->if(waveLane(i)==0) 6 else 4
    3->7
    4->if(waveLane(i)==0) 9 else 6
    else->if(i==1) 12 else 8
}
internal fun Work.spawnWave():Work {
    val lanes=List(3){i->
        val k=waveLane(i)
        val active=k==0 || sequence>=2 && k==1 || sequence==5
        if(!active) Assault() else Assault(strength(i),17.3f,0f,.25f+.16f*k)
    }
    return copy(fault=true,world=world.copy(waveTime=0f,siege=Siege(lanes)))
}
internal fun Work.launch(id:Int,lane:Int):Work {
    val siege=world.siege ?: return this
    if(!fault || done || lane !in 0..2 || siege.lanes[lane].hp<=0 || siege.shots[id].reload>0) return this
    val shots=siege.shots.toMutableList()
    shots[id]=ShotState(lane,GATE,FIRE_DELAY)
    return copy(world=world.copy(siege=siege.copy(shots=shots)))
}
internal fun Work.defend(dt:Float):Work {
    val siege=world.siege ?: return spawnWave()
    if(siege.rest>0f) {
        if(siege.rest<=dt) {
            if(sequence==5) return copy(sequence=6,world=world.copy(complete=true))
            return copy(sequence=sequence+1).spawnWave()
        }
        return copy(world=world.copy(siege=siege.copy(rest=siege.rest-dt)))
    }
    val shots=siege.shots.map { s ->
        val cd=max(0f,s.reload-dt)
        if(s.lane<0) s.copy(reload=cd) else s.copy(z=s.z+dt*22f,reload=cd)
    }.toMutableList()
    var armor=world.armor
    val lanes=siege.lanes.mapIndexed { i,lane ->
        if(lane.hp==0) return@mapIndexed lane.copy(hit=max(0f,lane.hit-dt))
        val level=world.towers[i]
        val rush=if(strength(i)>=9) 1.31f else if(sequence%2==1 && waveLane(i)==0) 2.13f else 1.64f
        var velocity=lane.speed+(rush-lane.speed)*(1f-exp(-4f*dt))
        val z=lane.z-velocity*dt
        var hp=lane.hp
        var hit=max(0f,lane.hit-dt)
        var cd=max(0f,lane.reload-dt)
        var bolt=lane.bolt
        if(level>0 && cd<=0f && bolt<=0f) {
            cd=if(level==2) 1.36f else 2.25f
            bolt=GATE
        }
        if(bolt>0f) {
            bolt+=dt*14f
            if(bolt>=z-.47f) { hp--;hit=.32f;bolt=0f;velocity*=.73f }
        }
        for(j in shots.indices) {
            val s=shots[j]
            if(s.lane==i && s.z>=z-.47f) {
                hp-=2;hit=.38f
                velocity=if(strength(i)>=9) -.65f else -1.85f
                shots[j]=s.copy(lane=-1,z=0f)
            }
        }
        if(z<=GATE && hp>0) { armor--;hp=0;hit=.4f }
        Assault(max(0,hp),z,velocity,cd,if(hp>0) bolt else 0f,hit)
    }
    // Discard missed or surplus bolts instead of carrying them into another wave.
    for(i in shots.indices) if(shots[i].lane>=0 && lanes[shots[i].lane].hp==0)
        shots[i]=shots[i].copy(lane=-1,z=0f)
    if(armor<=0) return copy(fault=false,sequence=0,notice=3f,
        world=world.copy(armor=3,waveTime=0f,siege=null))
    val rest=if(lanes.all { it.hp==0 }) 1.65f else 0f
    return copy(notice=if(armor<world.armor) 1.25f else notice,world=world.copy(
        armor=armor,waveTime=world.waveTime+dt,siege=Siege(lanes,shots,rest)))
}
