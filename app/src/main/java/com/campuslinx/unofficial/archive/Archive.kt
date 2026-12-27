package com.campuslinx.unofficial.archive

import kotlin.math.*

data class Pos(val x:Float=0f,val z:Float=0f) {
    operator fun plus(p:Pos)=Pos(x+p.x,z+p.z)
    operator fun minus(p:Pos)=Pos(x-p.x,z-p.z)
    operator fun times(n:Float)=Pos(x*n,z*n)
    fun length()=hypot(x,z)
    fun limit(max:Float=1f):Pos {
        val n=length()
        return if(n>max) this*(max/n) else this
    }
}
fun forward(angle:Float)=Pos(sin(angle),cos(angle))
data class Solid(val x:Float,val z:Float,val width:Float,val depth:Float,val height:Float,val kind:String) {
    val left=x-width/2
    val right=x+width/2
    val low=z-depth/2
    val high=z+depth/2
    fun touches(p:Pos,r:Float):Boolean {
        val dx=p.x-p.x.coerceIn(left,right)
        val dz=p.z-p.z.coerceIn(low,high)
        return dx*dx+dz*dz < r*r
    }
    // Slab intersection. The camera uses a padded ray so its near plane stays clear.
    fun clip(a:Pos,d:Pos,r:Float):Float {
        var near=0f;var far=1f
        fun axis(at:Float,delta:Float,minV:Float,maxV:Float):Boolean {
            if(abs(delta)<.00001f) return at in minV..maxV
            val u=(minV-at)/delta;val v=(maxV-at)/delta
            near=max(near,min(u,v));far=min(far,max(u,v))
            return near<=far
        }
        return if(axis(a.x,d.x,left-r,right+r) && axis(a.z,d.z,low-r,high+r)) near else 1f
    }
}

object Stacks {
    const val KEEPER_RADIUS=.31f
    // A clear sightline may still skim a shelf. Test the moving disc against the
    // rounded corners, using the larger slab as a cheap broad phase.
    fun keeperClear(a:Pos,b:Pos,open:Boolean):Boolean {
        val d=b-a
        if(clearance(a,d,open,KEEPER_RADIUS)>=1f) return true
        val n=ceil(d.length()/.04f).toInt().coerceAtLeast(1)
        return (1..n).all { valid(a+d*(it.toFloat()/n),open,KEEPER_RADIUS) }
    }
    fun lunge(a:Pos,d:Pos,open:Boolean):Pos {
        val count=ceil(d.length()/.035f).toInt().coerceAtLeast(1)
        var pos=a
        for(i in 1..count) {
            val p=a+d*(i.toFloat()/count)
            if(!valid(p,open,KEEPER_RADIUS)) break
            pos=p
        }
        return pos
    }
    val pages=listOf(Pos(0f,6f),Pos(-7f,12f),Pos(7f,17f))
    val panel=Pos(0f,20.5f)
    val exit=Pos(0f,25.5f)
    val gate=Solid(0f,23f,3.2f,.48f,4f,"gate")
    val blocks=buildList {
        add(Solid(0f,-.3f,21f,.6f,6f,"wall"))
        add(Solid(0f,26.3f,21f,.6f,6f,"wall"))
        for(s in listOf(-1f,1f)) {
            add(Solid(s*10.3f,13f,.6f,26f,6f,"wall"))
            add(Solid(s*5.8f,23f,8.4f,.55f,6f,"wall"))
            for(x in listOf(2.8f,8.9f)) for(z in listOf(5f,9.5f,14.5f,19.5f))
                add(Solid(s*x,z,1.05f,if(z==5f) 3.8f else 3.1f,3.45f,"shelf"))
            for(z in listOf(6f,15f,20f)) add(Solid(s*5.45f,z,2.6f,1.05f,1.1f,"desk"))
            for(z in listOf(2f,8f,13f,18f,22f)) add(Solid(s*9.64f,z,.72f,.72f,6f,"post"))
        }
        add(Solid(0f,21.5f,1.3f,.54f,1.35f,"switch"))
    }
    val closed=blocks+gate
    fun solids(open:Boolean)=if(open) blocks else closed
    fun valid(p:Pos,open:Boolean=false,r:Float=.33f)=p.x in -10f..10f && p.z in 0f..26f &&
        solids(open).none { it.touches(p,r) }
    fun shift(p:Pos,delta:Pos,open:Boolean,r:Float=.33f,room:List<Solid>?=null):Pos {
        fun legal(p:Pos)=room?.none { it.touches(p,r) } ?: valid(p,open,r)
        val steps=ceil(delta.length()/.065f).toInt().coerceAtLeast(1)
        val d=delta*(1f/steps)
        var at=p
        repeat(steps) {
            val xx=Pos(at.x+d.x,at.z)
            if(legal(xx)) at=xx
            val zz=Pos(at.x,at.z+d.z)
            if(legal(zz)) at=zz
        }
        return at
    }
    fun clearance(p:Pos,delta:Pos,open:Boolean,r:Float)=solids(open).minOf { it.clip(p,delta,r) }
    fun sees(a:Pos,b:Pos,open:Boolean)=clearance(a,b-a,open,0f)>=.999f
}

data class Input(val move:Pos=Pos(),val yaw:Float=0f,val run:Boolean=false,val sneak:Boolean=false,
                 val action:Int=0,val ping:Int=0,val pass:Int=0,val ready:Boolean=false)
data class Explorer(val id:Int,val pos:Pos,val yaw:Float=0f,val stride:Float=0f,val pace:Float=0f,
                    val crouch:Float=0f,val grace:Float=0f,val recovery:Float=0f,
                    val altitude:Float=0f,val vertical:Float=0f,val checkpoint:Int=0,val travel:Float=0f,val lane:Float=0f,
                    val ability:Float=0f,val exposure:Float=0f)
data class Scene(val players:List<Explorer>,val mask:Int,val gate:Float,val guard:Pos,val facing:Float,
                 val alert:Int,val clock:Float,val won:Boolean,val ping:Int=-1,val pingTime:Float=0f,
                 val hunting:Boolean=false,val windup:Float=0f,val burst:Float=0f,val work:Work?=null) {
    fun targets()=when {
        mask!=7 -> Stacks.pages.filterIndexed { i,_ -> mask and (1 shl i)==0 }
        gate==0f -> listOf(Stacks.panel)
        else -> listOf(Stacks.exit)
    }
    fun goal(p:Pos)=targets().minBy { (it-p).length() }
    fun assist(id:Int):Explorer? {
        val me=players.firstOrNull { it.id==id && it.recovery<=0 } ?: return null
        return players.filter { it.recovery>0f }.minByOrNull { (it.pos-me.pos).length() }
            ?: players.firstOrNull { it.id!=id && it.id==ping && pingTime>0f }
    }
    fun prompt(id:Int):String? {
        val e=players.find { it.id==id } ?: return null
        if(work!=null) return work.prompt(e,gate>=1,players.size)
        if(e.recovery>0f || won) return null
        if(players.any { it.id!=id && it.recovery>0 && (it.pos-e.pos).length()<2f && Stacks.sees(e.pos,it.pos,gate>=1) }) return "Revive"
        val g=goal(e.pos)
        if((e.pos-g).length()>2f || !Stacks.sees(e.pos,g,gate>=1)) return null
        return when { mask!=7 -> "Recover page"; gate==0f -> "Restore power"; gate>=1 -> "Escape"; else -> null }
    }
}

class Archive(val mission:Mission=Mission.ARCHIVE,express:Boolean=false) {
    private var work=if(mission==Mission.ARCHIVE) null else Work(mission,street=if(express && mission==Mission.RACE) Expressway() else null)
    private val passes=IntArray(4)
    private val roster=sortedMapOf<Int,Explorer>()
    private val velocity=Array(4){ Pos() }
    private val actions=IntArray(4)
    private val pings=IntArray(4)
    private val patrol=listOf(Pos(-7f,12f),Pos(7f,12f),Pos(7f,17f),Pos(-7f,17f))
    private var leg=1
    private var guard=patrol.first()
    private var facing=1.57f
    private var mask=0
    private var gate=0f
    private var time=0f
    private var alert=-1
    private var won=false
    private var ping=-1
    private var pingTime=0f
    private var trail=guard
    private var search=0f
    private var windup=0f
    private var burst=0f
    private var cooldown=0f
    private var strike=Pos()
    private var heardAt=0f
    init { join(0) }
    fun join(id:Int) {
        require(id in 0..3)
        val spawn=if(mission==Mission.ARCHIVE) Pos(listOf(0f,-1.4f,1.4f,0f)[id],if(id==3) 1f else 2.4f)
            else Pos(listOf(0f,-1.4f,1.4f,2.8f)[id],1.04f)
        roster[id]=if(work?.street!=null) streetStart(id) else if(mission==Mission.RACE) carStart(id) else Explorer(id,spawn)
        passes[id]=0;velocity[id]=Pos();actions[id]=0;pings[id]=0
    }
    fun remove(id:Int) {
        if(roster.remove(id)!=null) work=work?.leave(id)
        if(ping==id) { ping=-1;pingTime=0f }
        if(alert==id) alert=-1
    }
    fun snapshot()=Scene(roster.values.toList(),mask,gate,guard,facing,alert,time,won,ping,pingTime,search>0,windup,burst,work)
    fun update(seconds:Float,commands:Map<Int,Input>):Scene {
        if(time==0f && work!=null) {
            val ready=roster.keys.fold(0) { bits,id ->
                if(id==0 || commands[id]?.ready==true) bits or (1 shl id) else bits
            }
            work=work?.copy(ready=ready)
        }
        var left=seconds.coerceIn(0f,.1f)
        while(left>.000001f && !won) {
            val dt=min(left,1f/60);left-=dt;time+=dt
            if(gate>0) gate=min(1f,gate+dt*.85f)
            work=work?.tick(dt)
            pingTime=max(0f,pingTime-dt)
            val streetWork=work
            if(streetWork?.street!=null) {
                if(!streetWork.world.started) {
                    for((id,car) in roster) roster[id]=car.copy(checkpoint=(commands[id]?.ping ?: 0).coerceIn(0,5))
                    val drive=commands[0]?.action ?: actions[0]
                    if(drive!=actions[0]) work=streetWork.copy(timer=if(roster.size>1) -3f else 0f,
                        world=streetWork.world.copy(started=true))
                    actions[0]=drive
                } else if(streetWork.timer>0f) {
                    var state:Work=streetWork
                    for((id,car) in roster) {
                        val (updated,next)=state.driveStreet(car,commands[id] ?: Input(),dt)
                        roster[id]=updated
                        state=next
                    }
                    if(state.timer>=RUN_SECONDS) {
                        val leader=state.street!!.ranking(roster.values.toList()).first().id
                        state=state.copy(timer=RUN_SECONDS,world=state.world.copy(complete=true,winner=leader))
                        won=true
                    }
                    work=state
                }
                continue
            }
            for(id in roster.keys.toList()) {
                val e=roster.getValue(id)
                val input=commands[id] ?: Input(yaw=e.yaw,action=actions[id],ping=pings[id],pass=passes[id])
                val pressed=actions[id]!=input.action
                if(mission==Mission.RACE) {
                    // After Hours: player-steered cars on the city circuit. Work.timer is the race clock.
                    actions[id]=input.action
                    val w=work!!
                    var race=w.race
                    if(!w.world.started) {
                        if(id==0 && pressed) work=w.copy(timer=if(roster.size>1) -3f else 0f,world=w.world.copy(started=true))
                        continue
                    }
                    val clock=w.timer
                    if(clock<0f) continue
                    // Co-op: when the finish window runs out, the race ends with whoever crossed the line.
                    if(race.endsAt>0f && clock>=race.endsAt) {
                        work=w.copy(world=w.world.copy(complete=true))
                        won=true
                        break
                    }
                    val finished=race.finishTime[id]>0f
                    val tick=if(finished) stepCar(e,Input(run=true),dt,emptyList())
                             else stepCar(e,input,dt,roster.values.filter { it.id!=id })
                    val car=tick.car
                    roster[id]=car
                    if(!finished) {
                        if(tick.hits>0) race=race.addHits(id,tick.hits)
                        val done=min(LAPS,floor(car.travel/LAP).toInt())
                        while(race.laps[id]<done) race=race.completeLap(id,clock,clock-race.lapStart[id],race.lapHits[id]==0)
                        if(car.travel>=LAPS*LAP) {
                            race=race.finish(id,clock)
                            if(race.order.size==1) {
                                race=race.copy(endsAt=if(roster.size>1) clock+FINISH_WINDOW else 0f)
                                work=w.copy(race=race,world=w.world.copy(winner=id))
                            }
                            // Solo, everyone home, or no co-op window left: the race is over.
                            val over=race.endsAt<=0f || roster.keys.all { race.finishTime[it]>0f }
                            work=work!!.copy(race=race,world=work!!.world.copy(complete=over))
                            if(over) { won=true;break }
                            continue
                        }
                    }
                    work=work!!.copy(race=race)
                    continue
                }
                if(e.recovery>0f) {
                    // A respawn is still the same connection. Do not replay old taps.
                    if(e.recovery<=dt) {
                        join(id)
                        roster[id]=roster.getValue(id).copy(grace=4f)
                    } else roster[id]=e.copy(recovery=e.recovery-dt)
                    actions[id]=input.action
                    pings[id]=input.ping
                    continue
                }
                val dir=forward(input.yaw)
                val speed=when { mission==Mission.RESCUE && work!!.hands[id]!=0 -> 2.1f; mission==Mission.ORBIT -> if(input.run) 4.65f else 3.35f; input.sneak->1.45f;input.run->5.4f;else->3.15f }
                val wish=(dir*input.move.z+Pos(dir.z,-dir.x)*input.move.x).limit()*speed
                val drag=if(mission==Mission.ORBIT && e.altitude>0) 6f else 15f
                val agile=mission==Mission.STAGE || mission==Mission.FLOOR7
                val burst=agile && passes[id]!=input.pass && e.ability<=0f
                val sliding=burst || agile && e.ability>BURST_RELOAD-BURST_TIME
                val v=when {
                    burst -> (if(wish.length()>.15f) wish*(1f/wish.length()) else dir)*9.3f
                    sliding -> velocity[id]*exp(-1.7f*dt)
                    else -> velocity[id]+(wish-velocity[id])*(1f-exp(-dt*drag))
                }
                val room=work?.floor?.solids(gate>=1)
                val candidate=Stacks.shift(e.pos,v*dt,gate>=1f,room=room)
                val next=if(room!=null && roster.values.any { other ->
                    other.id!=id && abs(other.altitude-e.altitude)<1.7f && (other.pos-candidate).length()<.68f &&
                        (other.pos-candidate).length()<(other.pos-e.pos).length()
                }) e.pos else candidate
                val dist=(next-e.pos).length()
                velocity[id]=(next-e.pos)*(1f/dt)
                val strafe=(velocity[id].x*dir.z-velocity[id].z*dir.x)/speed
                val along=(velocity[id].x*dir.x+velocity[id].z*dir.z)/speed
                roster[id]=e.copy(pos=next,yaw=input.yaw,stride=e.stride+dist*(if(input.run) 2.66f else 3.3f),
                    lane=if(mission.extended) strafe else 0f,travel=if(mission.extended) along else 0f,
                    pace=dist/dt,crouch=e.crouch+((if(input.sneak || sliding)1f else 0f)-e.crouch)*min(1f,dt*10),
                    ability=if(burst) BURST_RELOAD else max(0f,e.ability-dt),
                    grace=if(burst) max(e.grace,BURST_TIME) else max(0f,e.grace-dt))
                if(mission.extended) {
                    val (w,p)=work!!.traverse(roster.getValue(id),e,pressed,dt)
                    if(p.pos!=next && mission!=Mission.ORBIT || p.altitude==0f && e.altitude<0) velocity[id]=Pos()
                    roster[id]=p
                    work=w
                    if(w.done) { won=true;break }
                }
                if(pings[id]!=input.ping) { pings[id]=input.ping;ping=id;pingTime=4f }
                if(passes[id]!=input.pass) {
                    passes[id]=input.pass
                    if(mission==Mission.FORT && work!!.fault) work=work!!.launch(id,input.pass.mod(4))
                    else if(!agile) work=work?.handoff(roster.getValue(id),roster.values,gate>=1)
                }
                if(actions[id]!=input.action) {
                    actions[id]=input.action
                    val task=work
                    if(task!=null) {
                        val active=roster.getValue(id)
                        if(mission==Mission.NIGHT && task.command(active)=="Hide") roster[id]=active.copy(grace=4f)
                        val w=task.use(active,gate>=1,roster.size)
                        work=w
                        if(w.lab && w.sequence==4 && gate==0f) gate=.001f
                        won=w.done
                        if(won) break
                        continue
                    }
                    val scene=snapshot()
                    when(scene.prompt(id)) {
                        "Revive" -> roster.values.firstOrNull { it.recovery>0 && (it.pos-next).length()<2f &&
                            Stacks.sees(next,it.pos,gate>=1) }?.let { roster[it.id]=it.copy(recovery=0f,grace=5f) }
                        "Recover page" -> mask=mask or (1 shl Stacks.pages.indexOf(scene.goal(next)))
                        "Restore power" -> gate=.001f
                        "Escape" -> won=true
                    }
                }
            }
            if(!won && work==null) keeper(dt)
        }
        return snapshot()
    }

    // Last-known position is fixed when a player breaks sight. A lunge has a
    // telegraphed direction, cannot steer after commitment and stops on contact.
    private fun keeper(dt:Float) {
        val level=mask.countOneBits()
        val open=gate>=1f
        val face=forward(facing)
        val live=roster.values.filter { it.grace<=0f && it.recovery<=0f }
        val visible=live.filter { e ->
            val d=e.pos-guard
            val r=d.length()
            val inFront=face.x*d.x+face.z*d.z>.35f*r
            val range=if(e.crouch>.5f) 2.15f+level*.43f else 6f+level*1.55f
            (r<1.75f || inFront && r<range || e.id==alert && r<range+1.5f) &&
                Stacks.sees(guard,e.pos,open)
        }.minByOrNull { (it.pos-guard).length() }
        val sound=live.filter { it.pace>3.75f && (it.pos-guard).length()<10.5f+level }
            .minByOrNull { (it.pos-guard).length() }
        search=max(0f,search-dt)
        cooldown=max(0f,cooldown-dt)
        if(visible!=null) {
            trail=visible.pos
            search=3f+.55f*level
        } else if(sound!=null && time>heardAt) {
            heardAt=time+.38f
            trail=sound.pos
            search=4.4f
        }
        if(burst>0f) {
            burst=max(0f,burst-dt)
            val delta=strike*(dt*8.5f)
            val next=Stacks.lunge(guard,delta,open)
            if((next-guard).length()+.0001f<delta.length()) burst=0f
            guard=next
            val caught=live.firstOrNull { (it.pos-guard).length()<.96f && Stacks.sees(guard,it.pos,open) }
            if(caught!=null) {
                roster[caught.id]=caught.copy(recovery=5f)
                velocity[caught.id]=Pos()
                burst=0f;search=0f;alert=-1
            }
            if(burst==0f) cooldown=1.15f
            return
        }
        if(windup>0f) {
            windup=max(0f,windup-dt)
            if(windup==0f) burst=.36f
            return
        }
        alert=visible?.id ?: -1
        if(cooldown>.53f) return
        val target=if(search>0) trail else patrol[leg]
        val direct=target-guard
        val clear=Stacks.keeperClear(guard,target,open)
        if(visible!=null && clear && direct.length()<2.55f && cooldown<=0f) {
            strike=if(direct.length()>.01f) direct*(1f/direct.length()) else face
            facing=atan2(strike.x,strike.z)
            windup=.68f-.055f*level
            return
        }
        if(direct.length()<.2f) {
            if(search>0f) facing+=dt*2.85f else leg=(leg+1)%4
            return
        }
        val diff=if(clear) direct else Wayfinding.next(guard,target,open)-guard
        if(diff.length()>.01f) {
            val turn=atan2(diff.x,diff.z)-facing
            facing+=atan2(sin(turn),cos(turn)).coerceIn(-dt*6,dt*6)
        }
        val speed=when {
            visible!=null -> 2.86f+.47f*level
            search>0f -> 2.54f+.31f*level
            else -> 1.52f+.23f*level
        }
        guard=Stacks.shift(guard,diff.limit(dt*speed),open,Stacks.KEEPER_RADIUS)
    }
}
