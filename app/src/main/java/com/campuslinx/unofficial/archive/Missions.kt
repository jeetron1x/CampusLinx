package com.campuslinx.unofficial.archive

import kotlin.math.*
import kotlin.random.Random

enum class Mission(val building:String,val title:String,val brief:String,val finish:String,val hint:String,val wire:Int) {
    ARCHIVE("Central Library","The Last Archive",
        "Recover three pages. Restore power and escape. Each page makes the Keeper faster.",
        "Archive restored","Crouch to stay quiet. Break sight behind shelves. Sidestep when the mask rises.",2),
    BLACKOUT("A-Block","Blackout",
        "Carry both cells through the lab. Match the illuminated bars, sync the two relays and escape.",
        "Lab unlocked","Use the wall panels in the indicated order. In co-op, two different players must sync the relays.",3),
    KITCHEN("Cafeteria","Kitchen Chaos",
        "Serve four orders. Collect produce, chop, cook, plate and deliver. Keep an eye on the stove.",
        "Service complete","Collect the pan before it burns. Anyone can finish the dish or repair the stove.",4),
    ECHO("Data Science","Echo Protocol",
        "Scan four robots. Starting at the reference, add the step for each robot from A to D. Isolate the one wrong reading and bring its core to the dock. Solve two cases.",
        "Clocks restored","If the reference is 2 and the step is 3, expect A5, B8, C11 and D14.",5),
    SYSTEM("C-block","System Failure",
        "Vent the three coolant towers as their shutters open. Avoid the sweeping discharge, then reboot the reactor.",
        "Core stabilized","Wait for VENT. A discharge knocks a tower offline.",6),
    RESCUE("D-block","Last Train",
        "Restore power in the maintenance maze and get the last train running. Solo or up to four players on local Wi-Fi.",
        "Last train out","Keep quiet, stun the creature with a flash and revive fallen teammates.",7),
    RACE("F-Block","After Hours",
        "One lap of the Shanghai International Circuit in broad daylight. Press Drive, steer with the stick and hold Brake into the tight corners. Keep off the walls and kerbs.",
        "Finish line","Gold 140 s · Silver 160 s · Bronze 190 s. Brake before a bend, ease off to turn tighter, and a clean lap with no wall hits counts toward your record.",8),
    ORBIT("G-Block","Zero Gravity",
        "Jump between floating platforms. Land on each beacon in order, then reach the far airlock. Falls return you to the last beacon.",
        "Airlock reached","Move forward while jumping. Aim with the compass. The middle platform moves sideways.",9),
    ANOMALY("Admin","The Anomaly",
        "Inspect the three records in each office. Flag the one exhibit whose illuminated bar count differs from the others. Solve three shifts.",
        "Case closed","Count the bars on the exhibits themselves. A wrong accusation changes the evidence.",10),
    STAGE("Auditorium","Backstage",
        "Slide under the light bars and dodge the spotlights. Pull both ropes to part the curtain and reach the center exit.",
        "Curtain down","Each rope saves your progress. Duck out of sight before the exposure meter fills.",11),
    NIGHT("Boys Hostel 1","Squid Games",
        "Race the lights, jump the rope, find your group, win the tug and climb the board. Play solo or with up to 14 friends on Wi-Fi. One winner.",
        "Tournament won","Practice a round in the dorm or take on all five together.",12),
    FORT("Boys Hostel 2","Slipstream",
        "Race two laps across eight circuits. Drive solo or get your whole crew home before time runs out.",
        "Race complete","Drift through bends, collect rings and spend a shared Crew Boost to shield the team.",13),
    FLOOR7("Boys Hostel 7","The Seventh Floor",
        "Collect two relics, then fight the stone guardian. Dodge its expanding shockwave, strike during recovery and extract at the portal.",
        "Relics extracted","Stand beyond the warning circle or dodge through the pulse. Strike while the guardian kneels.",14);
    val extended get()=wire>=6
    val thirdOnly get()=this==RESCUE || this==ORBIT || this==FORT
    val cameraSwitch get()=this in listOf(ARCHIVE,KITCHEN,SYSTEM,RACE,STAGE,FLOOR7) || thirdOnly
}

internal data class Station(val x:Float,val z:Float,val label:String) {
    val pos=Pos(x,z)
    val body=Solid(x,z,1.7f,1f,1.05f,"bench")
    val front=Pos(x,z-1.04f)
}

internal class Floor(val stations:List<Station>,val lab:Boolean,val echo:Boolean=false,val level:Mission?=null) {
    val gate=Solid(0f,15.4f,3.2f,.3f,4f,"door")
    private val room=buildList {
        add(Solid(0f,-.2f,14f,.4f,4.8f,"wall"))
        add(Solid(0f,18.2f,14f,.4f,4.8f,"wall"))
        for(side in listOf(-1f,1f)) {
            add(Solid(side*6.7f,9f,.4f,18.4f,4.8f,"wall"))
            if(level!=null) addAll(level.obstacles(side))
            else if(lab) {
                add(Solid(side*4.15f,6.6f,4.8f,.4f,4.8f,"wall"))
                add(Solid(side*4.05f,15.4f,4.9f,.4f,4.8f,"wall"))
            } else if(echo) {
                for(k in 0..2) add(Solid(side*4.98f,5.5f+3*k,3f,1f,3.7f,"rack"))
            } else {
                add(Solid(side*4.7f,7.5f,3.6f,1.2f,1f,"island"))
                add(Solid(side*4f,16.7f,4f,2.6f,1.4f,"island"))
            }
        }
        addAll(stations.map { it.body })
    }
    private val locked=room+gate
    fun solids(open:Boolean)=if(lab && !open) locked else room
    fun visible(a:Pos,b:Pos,open:Boolean,ignore:Solid?=null,r:Float=0f)=
        solids(open).none { it!=ignore && it.clip(a,b-a,r)<.999f }
    private val corners=buildList {
        for(b in room) for(x in listOf(b.left-.51f,b.right+.51f)) for(z in listOf(b.low-.51f,b.high+.51f)) {
            val p=Pos(x,z)
            if(abs(x)<6.1f && z in .4f..17.6f && locked.none { it.touches(p,.39f) }) add(p)
        }
        if(lab) { add(Pos(0f,14.6f));add(Pos(0f,16.4f)) }
    }
    private val links by lazy { corners.map { a ->
        corners.mapIndexedNotNull { i,b -> if(a!=b && visible(a,b,true,r=.35f)) i to (b-a).length() else null }
    } }
    // A tiny visibility graph guides the player around counters and through doorways.
    fun next(p:Pos,goal:Pos,open:Boolean):Pos {
        if(visible(p,goal,open,r=.33f)) return goal
        for(b in solids(open)) if(b.touches(p,.36f)) {
            val edge=Pos(p.x.coerceIn(b.left,b.right),p.z.coerceIn(b.low,b.high))
            val away=p+(p-edge)*1.25f
            if(solids(open).none { it.touches(away,.34f) }) return away
        }
        val dist=FloatArray(corners.size) { i ->
            if(visible(corners[i],goal,open,r=.34f)) (goal-corners[i]).length() else Float.POSITIVE_INFINITY
        }
        val used=BooleanArray(dist.size)
        var best=Float.POSITIVE_INFINITY
        var result=goal
        for(step in dist.indices) {
            var k=-1
            for(i in dist.indices) if(!used[i] && (k<0 || dist[i]<dist[k])) k=i
            if(k<0 || dist[k]>=best) break
            used[k]=true
            val a=corners[k]
            val d=(a-p).length()
            if(d>.06f && d+dist[k]<best && visible(p,a,open,r=.33f)) {
                best=d+dist[k];result=a
            }
            for((i,len) in links[k]) if(open || !lab || gate.clip(a,corners[i]-a,.35f)>=1f)
                dist[i]=min(dist[i],dist[k]+len)
        }
        return result
    }
}

internal val labFloor=Floor(listOf(
    Station(-3f,4f,"Cell A"),Station(3f,4f,"Cell B"),
    Station(-3.8f,9f,"Socket A"),Station(3.8f,9f,"Socket B"),
    Station(-3.6f,13.6f,"I"),Station(0f,12.4f,"II"),Station(3.6f,13.6f,"III"),
    Station(-5.45f,11.5f,"West relay"),Station(5.45f,11.5f,"East relay")),true)
internal val kitchenFloor=Floor(listOf(
    Station(-3.2f,4f,"Tomato"),Station(3.2f,4f,"Squash"),
    Station(-2f,6.2f,"Prep"),Station(3.8f,10.4f,"Stove"),
    Station(-3.8f,10.4f,"Plating"),Station(0f,14.5f,"Service"),
    Station(2f,6.2f,"Breaker")),false)
internal val escape=Pos(0f,17f)
internal val codes=listOf(listOf(4,5,6),listOf(4,6,5),listOf(5,4,6),listOf(5,6,4),listOf(6,4,5),listOf(6,5,4))

// Host-owned puzzle state. Item values are per-player, work surfaces are shared.
data class Work(val mission:Mission,val seed:Int=Random.nextInt(6),val hands:List<Int> = List(4){0},
                val progress:Int=0,val sequence:Int=0,val lever:Int=-1,val operator:Int=-1,
                val timer:Float=0f,val fault:Boolean=false,val notice:Float=0f,val ready:Int=1,val world:World=World(),
                val race:Race=Race(),val street:Expressway?=null) {
    internal val floor get()=when(mission) {
        Mission.ECHO -> echoFloor
        Mission.BLACKOUT -> labFloor
        Mission.KITCHEN -> kitchenFloor
        else -> mission.arena()
    }
    val echo get()=mission==Mission.ECHO
    val lab get()=mission==Mission.BLACKOUT
    val recipe get()=(seed shr (progress%3) xor progress) and 1
    val done get()=if(mission.extended) world.complete else if(lab) sequence==5 else if(echo) sequence==2 else progress>=4
    val code get()=codes[seed]
    fun ready(id:Int)=ready and (1 shl id)!=0
    fun carry(id:Int,item:Int)=copy(hands=hands.mapIndexed { i,old -> if(i==id) item else old })
    fun leave(id:Int):Work {
        val w=carry(id,0)
        return if(operator==id) w.copy(operator=-1,lever=-1,timer=0f) else w
    }
    fun partner(e:Explorer,roster:Collection<Explorer>,open:Boolean)=if(hands[e.id]==0) null else
        roster.filter { hands[it.id]==0 && (it.pos-e.pos).length()<2.4f && floor.visible(e.pos,it.pos,open) }
            .minByOrNull { (it.pos-e.pos).length() }
    fun handoff(e:Explorer,roster:Collection<Explorer>,open:Boolean):Work {
        val other=partner(e,roster,open) ?: return this
        return carry(e.id,0).carry(other.id,hands[e.id])
    }
    fun tick(dt:Float):Work {
        if(mission.extended) return simulate(dt)
        if(echo) return copy(timer=(timer+dt)%(2f*PI.toFloat()/.62f),notice=max(0f,notice-dt))
        if(timer<=0 && notice<=0) return this
        val w=copy(timer=max(0f,timer-dt),notice=max(0f,notice-dt))
        if(timer>0 && w.timer==0f) return w.copy(lever=-1,operator=-1,notice=2f)
        return w
    }
    fun objective():String=if(mission.extended) headline() else if(echo) "Case ${sequence+1}/2  ·  $reference  +$interval" else if(lab) when {
        progress!=3 -> "Cells   ${progress.countOneBits()} / 2"
        sequence<3 -> code.map { floor.stations[it].label }.joinToString("  ·  ")+"   $sequence/3"
        sequence==3 && timer>0 -> "Sync   ${ceil(timer).toInt()} s"
        sequence==3 -> "Link both relays"
        else -> "Escape"
    } else "Order  ${min(4,progress+1)} / 4   ·   "+floor.stations[recipe].label
    fun status(id:Int):String=when {
        mission.extended -> guidance(id)
        echo -> diagnosis(id)
        notice>0f -> if(!lab) "Burnt  ·  start again" else if(sequence==3) "Sync expired" else "Code reset"
        lab && hands[id]>0 -> "Carrying "+floor.stations[hands[id]-1].label
        lab && progress<3 -> "Find a cell"
        lab && sequence<3 -> "I left   II middle   III right"
        lab && sequence==3 && operator==id -> "Second relay needed"
        lab -> if(sequence==3) "Use a relay" else "Door unlocked"
        fault -> "Power out  ·  reset breaker"
        timer>5f -> "Cooking   ${ceil(timer-5).toInt()} s"
        timer>0 -> "Take pan   ${ceil(timer).toInt()} s"
        hands[id]==0 && hands.any { it>0 } -> "P${hands.indexOfFirst { it>0 }+1} has the order"
        else -> listOf("Pick up produce","Chop","Cook","Plate","Serve")[hands[id]]
    }
    fun target(e:Explorer):Int {
        if(echo) return if(hands.any { it!=0 }) 0 else -1
        val id=e.id
        val item=hands[id]
        if(!lab) return when {
            fault -> 6
            timer>0 -> 3
            item==0 && hands.any { it>0 } -> hands.max()+1
            item==0 -> recipe
            else -> item+1
        }
        if(item>0) return item+1
        val choices=when {
            progress!=3 -> (0..1).filter { progress and (1 shl it)==0 && it+1 !in hands }
            sequence<3 -> listOf(4,5,6).filter { it !in code.take(sequence) }
            sequence==3 -> listOf(7,8).filter { it!=lever }
            else -> emptyList()
        }
        return choices.minByOrNull { (floor.stations[it].pos-e.pos).length() } ?: -1
    }
    fun goal(e:Explorer):Pos {
        if(mission.extended) return destination(e)
        if(echo) return echoGoal(e)
        if(lab && sequence>=4) return if(e.pos.z<14f) Pos(0f,14.3f) else escape
        val i=target(e)
        return if(i<0) Pos(0f,8f) else floor.stations[i].front
    }
    fun near(e:Explorer,open:Boolean):Int {
        val possible=floor.stations.indices.filter { i ->
            val s=floor.stations[i]
            (s.pos-e.pos).length()<1.85f && floor.visible(e.pos,s.pos,open,s.body)
        }
        return possible.minByOrNull { (floor.stations[it].pos-e.pos).length() } ?: -1
    }
    fun prompt(e:Explorer,open:Boolean,players:Int):String? {
        if(mission.extended) return command(e)
        if(echo) return echoPrompt(e)
        if(lab && sequence==4 && open && (e.pos-escape).length()<1.35f) return "Escape"
        val i=near(e,open)
        if(i<0) return null
        val item=hands[e.id]
        if(lab) return when {
            i<2 && item==0 && progress and (1 shl i)==0 && i+1 !in hands -> "Take "+floor.stations[i].label
            i in 2..3 && item==i-1 -> "Insert cell"
            i in 4..6 && progress==3 && sequence<3 -> "Press "+floor.stations[i].label
            i in 7..8 && sequence==3 && lever!=i && (players==1 || operator!=e.id) -> "Link relay"
            else -> null
        }
        return when {
            fault -> if(i==6) "Reset breaker" else null
            timer>0 -> if(i==3 && timer<=5) "Take pan" else null
            i==recipe && item==0 && hands.all { it==0 } -> "Take "+floor.stations[i].label
            i==2 && item==1 -> "Chop"
            i==3 && item==2 -> "Start stove"
            i==4 && item==3 -> "Plate"
            i==5 && item==4 -> "Serve"
            else -> null
        }
    }
    fun use(e:Explorer,open:Boolean,players:Int):Work {
        if(prompt(e,open,players)==null) return this
        if(mission.extended) return interact(e)
        if(echo) return investigate(e)
        val i=near(e,open)
        val id=e.id
        if(lab) return when(i) {
            0,1 -> carry(id,i+1)
            2,3 -> carry(id,0).copy(progress=progress or (1 shl (i-2)))
            4,5,6 -> if(code[sequence]==i) copy(sequence=sequence+1,notice=0f) else copy(sequence=0,notice=1.4f)
            7,8 -> if(lever<0) copy(lever=i,operator=id,timer=if(players==1) 12f else 5f)
                   else copy(sequence=4,lever=-1,operator=-1,timer=0f)
            else -> copy(sequence=5)
        }
        return when(i) {
            0,1 -> carry(id,1)
            2 -> carry(id,2)
            3 -> if(timer<=0) carry(id,0).copy(timer=8f) else carry(id,3).copy(timer=0f)
            4 -> carry(id,4)
            5 -> carry(id,0).copy(progress=progress+1,fault=progress==1)
            else -> copy(fault=false)
        }
    }
}
