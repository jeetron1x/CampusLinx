package com.campuslinx.unofficial.hostel

import com.campuslinx.unofficial.physics.Touch
import kotlin.math.*

internal enum class Round(val title:String,val asset:Int,val tip:String,val limit:Float) {
    LIGHT("Red Light, Green Light",5,"Hold Run on green. Let go at amber.",30f),
    ROPE("Jump Rope",1,"Run and jump over the rope and the broken rail.",32f),
    MINGLE("Mingle",3,"Fill a circle to the exact number before time runs out.",40f),
    TUG("Tug of War",2,"Tap Pull on each beat. Hold Brace between pulls.",26f),
    CLIMB("Slides & Ladders",4,"Reach tile 42 first. Gold climbs, red slides.",75f)
}
internal enum class Phase { LOBBY, READY, LIVE, FAILED, CLEARED, FINISH }
internal const val DT=1f/60
internal const val MAX_PLAYERS=15
internal const val TUG_SPACING=1.65f
internal fun tugX(side:Int,slot:Int,tension:Float)= -side*(9f+TUG_SPACING*slot)-tension*.47f
internal const val LAST=41
// Tile centres in the imported model, in the order printed on the stairs.
private val rows=listOf(
    listOf(12.6f,9.1f,5.6f,2.1f,-1.4f,-4.9f,-8.4f),
    listOf(-12.6f,-9.1f,-5.6f,-2.1f,1.4f,4.9f,8.4f),
    listOf(12.6f,7.7f,2.1f,-1.4f,-4.9f,-8.4f),
    listOf(-12.6f,-7.7f,-2.1f,1.4f,4.9f,8.4f),
    listOf(8.3f,3.4f,-.1f,-3.6f,-7.1f),
    listOf(-12.6f,-9.1f,-5.6f,-2.1f,6.3f),
    listOf(12.6f,9.8f,6.3f,.7f,-4.9f,-8.4f))
private val zs=rows.flatten()
private val levels=rows.flatMapIndexed { row,cells->List(cells.size){row} }
internal val ladders=mapOf(4 to 10,7 to 19,13 to 25,16 to 33,20 to 32,34 to 38)
internal val slides=mapOf(15 to 12,21 to 18,26 to 24,35 to 26,39 to 34)
internal fun boardZ(square:Int)=zs[square]
internal fun boardX(square:Int)=-3f*levels[square]
internal fun boardY(square:Int)=.51f+2f*levels[square]
internal fun meter(t:Float)=1+(t*6.3f).toInt()%6
internal fun beat(t:Float)=abs((t+.44f)%.88f-.44f)
internal fun ropeETA(time:Float):Float {
    val period=2.36f
    return (1.75f+period-time%period)%period
}
internal fun greenTime(cycle:Int)=when(cycle%3){0->2.14f;1->1.61f;else->2.46f}
internal fun runSeconds(t:Float):Float {
    val cycle=(t/4.15f).toInt()
    var elapsed=min(greenTime(cycle),t%4.15f)
    for(i in 0 until cycle) elapsed+=greenTime(i)
    return elapsed
}
internal fun light(t:Float):Int {
    val cycle= (t/4.15f).toInt()
    val x=t%4.15f
    val warning=greenTime(cycle)
    return if(x<warning) 0 else if(x<warning+.61f) 1 else 2
}
internal fun gateX(i:Int)=when(i){0->-14.55f;2->14.55f;else->0f}
internal fun gateZ(i:Int)=when(i){1->-14.55f;3->14.55f;else->0f}
internal data class Runner(val id:Int,var x:Float=0f,var y:Float=0f,var z:Float=0f,
    var vx:Float=0f,var vy:Float=0f,var vz:Float=0f,var face:Float=0f,var stride:Float=0f,
    var active:Boolean=false,var done:Boolean=false,var hit:Float=0f,var square:Int=0,
    var target:Int=0,var progress:Float=0f,var boost:Float=0f,var transition:Int=-1,var choice:Int=-1,
    var outOfPlay:Boolean=false,var side:Int=1) {
    val playing get()=active && !outOfPlay
    val tag get()=playerTags[id]
}
private val playerTags=List(MAX_PLAYERS) { "P${it+1}" }
internal data class MatchFrame(val mode:Phase,val game:Round,val t:Float,val countdown:Float,val practice:Boolean,
    val players:List<Runner>,val wave:Int,val number:Int,val pattern:Int,val tension:Float,val note:String,
    val noteUntil:Float,val event:Int,val cue:Int,val seq:Int,val winner:Int) {
    val scene get()=if(mode==Phase.LOBBY) 0 else game.asset
    fun occupants(i:Int)=1+(i+pattern+wave).mod(4)
    fun remaining()=players.count { it.playing }
    fun sideSize(side:Int)=players.count { it.playing && it.side==side }
    fun soloTug()=scene==2 && (mode==Phase.READY || mode==Phase.LIVE) && remaining()==1 && sideSize(1)==1
    fun moving()=game==Round.MINGLE && t-wave*12<2.8f
}

internal class Trials(val seed:Int=0) {
    val runners=MutableList(MAX_PLAYERS){ Runner(it,active=it==0) }
    var phase=Phase.LOBBY
    var round=Round.LIGHT
    var t=0f
    var countdown=0f
    var practice=false
    var tension=0f
    var wave=0
    private var velocity=0f
    private var note=""
    private var until=0f
    private var count=0
    private var cue=0
    private var seq=0
    private val last=IntArray(MAX_PLAYERS)
    private val lastBeat=IntArray(MAX_PLAYERS){-1}
    private val pattern=seed.mod(4)
    init { spawn() }
    var winner=-1
        private set
    private var targetGroup=5
    fun number()=targetGroup
    private fun contenders()=runners.filter {it.active && !it.outOfPlay}
    private var competitive=false
    private var tugEntrants=0
    private val finishes=IntArray(MAX_PLAYERS)
    private fun champion(p:Runner) {
        winner=p.id
        contenders().forEach {it.outOfPlay=it.id!=winner;it.done=it.id==winner}
        phase=Phase.FINISH
        announce("P${winner+1} wins",4)
    }
    private fun eliminate(p:Runner,reason:String) {
        p.outOfPlay=true
        if(contenders().isEmpty()) fail(reason) else announce(reason,3)
    }
    fun occupants(i:Int)=1+(i+pattern+wave).mod(4)
    fun snapshot()=MatchFrame(phase,round,t,countdown,practice,runners.map { it.copy() },wave,number(),pattern,
        tension,note,until,count,cue,seq,winner)
    private fun announce(text:String,type:Int=1,seconds:Float=.72f) {
        count++;cue=type;note=text;until=t+seconds
    }
    private fun spawn() {
        val alive=contenders()
        targetGroup=when {
            alive.size==1->2+(seed/4+wave*3).mod(4)
            wave==2 && alive.size>=4->4
            else->5
        }
        if(round==Round.TUG) tugEntrants=alive.size
        var slot=0
        for(i in runners.indices) {
            val p=Runner(i,active=runners[i].active,outOfPlay=runners[i].outOfPlay)
            runners[i]=p
            if(!p.active || p.outOfPlay) continue
            val lane=slot++
            if(phase==Phase.LOBBY) { p.x=((lane%5+2)%5-2)*1.6f;p.z=3f-lane/5*2f }
            else when(round) {
                Round.LIGHT -> {p.z=-20f;p.x=((lane+1)/2)*(if(lane%2==0) -1.85f else 1.85f);p.face=3.14159f}
                Round.ROPE -> {p.z=12.28f;p.y=.26f}
                Round.TUG -> {
                    p.side=if(lane%2==0) 1 else -1
                    p.x=tugX(p.side,lane/2,0f)
                    p.face=p.side*1.57f}
                Round.MINGLE -> {
                    val a=6.283185f*lane/alive.size
                    p.x=cos(a)*4.6f;p.z=sin(a)*4.6f;p.y=-1.27f
                }
                Round.CLIMB -> {p.x=boardX(0);p.z=boardZ(0);p.y=boardY(0)}
            }
        }
    }
    fun lobby() { runners.forEach { it.outOfPlay=false };winner=-1;phase=Phase.LOBBY;t=0f;wave=0;note="";spawn() }
    fun start(which:Round,training:Boolean) {
        val advance=phase==Phase.CLEARED && !training && which.ordinal==round.ordinal+1
        if(!advance) {
            runners.forEach { it.outOfPlay=false }
            finishes.fill(0)
            competitive=contenders().size>1 && !training
        }
        winner=-1
        phase=Phase.READY;round=which;t=0f;wave=0;tension=0f;velocity=0f
        countdown=2.5f;practice=training;note="";until=0f;lastBeat.fill(-1)
        spawn();announce(which.tip,1,0f)
    }
    fun next() {
        if(phase==Phase.CLEARED && !practice && round!=Round.CLIMB)
            start(Round.entries[round.ordinal+1],false)
        else lobby()
    }
    private fun fail(reason:String) {
        if(phase!=Phase.LIVE)return
        phase=Phase.FAILED;announce(reason,3)
    }
    private fun clear() {
        phase=Phase.CLEARED
        announce("Qualified",4)
    }
    fun step(input:List<Touch?>) {
        seq++
        for(i in 1 until MAX_PLAYERS) {
            if(input.getOrNull(i)==null) runners[i].active=false
            else if(phase==Phase.LOBBY && !runners[i].active) {
                runners[i].active=true
                runners[i].x=((i%5+2)%5-2)*1.6f;runners[i].z=3f-i/5*2f
            }
        }
        if(phase==Phase.READY) {
            // Lock the two rosters at the end of the countdown, after any departures.
            if(round==Round.TUG && runners.count { it.playing }!=tugEntrants) spawn()
            countdown-=DT
            if(countdown<=0f) { phase=Phase.LIVE;announce("Go",1,.38f) }
            for(i in runners.indices) last[i]=input.getOrNull(i)?.use ?: 0
            return
        }
        if(phase!=Phase.LIVE && phase!=Phase.LOBBY) return
        val old=t
        t+=DT
        val team=contenders()
        if(team.isEmpty()) { fail("No players left");return }
        if(phase==Phase.LIVE && round==Round.TUG && tugEntrants>1 && team.all {it.side==team.first().side}) {
            finishTug(team,team.first().side)
            return
        }
        if(phase==Phase.LIVE && t>=round.limit) {
            when {
                round==Round.CLIMB && competitive -> champion(team.minWith(finishOrder))
                round==Round.TUG && team.any {it.side<0} && team.any {it.side>0}->finishTug(team,if(abs(tension)<.001f) team.minWith(finishOrder).side else if(tension>0) 1 else -1)
                team.none {it.done} -> fail("Time ran out")
                else -> {team.filterNot {it.done}.forEach {it.outOfPlay=true};clear()}
            }
            return
        }
        if(phase==Phase.LIVE && round==Round.LIGHT && light(t)!=light(old))
            announce(listOf("Run","Brake","Freeze")[light(t)],if(light(t)==2) 2 else 1,.4f)

        val live=phase==Phase.LIVE
        for((slot,p) in team.withIndex()) {
            val c=input.getOrNull(p.id) ?: Touch()
            val pressed=c.use!=last[p.id]
            last[p.id]=c.use
            p.hit=max(0f,p.hit-DT)
            if(!live) {
                drive(p,c.x*.845f-c.z*.535f,-c.z*.845f-c.x*.535f,6f)
                p.x=p.x.coerceIn(-17.5f,13.3f);p.z=p.z.coerceIn(-13.2f,11f)
            } else if(!p.done) when(round) {
                Round.LIGHT -> {
                    val speed=if(c.toss>0) 6.55f else 5.2f
                    drive(p,-c.x,if(c.toss>0) 1f else c.z,speed)
                    p.x=p.x.coerceIn(-13.8f,13.8f);p.z=max(-22f,p.z)
                    if(light(t)==2 && hypot(p.vx,p.vz)>.34f) eliminate(p,"${p.tag} moved on red")
                    if(p.z>=20.5f && !p.outOfPlay) { p.done=true;finishes[p.id]+=seq }
                }
                Round.ROPE -> {
                    val before=ropeETA(old)
                    if(pressed && p.y<=.261f && p.vy<=0f) { p.vy=5.8f;announce("Jump",1,.3f) }
                    val speed=if(c.toss>0) 3.77f else c.x*3.7f
                    p.vz+=(speed-p.vz)*.22f
                    p.z=(p.z-p.vz*DT).coerceIn(-13f,12.33f)
                    p.stride+=abs(p.vz)*DT*3.6f
                    p.face=if(p.vz>=0) 0f else 3.14159f
                    p.vy-=15.4f*DT;p.y+=p.vy*DT
                    if(p.y<=.26f) {p.y=.26f;p.vy=0f}
                    // Sweep at the bridge centreline. Test the crossing between ticks, including the runner's footprint.
                    if(ropeETA(t)>before && abs(p.z)<9.93f && p.y<.58f) eliminate(p,"${p.tag} caught the rope")
                    if(abs(p.z)<.54f && p.y<=.261f && !p.outOfPlay) eliminate(p,"${p.tag} missed the gap")
                    if(p.z<=-12.7f && !p.outOfPlay) {p.done=true;finishes[p.id]+=seq}
                }
                Round.MINGLE -> {
                    val local=t-wave*12
                    if(local<2.8f) {
                        val a=local*1.16f+slot*6.283185f/team.size
                        p.x=cos(a)*4.6f;p.z=sin(a)*4.6f;p.y=-1.27f;p.face=a+3.14159f
                    } else {
                        if(pressed && p.boost<=0f) p.boost=1.28f
                        p.boost=max(0f,p.boost-DT)
                        drive(p,c.x,-c.z,if(p.boost>1.06f) 11f else 6.4f)
                        val radius=hypot(p.x,p.z)
                        // Transfer blocked motion to the tangent so a direct approach slides around the post.
                        if(radius<1.7f && radius>.01f) {
                            val nx=p.x/radius;val nz=p.z/radius
                            val normal=min(0f,nx*p.vx+nz*p.vz)
                            val turn=if(nx*p.vz-nz*p.vx<0) -1f else 1f
                            p.vx-=normal*(nx-.48f*turn*nz)
                            p.vz-=normal*(nz+.48f*turn*nx)
                            p.x+=normal*.48f*turn*nz*DT
                            p.z-=normal*.48f*turn*nx*DT
                        }
                        val r=radius.coerceIn(1.7f,15.45f)/max(.001f,hypot(p.x,p.z))
                        p.x*=r;p.z*=r
                        p.y=if(radius<8.24f) -1.27f else -1.42f
                        p.choice=(0..3).firstOrNull {hypot(p.x-gateX(it),p.z-gateZ(it))<1.66f} ?: -1
                    }
                }
                Round.TUG -> {
                    val turn=((t+.44f)/.88f).toInt()
                    if(pressed && lastBeat[p.id]!=turn) {
                        lastBeat[p.id]=turn
                        val error=beat(t)
                        val good=error<.185f
                        velocity+=p.side*(if(error<.085f) 3.8f else if(good) 2.72f else -.64f)/team.count {it.side==p.side}
                        p.hit=if(good) .32f else .11f
                        announce(if(error<.085f) "Perfect pull" else if(good) "Good pull" else "Off beat",if(good) 1 else 2)
                    }
                }
                Round.CLIMB -> climb(p,pressed)
            }
            if(phase==Phase.FAILED) return
        }
        if(!live) return
        if(round==Round.TUG) {
            val left=team.filter {it.side>0}
            val right=team.filter {it.side<0}
            fun hold(players:List<Runner>)=players.count {input.getOrNull(it.id)?.toss==1}.toFloat()/players.size
            val opposed=right.isNotEmpty()
            val resistance=if(opposed) 1.34f*hold(right) else 2.95f+.46f*sin(t*2.4f)
            velocity-=(resistance-1.34f*hold(left))*DT
            velocity*=exp(-3.15f*DT)
            tension+=velocity*DT
            for(group in listOf(left,right)) for((k,p) in group.withIndex())
                p.x=tugX(p.side,k,tension)
            if(tension<=-4.25f) {
                if(opposed) finishTug(team,-1) else fail("The other team took the line")
            } else if(tension>=4.25f) finishTug(team,1)
            return
        }
        if(round==Round.MINGLE) {
            for(i in 0..3) {
                val group=team.filter {it.choice==i}
                val need=number()-occupants(i)
                if(need>0 && group.size>=need && group.any { !it.done }) {
                    val selected=group.sortedWith(compareByDescending<Runner>{it.done}.thenBy {hypot(it.x-gateX(i),it.z-gateZ(i))})
                    selected.take(need).forEach {it.done=true}
                    selected.drop(need).forEach {it.choice=-1}
                    announce("Group complete",4)
                }
            }
            if(t-wave*12>=11.98f) {
                for(p in team) if(!p.done) eliminate(p,"The doors closed")
                if(phase==Phase.FAILED) return
            }
        }
        if(round==Round.CLIMB && !practice && team.any {it.done}) {
            champion(team.filter {it.done}.minWith(finishOrder))
            return
        }
        if(contenders().all { it.done }) {
            if(round==Round.MINGLE && wave<2) {wave++;t=wave*12f;spawn();announce("New group",4)}
            else clear()
        }
    }
    // On a same-tick finish, prefer the faster qualifier from the two races.
    private val finishOrder=compareByDescending<Runner> {it.square}.thenByDescending {it.progress}
        .thenBy {finishes[it.id]}.thenBy { (it.id+seed).mod(MAX_PLAYERS) }
    private fun finishTug(team:List<Runner>,side:Int) {
        for(p in team) { p.outOfPlay=p.side!=side;p.done=!p.outOfPlay }
        clear()
    }
    private fun drive(p:Runner,x:Float,z:Float,speed:Float) {
        val n=max(1f,hypot(x,z))
        val k=if(x*x+z*z<.01f) .51f else .24f
        p.vx+=(x*speed/n-p.vx)*k;p.vz+=(z*speed/n-p.vz)*k
        p.x+=p.vx*DT;p.z+=p.vz*DT
        p.stride+=hypot(p.vx,p.vz)*DT*3.36f
        if(abs(x)+abs(z)>.02f) {
            val delta=atan2(x,-z)-p.face
            p.face+=atan2(sin(delta),cos(delta))*.34f
        }
    }
    private fun climb(p:Runner,pressed:Boolean) {
        if(p.square==p.target && pressed) {
            val step=meter(t)
            p.target=min(LAST,p.square+step);p.progress=0f
            announce("+$step steps",1)
        }
        if(p.square==p.target) return
        val special=p.transition>=0
        val dest=if(special) p.target else p.square+1
        val ladder=dest>p.square && (special || boardX(dest)!=boardX(p.square))
        p.progress=min(1f,p.progress+DT/(if(special) .81f else if(ladder) .55f else .178f))
        val f=p.progress
        p.x=boardX(p.square)*(1-f)+boardX(dest)*f
        p.z=boardZ(p.square)*(1-f)+boardZ(dest)*f
        if(ladder && !special) p.z+=(if(p.z<0) -1 else 1)*sin(f*3.141593f)*2.22f
        p.y=boardY(p.square)*(1-f)+boardY(dest)*f+sin(f*3.141593f)*(if(special) .32f else .18f)
        p.face=if(ladder) -1.57f else if(boardZ(dest)<boardZ(p.square)) 0f else 3.141593f
        p.stride+=.42f
        if(f>=1f) {
            p.square=dest;p.progress=0f
            if(dest==LAST) {p.done=true;return}
            if(special) p.transition=-1
            else if(dest==p.target) {
                val link=ladders[dest] ?: slides[dest] ?: return
                p.transition=dest;p.target=link
                announce(if(link>dest) "Ladder!" else "Slide!",if(link>dest) 4 else 2)
            }
        }
    }
}
