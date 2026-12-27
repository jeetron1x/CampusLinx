package com.campuslinx.unofficial.depot

import com.campuslinx.unofficial.physics.Touch
import kotlin.math.*

internal const val DT=1f/60
internal enum class Mode { LOBBY, SEARCH, PLATFORM, LOST, ESCAPED }
internal enum class Job { FUSE, DIAL, PUMP, LIFT, CODE, BOARD }
internal data class Station(val x:Float,val z:Float,val name:String,val job:Job)
internal val stops=listOf(
    Station(5.25f,2.25f,"East fuse",Job.FUSE),
    Station(10.25f,-9.75f,"Signal tuner",Job.DIAL),
    Station(-6.25f,-10.75f,"Breaker",Job.PUMP),
    Station(-6.25f,2.25f,"Service lift",Job.LIFT),
    Station(-6.25f,-8.25f,"Dispatch keypad",Job.CODE),
    Station(1.25f,-6.25f,"Brake wheel",Job.PUMP),
    Station(2.25f,5.25f,"Depart",Job.BOARD))
internal val crates=listOf(-4.25f to -4.25f,-1.25f to 2.25f,-5.75f to 5.25f)
internal class Layout(lines:List<String>) {
    val wall=BooleanArray(52*52){ lines[it/52][it%52]=='#' }
    private val platform=BooleanArray(52*52) {
        val x=cx(it);val z=cz(it)
        x !in -8.5f..2.75f || abs(z)>11.5f || crates.any { (a,b)->abs(a-x)<1f && abs(b-z)<1f }
    }
    fun cx(i:Int)=(i%52)*.5f-12.75f
    fun cz(i:Int)=(i/52)*.5f-12.75f
    fun cell(x:Float,z:Float)=((z+13)*2).toInt().coerceIn(0,51)*52+((x+13)*2).toInt().coerceIn(0,51)
    fun solid(x:Float,z:Float,rail:Boolean)= (if(rail) platform else wall)[cell(x,z)]
    fun clear(x:Float,z:Float,rail:Boolean,r:Float=.21f)=
        !solid(x-r,z-r,rail) && !solid(x+r,z-r,rail) && !solid(x-r,z+r,rail) && !solid(x+r,z+r,rail)
    fun walkable(x:Float,z:Float,rail:Boolean)=clear(x,z,rail) &&
        stops.indices.none { (it>=4)==rail && abs(stops[it].x-x)<.56f && abs(stops[it].z-z)<.56f }
    fun sight(x:Float,z:Float,u:Float,v:Float,rail:Boolean):Boolean {
        val steps=(hypot(x-u,z-v)*7).toInt()+1
        for(i in 1..steps) if(solid(x+(u-x)*i/steps,z+(v-z)*i/steps,rail)) return false
        return true
    }
    private val queue=IntArray(2704)
    private val from=IntArray(2704)
    private val directions=intArrayOf(1,-1,52,-52)
    // Walk backwards from a target, returning the next clear cell around a corner.
    fun next(x:Float,z:Float,u:Float,v:Float,rail:Boolean):Int {
        val start=cell(x,z);val end=cell(u,v)
        val mask=if(rail) platform else wall
        if(start==end)return end
        from.fill(-1);from[end]=end;queue[0]=end
        var top=1;var k=0
        while(k<top) {
            val cur=queue[k++]
            for(d in directions) {
                val i=cur+d
                if(i !in mask.indices || mask[i] || from[i]>=0) continue
                if(i==start)return cur
                from[i]=cur;queue[top++]=i
            }
        }
        return -1
    }
}
internal data class Explorer(val id:Int,var active:Boolean=false,var x:Float=0f,var z:Float=0f,
    var yaw:Float=0f,var pitch:Float=0f,var stride:Float=0f,var sprint:Float=1f,var pulse:Float=0f,
    var scare:Float=0f,var fallen:Float=0f,var grace:Float=0f,var vx:Float=0f,var vz:Float=0f,
    var focus:Int=-1,var action:Float=0f,var hint:Int=-1,var guide:Int=-1)
internal data class TrainFrame(val mode:Mode,val rail:Boolean,val time:Float,val crew:List<Explorer>,
    val mx:Float,val mz:Float,val angle:Float,val chase:Boolean,val stun:Float,val flags:Int,
    val dial:Int,val code:Int,val taps:Int,val alarm:Float,val signal:Int,val sound:Int,val note:String,val until:Float) {
    fun complete(i:Int)=flags and (1 shl i)!=0
}
internal fun pack(yaw:Float,pitch:Float,hold:Boolean,sprint:Boolean,button:Int=0):Int {
    val a=((yaw.mod(6.2831855f))*1000).roundToInt()
    val b=((pitch.coerceIn(-1f,1f)+1)*1000).roundToInt()
    return a or (b shl 13) or (if(hold) 1 shl 24 else 0) or (if(sprint) 1 shl 25 else 0) or (button shl 26)
}
internal fun needle(t:Float)=sin(t*3.6f)
internal class LastTrain(val map:Layout,private val seed:Int=0) {
    var mode=Mode.LOBBY
    var rail=false
    var time=0f
    val crew=MutableList(4){Explorer(it,it==0)}
    var mx=-2.25f;var mz=-6.75f;var angle=0f
    var chase=false;var stun=0f
    var flags=0;var dial=0;var code=0;var taps=0
    var alarm=0f
    private var note="";private var until=0f;private var signal=0;private var sound=0
    private val lastUse=IntArray(4)
    private val lastFlash=IntArray(4)
    private var hunt=0f
    private var target=0
    private var lastPath=-1
    private var soloLives=1
    private var run=0
    init {reset(false)}
    fun frame()=TrainFrame(mode,rail,time,crew.map {it.copy()},mx,mz,angle,chase,stun,flags,dial,code,taps,alarm,signal,sound,note,until)
    fun complete(i:Int)=flags and (1 shl i)!=0
    fun open(i:Int)=i in (if(rail) 4..6 else 0..3) && !complete(i) && when(i) {
        3->flags and 7==7
        6->flags and 48==48
        else->true
    }
    private fun say(txt:String,sfx:Int=1) {signal++;sound=sfx;note=txt;until=time+1.75f}
    private fun spawn(i:Int) {
        crew[i]=Explorer(i,crew[i].active,if(rail) -2.25f+i*.76f else 5.25f+i*.78f,9.25f,grace=4f)
    }
    fun reset(start:Boolean) {
        time=0f;mode=if(start) Mode.SEARCH else Mode.LOBBY;rail=false
        flags=0;dial=0;taps=0;alarm=0f;stun=0f;chase=false;hunt=0f;target=0
        if(start)run++
        code=listOf(231,312,132,321,213,123)[(seed+run).mod(6)]
        soloLives=1;mx=-1.25f;mz=-6.75f;angle=0f;lastPath=-1
        for(i in crew.indices)spawn(i)
        if(start) say("Restore all three circuits",1)
    }
    private fun advance(i:Int) {
        flags=flags or (1 shl i)
        taps=0
        say(stops[i].name+" online",2)
        if(i==3) {
            rail=true;mode=Mode.PLATFORM
            mx=-6f;mz=-10.25f;stun=3f;hunt=0f;chase=false;lastPath=-1
            for(k in crew.indices)spawn(k)
            say("Platform 7   /   Release the train",5)
        } else if(i==6) {
            mode=Mode.ESCAPED;say("All aboard",5)
        }
    }
    private fun lost() {mode=Mode.LOST;say("Signal lost",3)}
    fun step(pads:List<Touch?>) {
        for(i in 1..3) {
            if(pads.getOrNull(i)==null)crew[i].active=false
            else if(mode==Mode.LOBBY)crew[i].active=true
        }
        if(mode==Mode.LOBBY) {
            for(i in crew.indices) {
                lastUse[i]=pads.getOrNull(i)?.use ?: 0
                lastFlash[i]=pads.getOrNull(i)?.dash ?: 0
            }
            return
        }
        if(mode==Mode.LOST || mode==Mode.ESCAPED)return
        time+=DT
        alarm=max(0f,alarm-DT)
        stun=max(0f,stun-DT)
        for(p in crew) if(p.active) {
            val c=pads.getOrNull(p.id) ?: Touch()
            val tap=c.use!=lastUse[p.id];val flash=c.dash!=lastFlash[p.id]
            lastUse[p.id]=c.use;lastFlash[p.id]=c.dash
            p.pulse=max(0f,p.pulse-DT);p.grace=max(0f,p.grace-DT)
            if(p.scare>0) {
                p.scare=max(0f,p.scare-DT)
                if(p.scare==0f) {
                    if(crew.count {it.active}==1) {
                        if(soloLives--<=0) {lost();return}
                        spawn(p.id);stun=3f;say("Last chance",1)
                    } else {
                        p.fallen=18f
                        say("P${p.id+1} needs help",3)
                    }
                }
                continue
            }
            if(p.fallen>0) {
                p.fallen=max(.001f,p.fallen-DT)
                if(p.fallen<.01f || crew.none {it.active && it.fallen<=0}) {lost();return}
                continue
            }
            p.yaw=(c.toss and 8191).coerceAtMost(6283)*.001f
            p.pitch=((c.toss ushr 13 and 2047)*.001f-1).coerceIn(-1f,1f)
            val hold=c.toss and (1 shl 24)!=0
            val fast=c.toss and (1 shl 25)!=0 && p.sprint>.03f && hypot(c.x,c.z)>.2f
            p.sprint=(p.sprint+DT*(if(fast) -.22f else .107f)).coerceIn(0f,1f)
            val speed=(if(fast)5.5f else 3.25f)/max(1f,hypot(c.x,c.z))
            val s=sin(p.yaw);val co=cos(p.yaw)
            p.vx+=((co*c.x+s*c.z)*speed-p.vx)*.29f
            p.vz+=((s*c.x-co*c.z)*speed-p.vz)*.29f
            val nx=p.x+p.vx*DT;val nz=p.z+p.vz*DT
            val ox=p.x;val oz=p.z
            if(map.walkable(nx,p.z,rail))p.x=nx else p.vx=0f
            if(map.walkable(p.x,nz,rail))p.z=nz else p.vz=0f
            p.stride+=hypot(ox-p.x,oz-p.z)*3.3f
            if(flash && p.pulse<=0f) {
                p.pulse=8f
                val d=hypot(mx-p.x,mz-p.z)
                if(d<8f && (mx-p.x)*s-(mz-p.z)*co>d*.53f && map.sight(p.x,p.z,mx,mz,rail)) {
                    stun=4.1f;hunt=0f;say("Stunned   /   Move",4)
                } else say("Flash discharged",4)
            }
            val rescue=crew.firstOrNull {it.active && it.fallen>0 && hypot(p.x-it.x,p.z-it.z)<1.85f && map.sight(p.x,p.z,it.x,it.z,rail)}
            val nearby=stops.indices.filter {open(it)}.minByOrNull {hypot(stops[it].x-p.x,stops[it].z-p.z)} ?: -1
            p.hint=nearby
            val station=stops.getOrNull(nearby)
            val close=station!=null && hypot(p.x-station.x,p.z-station.z)<1.7f && map.sight(p.x,p.z,station.x,station.z,rail)
            val focus=if(rescue!=null) 10+rescue.id else if(close)nearby else -1
            if(focus!=p.focus){p.focus=focus;p.action=0f}
            if(station!=null && (p.guide<0 || (time*60).toInt()%6==0)) p.guide=map.next(p.x,p.z,station.x,station.z,rail)
            if(focus<0)continue
            if(rescue!=null) {
                p.action=if(hold)p.action+DT else 0f
                if(p.action>=1.25f) {rescue.fallen=0f;rescue.grace=3.5f;say("P${rescue.id+1} revived",2)}
                continue
            }
            when(stops[focus].job) {
                Job.FUSE,Job.LIFT,Job.BOARD->{
                    p.action=if(hold)p.action+DT else 0f
                    if(p.action>=1.25f) {
                        advance(focus)
                        if(focus==3 || focus==6)return
                    }
                }
                Job.PUMP->if(tap) {
                    taps++;say("Turn   $taps / 6")
                    if(taps>=6)advance(focus)
                }
                Job.DIAL->if(tap) {
                    if(abs(needle(time))<.43f)advance(focus)
                    else {alarm=3f;say("Missed   /   Alarm raised",3)}
                }
                Job.CODE->if(tap) {
                    val digit=c.toss ushr 26 and 3
                    val wanted=code/(if(dial==0) 100 else if(dial==1) 10 else 1)%10
                    if(digit==wanted) {
                        dial++;say("Contact $dial / 3")
                        if(dial==3)advance(4)
                    } else {dial=0;alarm=3f;say("Wrong sequence",3)}
                }
            }
        }
        if(time>8f) monster()
    }
    private fun monster() {
        val candidates=crew.filter {it.active && it.fallen==0f && it.scare==0f && it.grace==0f}
        val p=candidates.minByOrNull {hypot(it.x-mx,it.z-mz)} ?: return
        val d=hypot(p.x-mx,p.z-mz)
        val visible=map.sight(mx,mz,p.x,p.z,rail)
        if((visible && d<9f) || (d<7f && hypot(p.vx,p.vz)>4f) || alarm>0)hunt=4.6f
        hunt=max(0f,hunt-DT)
        chase=hunt>0 && stun<=0
        if(stun>0)return
        if(d<1.23f && visible) {
            p.scare=1.92f;stun=3.3f;hunt=0f;p.action=0f
            say("Caught",6);return
        }
        if(lastPath<0 || (time*60).toInt()%7==0 || target!=p.id || lastPath==map.cell(mx,mz)) {
            lastPath=map.next(mx,mz,p.x,p.z,rail);target=p.id
        }
        if(lastPath<0)return
        val tx=if(visible) p.x else map.cx(lastPath)
        val tz=if(visible) p.z else map.cz(lastPath)
        val theta=atan2(tx-mx,tz-mz)
        angle+=atan2(sin(theta-angle),cos(theta-angle))*.18f
        val step=(if(chase) if(rail)3.42f else 3.05f else 1.13f)*DT
        val nx=mx+sin(theta)*step;val nz=mz+cos(theta)*step
        if(map.clear(nx,mz,rail,.18f))mx=nx
        if(map.clear(mx,nz,rail,.18f))mz=nz
    }
}
