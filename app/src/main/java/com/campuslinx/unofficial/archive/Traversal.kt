package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.archive.Mission.*
import kotlin.math.*

internal const val BURST_RELOAD=1.65f
internal const val BURST_TIME=.36f
internal fun Explorer.canJump()=altitude<=0f && vertical in -1.05f..0f
internal fun curtainBar(i:Int)=if(i==0) 6.85f else 11.02f
internal fun Work.lit(p:Pos)=(0..2).any { (spot(it)-p).length()<1.28f }
internal fun Work.barNear(p:Pos,r:Float)=(0..1).any { !marked(it) && abs(p.z-curtainBar(it))<r }
internal fun platform(i:Int,t:Float)=when(i) {
    0 -> Pos(0f,1.5f)
    1 -> Pos(-1.3f,5.3f)
    2 -> Pos(sin(t*1.05f)*1.55f,9f)
    3 -> Pos(1.3f,12.7f)
    else -> Pos(0f,16.5f)
}
internal fun halfWidth(i:Int)=if(i==0 || i==4) 5.95f else 1.55f
internal fun platformAt(p:Pos,t:Float)=(0..4).firstOrNull {
    val delta=p-platform(it,t)
    abs(delta.x)<halfWidth(it) && abs(delta.z)<1.3f
} ?: -1
internal fun Work.traverse(e:Explorer,old:Explorer,pressed:Boolean,dt:Float):Pair<Work,Explorer> {
    var p=e
    var w=this
    fun reset() {
        p=p.copy(pos=Pos((p.id-1)*1.1f,1.12f),pace=0f,grace=2.2f)
        w=w.copy(notice=1.3f)
    }
    when(mission) {
        SYSTEM -> if(p.grace<=0f && p.pos.z in 6.25f..9.1f && abs(p.pos.x-discharge())<.45f) {
            w=w.copy(progress=progress and (progress-1))
            reset()
        }
        RESCUE -> {
            if(heavy) {
                if(p.pos.z>6.95f) p=p.copy(pos=old.pos)
                val cart=Solid(0f,world.counter,1.6f,1f,1f,"cart")
                if(cart.touches(p.pos,.33f)) {
                    if(old.pos.z<world.counter-.76f && p.pos.z>old.pos.z) {
                        val impulse=(p.pos.z-old.pos.z)*28f
                        w=copy(world=world.copy(momentum=min(3.3f,world.momentum+impulse)))
                    }
                    p=p.copy(pos=old.pos)
                }
            }
        }
        ORBIT -> {
            var vertical=p.vertical
            val wasGrounded=old.altitude==0f && old.vertical==0f
            if(old.canJump() && pressed) vertical=6.2f
            if(wasGrounded && platformAt(old.pos,timer-dt)==2) {
                p=p.copy(pos=p.pos+platform(2,timer)-platform(2,timer-dt))
            }
            val under=platformAt(p.pos,timer)
            var y=old.altitude+vertical*dt-5f*dt*dt
            vertical-=10f*dt
            if(under>=0 && vertical<0 && y<=0 && old.altitude>=0) {
                y=0f;vertical=0f
                if(under==p.checkpoint+1) p=p.copy(checkpoint=under)
                if(p.checkpoint==4) w=copy(world=world.copy(complete=true,winner=p.id))
            }
            p=p.copy(altitude=y,vertical=vertical)
            if(y< -2f) {
                p=p.copy(pos=platform(p.checkpoint,timer),altitude=0f,vertical=0f,pace=0f)
                w=copy(notice=1.05f)
            }
        }
        STAGE -> {
            val rate=when {
                p.grace>0 -> -1.6f
                barNear(p.pos,.51f) -> 3.8f
                lit(p.pos) -> 1.52f
                else -> -.68f
            }
            p=p.copy(exposure=(p.exposure+rate*dt).coerceIn(0f,1f))
            if(p.exposure>=1f) {
                val rope=(1 downTo 0).firstOrNull { marked(it) }
                reset()
                val safe=if(rope==null) p.pos else Pos(if(rope==0) -3.12f else 3.12f,floor.stations[rope].z+.93f)
                p=p.copy(pos=safe,exposure=0f,ability=0f)
            }
        }
        NIGHT -> if(p.grace<=0f && (phantom-p.pos).length()<1.58f && floor.visible(phantom,p.pos,true)) {
            w=w.copy(progress=progress and (progress-1));reset()
        }
        FLOOR7 -> if(progress==3 && sequence<4) {
            val r=(p.pos-guardian).length()
            if(r<1.04f) p=p.copy(pos=old.pos)
            if(phase in 1.78f..2.45f && p.grace<=0f && abs(r-shockRadius)<.32f) {
                val outward=(old.pos-guardian)*(1f/max(.01f,(old.pos-guardian).length()))
                p=p.copy(pos=Stacks.shift(old.pos,outward*1.28f,true,room=floor.solids(true)),grace=.85f)
                w=w.copy(notice=.7f)
            }
        }
        else -> Unit
    }
    return w to p
}
