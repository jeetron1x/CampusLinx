package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.archive.Mission.*
import kotlin.math.*

data class World(
    val complete:Boolean=false,
    val counter:Float=3.4f,val momentum:Float=0f,
    val towers:List<Int> = listOf(0,0,0),val armor:Int=3,
    val waveTime:Float=0f,val cooldown:Float=0f,val winner:Int=-1,val started:Boolean=false,val siege:Siege?=null
)

internal fun Mission.obstacles(side:Float):List<Solid> = when(this) {
    SYSTEM -> listOf(Solid(side*2.9f,7.7f,2.8f,1.3f,3.1f,"duct"))
    RESCUE -> listOf(Solid(side*4.2f,5.7f,2.8f,1.3f,1.6f,"debris"),
        Solid(side*3.8f,9f,5.4f,3.2f,.6f,"chasm"))
    NIGHT -> listOf(5.9f,10.5f,14.8f).map { Solid(side*4.3f,it,4.4f,.28f,3.4f,"divider") }
    ANOMALY -> listOf(Solid(side*4.7f,6.1f,2.5f,1.5f,1.24f,"desk"))
    STAGE -> listOf(4f,9f,13.5f).map { Solid(side*5.81f,it,1.23f,1.5f,3.9f,"curtain") }
    FORT -> listOf(Solid(side*3.25f,7.1f,6.5f,.19f,.76f,"parapet"))
    FLOOR7 -> listOf(6f,13f).map { Solid(side*4.95f,it,1.18f,1.18f,4.7f,"pillar") }
    else -> emptyList()
}

private val arenas by lazy {
    Mission.entries.filter { it.extended }.associateWith { game ->
        val sites=when(game) {
            SYSTEM -> listOf(Station(-3.9f,4.7f,"A"),Station(3.9f,5f,"B"),Station(0f,11.5f,"C"),Station(0f,16.6f,"Core"))
            RESCUE -> listOf(Station(-4.2f,14.8f,"West"),Station(4.2f,14.8f,"East"),Station(-3.8f,2.8f,"Rescue"))
            ANOMALY -> listOf(Station(-4f,11.5f,"Left"),Station(0f,11.5f,"Center"),Station(4f,11.5f,"Right"))
            STAGE -> listOf(Station(-3.9f,8.25f,"Left"),Station(3.9f,12.5f,"Right"),Station(0f,17.1f,"Exit"))
            NIGHT -> listOf(Station(-4f,4.1f,"West"),Station(4f,9f,"East"),Station(-4f,13f,"North"),
                Station(0f,17f,"Room 307"),Station(4f,4.1f,"Wardrobe"),Station(-4f,9f,"Wardrobe"),Station(4f,13f,"Wardrobe"))
            FORT -> listOf(Station(-4f,6.4f,"West"),Station(0f,6.4f,"Center"),Station(4f,6.4f,"East"),
                Station(-4.7f,2.3f,"Parts"),Station(4.7f,2.3f,"Parts"),Station(0f,3.6f,"Beacon"))
            FLOOR7 -> listOf(Station(-3.7f,4.2f,"Sun"),Station(3.7f,4.2f,"Moon"),Station(0f,16.8f,"Portal"))
            else -> emptyList()
        }
        Floor(sites,false,level=game)
    }
}
internal fun Mission.arena()=arenas.getValue(this)
internal val guardian=Pos(0f,10.5f)
internal val Work.shockRadius get()=1f+(phase-1.78f)*(2.65f/.67f)
internal val Work.phase get()=timer%4.5f
internal val Work.heavy get()=mission==RESCUE && world.counter<6.4f
internal val Work.phantom get()=Pos(1.52f*sin(timer*1.64f),9f-6.25f*cos(timer*.65f))
internal fun Work.spot(i:Int)=Pos(4.3f*sin(timer*(1.1f+.18f*i)+i*1.8f),5.5f+i*4.6f)
internal fun Work.openVent(i:Int)=(timer+i*1.47f)%4.6f<2.55f
internal fun Work.discharge()=sin(timer*1.08f)*5.4f
internal fun Work.marked(i:Int)=progress and (1 shl i)!=0
internal fun Work.bars(i:Int):Int {
    val count=2+(seed+sequence)%3
    val odd=(seed+sequence*2+lever+1)%3
    return if(i==odd) count+1 else count
}
internal fun Work.simulate(dt:Float):Work {
    if(mission==RACE && !world.started) return this
    val t=timer+dt
    var w=world
    if(w.cooldown>0) w=w.copy(cooldown=max(0f,w.cooldown-dt))
    if(heavy) {
        val speed=w.momentum*exp(-2.7f*dt)
        w=w.copy(momentum=speed,counter=min(6.4f,w.counter+speed*dt))
    }
    val next=copy(timer=t,notice=max(0f,notice-dt),world=w)
    if(mission!=FORT || !fault) return next
    return next.defend(dt)
}
internal fun Work.headline():String=when(mission) {
    SYSTEM -> "Towers   ${progress.countOneBits()} / 3"
    RESCUE -> "Rescued   ${progress.countOneBits()} / 2"
    ORBIT -> "Zero Gravity"
    RACE -> "After Hours"
    STAGE -> "Curtains   ${progress.countOneBits()} / 2"
    NIGHT -> "Clocks   ${progress.countOneBits()} / 3"
    ANOMALY -> "Shift   ${min(3,sequence+1)} / 3"
    FORT -> if(!fault) "Build defenses" else "Wave ${min(6,sequence+1)} / 6   HP ${world.armor}"
    FLOOR7 -> if(progress!=3) "Relics   ${progress.countOneBits()} / 2" else "Guardian   ${max(0,4-sequence)} HP"
    else -> ""
}
internal fun Work.guidance(id:Int):String=when(mission) {
    SYSTEM -> when { notice>0 -> "Discharge  ·  retry";progress==7 -> "Restart core";else -> "Vent when lights open" }
    RESCUE -> when { heavy -> "Push the trolley";hands[id]!=0 -> "Return to rescue";else -> "Cross the bridge" }
    ANOMALY -> if(notice>0) "Mismatch  ·  look again" else if(progress==7) "Flag the odd exhibit" else "Inspect   ${progress.countOneBits()} / 3"
    STAGE -> if(notice>0) "Spotted  ·  regroup" else if(progress==3) "Exit backstage" else "Slide through the lights"
    NIGHT -> if(notice>0) "Caught  ·  clock lost" else if(progress==7) "Room 307" else "Avoid the shadow"
    FORT -> when {
        notice>0 && !fault -> "Gate lost  ·  towers saved"
        notice>0 -> "Gate hit!"
        fault && (world.siege?.rest ?: 0f)>0 -> "Wave cleared"
        fault -> "Tap a lit lane to fire"
        world.towers.all { it>=1 } -> "Start at the beacon"
        hands[id]<2 -> "Get parts at side crates"
        else -> "Parts ${hands[id]}  ·  Build on a pad"
    }
    FLOOR7 -> when { sequence>=4 -> "Enter the portal";progress!=3 -> "Collect both relics"
        notice>0 -> "Hit  ·  regroup";phase<2.45f -> "Warning  ·  dodge";else -> "Strike now" }
    else -> ""
}

internal fun Work.destination(e:Explorer):Pos {
    val item=hands[e.id]
    val stations=floor.stations
    fun nearest(indices:IntRange,allow:(Int)->Boolean)=indices.filter(allow)
        .minByOrNull { (stations[it].pos-e.pos).length() } ?: -1
    val index=when(mission) {
        SYSTEM,NIGHT -> if(progress==7) 3 else nearest(0..2) { !marked(it) }
        RESCUE -> {
            if(heavy) return Pos(0f,world.counter+.65f)
            if(item!=0) 2 else nearest(0..1) { !marked(it) && it+1 !in hands }
        }
        STAGE,FLOOR7 -> if(progress!=3) nearest(0..1) { !marked(it) }
            else if(mission==STAGE || sequence>=4) 2 else return guardian
        ANOMALY -> if(progress==7) return Pos(0f,8.5f) else nearest(0..2) { !marked(it) }
        FORT -> when {
            !fault && world.towers.all { it>=1 } -> 5
            world.towers.all { it==2 } -> 5
            item<2 -> nearest(3..4) { true }
            else -> world.towers.indices.minBy { world.towers[it] }
        }
        ORBIT -> return platform(min(4,e.checkpoint+1),timer)
        RACE -> return e.pos+forward(e.yaw)
        else -> -1
    }
    return stations.getOrNull(index)?.front ?: Pos(0f,8.3f)
}

internal fun Work.command(e:Explorer):String? {
    if(done) return null
    if(mission==RACE) return if(!world.started && e.id==0) "Drive" else null
    if(mission==ORBIT) return if(e.canJump()) "Jump" else null
    if(mission==FLOOR7 && progress==3 && sequence<4)
        return if(phase>=2.45f && world.cooldown<=0f && (e.pos-guardian).length()<2.55f) "Strike" else null
    val i=near(e,true)
    if(i<0) return null
    val item=hands[e.id]
    return when(mission) {
        SYSTEM -> when {
            i==3 && progress==7 -> "Reboot"
            i<3 && !marked(i) && openVent(i) -> "Vent "+floor.stations[i].label
            else -> null
        }
        RESCUE -> when {
            i==2 && item!=0 -> "Evacuate"
            i<2 && !heavy && item==0 && !marked(i) && i+1 !in hands -> "Lift survivor"
            else -> null
        }
        ANOMALY -> if(progress==7) "Flag "+floor.stations[i].label else if(!marked(i)) "Inspect" else null
        NIGHT -> when {
            i<3 && !marked(i) -> "Wind clock"
            i==3 && progress==7 -> "Find roommate"
            i>=4 -> "Hide"
            else -> null
        }
        STAGE,FLOOR7 -> if(i<2 && !marked(i)) { when {
            mission!=STAGE -> "Take relic"
            e.pos.z>curtainBar(i)+.22f -> "Pull rope"
            else -> null
        } }
            else if(i==2 && progress==3 && (mission==STAGE || sequence>=4)) "Extract" else null
        FORT -> when {
            i in 3..4 && item<4 -> "Salvage +2"
            i==5 && !fault -> "Start siege"
            i<3 && item>=2 && world.towers[i]<2 -> if(world.towers[i]==0) "Build" else "Upgrade"
            else -> null
        }
        else -> null
    }
}

internal fun Work.interact(e:Explorer):Work {
    val i=near(e,true)
    fun finish()=copy(world=world.copy(complete=true))
    fun mark()=copy(progress=progress or (1 shl i))
    return when(mission) {
        SYSTEM -> if(i==3) finish() else mark()
        NIGHT -> if(i==3) finish() else if(i<3) mark() else this
        RESCUE -> if(i!=2) carry(e.id,i+1) else {
            val count=progress or (1 shl (hands[e.id]-1))
            carry(e.id,0).copy(progress=count,world=world.copy(complete=count==3))
        }
        ANOMALY -> when {
            progress!=7 -> mark()
            bars(i)>bars((i+1)%3) -> copy(progress=0,sequence=sequence+1,world=world.copy(complete=sequence==2))
            else -> copy(progress=0,lever=(lever+2)%3,notice=1.5f)
        }
        STAGE -> if(i==2) finish() else mark().copy(world=world.copy(cooldown=.85f),lever=i)
        FLOOR7 -> when {
            progress!=3 -> mark()
            sequence>=4 -> finish()
            else -> copy(sequence=sequence+1,world=world.copy(cooldown=.95f))
        }
        FORT -> when(i) {
            3,4 -> carry(e.id,min(4,hands[e.id]+2))
            5 -> spawnWave()
            else -> carry(e.id,hands[e.id]-2).copy(world=world.copy(towers=world.towers.mapIndexed { j,n -> if(j==i) n+1 else n }))
        }
        else -> this
    }
}
