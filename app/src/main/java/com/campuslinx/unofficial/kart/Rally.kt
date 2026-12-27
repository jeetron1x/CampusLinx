package com.campuslinx.unofficial.kart

import com.campuslinx.unofficial.physics.Touch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal val courses=listOf("Neon Circuit","Copper Pass","Sugar Coast","Grandstand","Twin Rings","Midnight Bay","Orbital Run","Storm City")
internal val bodies=listOf("Blue Seven","Cucumber","B Dasher","Sprinter")
internal val tuning=listOf("Balanced","Corner grip","Top speed","Quick launch")
internal const val LAPS=2
internal const val DT=1f/60
internal enum class RaceMode { PIT, GRID, LIVE, WON, LOST }
internal enum class Prop { CELL, BLOCK, RAMP, ROLLER, PAD, GATE }
internal data class Feature(val kind:Prop,val at:Float,val lane:Float,val phase:Float) {
    fun x(time:Float)=when(kind) {
        Prop.ROLLER -> 4.8f*sin(time*1.46f+phase)
        Prop.GATE -> 3.6f*cos(time*1.22f+phase)
        else -> lane
    }
    val width get()=when(kind) {
        Prop.CELL -> .74f
        Prop.BLOCK -> 1.23f
        Prop.ROLLER -> 1.13f
        Prop.GATE -> 2.46f
        else -> 1.9f
    }
}
internal class Course(bytes:ByteArray,val index:Int) {
    private val data=FloatArray(bytes.size/4).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
    val length=data.size/8
    val goal=length*LAPS.toFloat()
    val limit=ceil(goal/18.8f+6)
    val props=buildList {
        val order=listOf(Prop.CELL,Prop.BLOCK,Prop.PAD,Prop.ROLLER,Prop.CELL,Prop.GATE,Prop.RAMP,Prop.BLOCK,Prop.CELL,Prop.ROLLER,Prop.PAD,Prop.GATE)
        for(j in 0..11) {
            val at=45f+(length-86f)*j/11f
            val offset=when((index+j*5)%3){0->-3.7f;1->0f;else->3.7f}
            add(Feature(order[j],at,offset,(j+index)*1.7f))
        }
        val ramp=first {it.kind==Prop.RAMP}
        add(Feature(Prop.BLOCK,ramp.at+11f,ramp.lane,0f))
        sortBy { it.at }
    }
    fun value(s:Float,k:Int):Float {
        val a=floor(s).toInt()
        val i=a.mod(length)*8+k
        val j=(a+1).mod(length)*8+k
        return data[i]+(data[j]-data[i])*(s-a)
    }
    fun ahead(s:Float,at:Float)=(at-s+length*.5f).mod(length.toFloat())-length*.5f
}
internal data class Driver(val id:Int,var human:Boolean=false,var body:Int=0,var s:Float=0f,var x:Float=0f,
    var speed:Float=0f,var sideways:Float=0f,var steer:Float=0f,var slide:Float=0f,
    var turbo:Float=0f,var shield:Float=0f,var hit:Float=0f,var air:Float=0f,var vy:Float=0f,
    var finish:Float=0f,var points:Int=0,var event:Int=0,var cue:Int=0,var braking:Boolean=false,
    var drifting:Boolean=false,var landing:Float=0f,var collected:Int=0) {
    val tag get()=if(human)"P${id+1}" else "CPU ${id+1}"
}
internal data class Grid(val mode:RaceMode,val track:Int,val time:Float,val cars:List<Driver>,val charge:Int,
    val need:Int,val count:Int,val start:Int,val tick:Int) {
    fun rank(d:Driver)=1+cars.count { it.s>d.s || it.finish>0 && (d.finish==0f || it.finish<d.finish) }
}
internal class Rally(val tracks:List<Course>) {
    var track=3
    val course get()=tracks[track]
    var mode=RaceMode.PIT
    var time=0f
    var charge=0
    var need=3
    var tick=0
    var count=1
    private var loading=0
    var start=0
    val cars=MutableList(4){Driver(it,it==0,it)}
    private val fired=IntArray(4)
    private val ready=BooleanArray(4)
    fun view()=Grid(mode,track,time,cars.map {it.copy()},charge,need,count,start,tick)
    fun pit() {mode=RaceMode.PIT;time=0f;charge=0}
    fun start() {
        start++;loading=0;mode=RaceMode.GRID;time=-3.2f;charge=0
        count=cars.count {it.human}
        need=2+count
        for(i in cars.indices) {
            val old=cars[i]
            cars[i]=Driver(i,old.human,old.body,-2f-(i/2)*4.2f,if(i%2==0)-1.69f else 1.69f)
            ready[i]=i==0
        }
    }
    private fun Driver.fx(k:Int){cue=k;event++}
    private fun Driver.impact(direction:Float) {
        if(hit>0f || finish>0)return
        if(shield>0f){shield=0f;hit=.23f;fx(6);return}
        speed*=.48f;sideways=direction*6.2f;hit=.63f;slide=0f;turbo=0f;fx(1)
    }
    private fun boost() {
        charge=0
        for(p in cars) if(p.human && p.finish==0f) {
            p.turbo=2.75f;p.shield=3.65f;p.fx(3)
        }
    }
    fun step(input:List<Touch?>) {
        tick++
        for(p in cars) {
            val pad=input.getOrNull(p.id)
            if(mode==RaceMode.PIT) {
                p.human=p.id==0 || pad!=null
                p.body=if(p.human && pad!=null)pad.dash.coerceIn(0,3) else p.id
            } else if(pad==null && p.id!=0 && p.human) {
                p.human=false;count--;need=2+count
                charge=min(need,charge)
            }
            if(mode==RaceMode.GRID) {
                if(p.human && pad!=null && pad.toss and 4!=0) ready[p.id]=true
                fired[p.id]=pad?.use ?: 0
            }
        }
        if(mode==RaceMode.GRID) {
            if(cars.all { !it.human || ready[it.id] } || ++loading>480) time+=DT
            if(time>=0f) {time=0f;mode=RaceMode.LIVE}
            return
        }
        if(mode!=RaceMode.LIVE)return
        time+=DT
        for(p in cars) if(p.finish==0f) {
            val c=if(p.human)input.getOrNull(p.id) ?: Touch() else bot(p)
            if(p.human && c.use!=fired[p.id] && charge>=need) boost()
            fired[p.id]=c.use
            drive(p,c)
        }
        for(i in 0..2)for(j in i+1..3)contact(cars[i],cars[j])
        if(cars.all { !it.human || it.finish>0 }) mode=RaceMode.WON
        else if(time>=course.limit) mode=RaceMode.LOST
    }
    private fun bot(p:Driver):Touch {
        val bend=course.value(p.s+10f,6)
        var target=(sin(time*.86f+p.id*2.1f)*2.65f+30*bend).coerceIn(-4f,4f)
        val next=course.props.firstOrNull { course.ahead(p.s,it.at) in 0f..24f }
        if(next!=null) {
            val x=next.x(time+course.ahead(p.s,next.at)/max(7f,p.speed))
            if(next.kind in listOf(Prop.BLOCK,Prop.GATE,Prop.ROLLER))target=if(x<0)4f else -4f
            else target=x
        }
        return Touch(x=((target-p.x)*.34f-p.sideways*.077f+bend*6f).coerceIn(-1f,1f))
    }
    private fun drive(p:Driver,c:Touch)=with(p) {
        val prev=s
        hit=max(0f,hit-DT);turbo=max(0f,turbo-DT);shield=max(0f,shield-DT)
        landing=max(0f,landing-DT*4)
        val bend=course.value(s,6)
        val grip=if(body==1)1.19f else 1f
        braking=c.toss and 1!=0
        val skid=c.toss and 2!=0 && speed>9f && air==0f && hit==0f
        steer+=(c.x.coerceIn(-1f,1f)-steer)*(if(skid).14f else .21f)
        if(drifting && !skid && slide>.36f) {turbo=max(turbo,.36f+slide);fx(3)}
        drifting=skid
        slide=if(skid) min(1f,slide+abs(steer)*DT*.87f) else 0f
        val maxSpeed=(when(body){1->28.2f;2->31.6f;3->29.2f;else->30f})*(if(human)1f else .80f+.024f*id)
        val corner=(abs(bend)*7.1f/grip).coerceIn(0f,.36f)
        val target=when {braking->3f;turbo>0->40f;else->maxSpeed*(1-corner*(if(skid).52f else 1f))}
        val accel=when {braking->24f;turbo>0->25f;body==3->15f;else->11.3f}
        speed+=(target-speed).coerceIn(-DT*(if(braking)24f else 9f),DT*accel)
        val sidewaysTarget=steer*(if(skid)13.8f else 9.3f)*min(1f,speed/9f)
        val force=(sidewaysTarget-sideways)*(if(skid)3.7f else 6.4f)*grip-bend*speed*speed*.46f
        sideways+=force.coerceIn(-60f,60f)*DT*(if(air>0).14f else 1f)
        x+=sideways*DT
        if(abs(x)>5.78f) {
            val sign=sign(x);x=5.78f*sign
            if(sideways*sign>1.3f && hit<=0){speed*=.82f;hit=.19f;fx(1)}
            sideways=-sign*max(2f,abs(sideways)*.45f)
        }
        s+=speed*DT/(1-bend*x).coerceIn(.82f,1.18f)
        if(air>0 || vy>0) {
            vy-=18f*DT;air+=vy*DT
            if(air<=0){air=0f;vy=0f;landing=1f;fx(5)}
        }
        for((i,prop) in course.props.withIndex()) {
            val dist=course.ahead(prev,prop.at)
            if(dist<0 || dist>=s-prev)continue
            val dx=x-prop.x(time)
            if(abs(dx)>prop.width+.75f)continue
            when(prop.kind) {
                Prop.CELL->if(air<1.75f) {
                    if(collected and (1 shl i)!=0) continue
                    if(human)charge=min(need,charge+1)
                    points++;collected=collected or (1 shl i);fx(2)
                }
                Prop.PAD->if(air<.2f){turbo=1.54f;fx(3)}
                Prop.RAMP->if(air<.2f){vy=8.6f;air=.05f;fx(4)}
                else->if(air<1.05f)impact(if(dx<0)-1f else 1f)
            }
        }
        if(prev<course.length && s>=course.length){collected=0;fx(7)}
        if(s>=course.goal){finish=time;s=course.goal;speed=0f;fx(8)}
    }
    private fun contact(a:Driver,b:Driver) {
        if(a.finish>0 || b.finish>0 || abs(a.air-b.air)>1.12f)return
        val ds=course.ahead(a.s,b.s)
        val dx=b.x-a.x
        if(abs(ds)>2.6f || abs(dx)>1.83f)return
        val overlap=1.83f-abs(dx)
        if(overlap<2.6f-abs(ds)) {
            val sign=if(dx>=0f)1 else -1
            a.x=(a.x-sign*overlap*.51f).coerceIn(-5.78f,5.78f)
            b.x=(b.x+sign*overlap*.51f).coerceIn(-5.78f,5.78f)
            val impulse=max(0f,(a.sideways-b.sideways)*sign*.62f)
            a.sideways-=sign*impulse;b.sideways+=sign*impulse
        } else {
            val rear=if(ds>0)a else b;val front=if(ds>0)b else a
            val impulse=max(0f,(rear.speed-front.speed)*.61f)
            rear.speed-=impulse;front.speed+=impulse
            rear.s-=2.6f-abs(ds)
        }
    }
}
