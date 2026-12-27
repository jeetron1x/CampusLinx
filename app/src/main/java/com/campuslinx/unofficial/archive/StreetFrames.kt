package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.lobby.*
import kotlin.math.*

// Render on the guest's frame clock. The unmodified host scene still controls hits, scores and wins.
internal class StreetFrames {
    private var visualSteer=0f
    private var previousTime=0L
    private var lastTravel=0f

    fun sample(next:Scene,pair:FramePair<Scene>?,self:Int,input:Input,now:Long):Scene {
        if(pair==null || next.won)return next
        val a=pair.a
        val b=pair.b
        if(a.work?.mission!=b.work?.mission || a.work?.world?.started!=b.work?.world?.started ||
            b.clock<=0f || b.players.none {it.id==self})return next
        val race=b.work?.mission==Mission.RACE
        val highway=b.work?.street!=null
        val f=pair.ratio
        val dt=if(previousTime==0L)0f else ((now-previousTime)*1e-9f).coerceIn(0f,.06f)
        previousTime=now
        val ahead=if(highway && b.work!!.timer>0f)pair.late else 0f
        fun mix(x:Float,y:Float)=x+(y-x)*f
        fun pos(x:Pos,y:Pos)=x+(y-x)*f
        val players=b.players.map { p->
            val old=a.players.firstOrNull {it.id==p.id} ?:return@map p
            val mine=p.id==self
            // Never drag a respawn across a wall, or rewind a crash into traffic.
            if((old.pos-p.pos).length()>(if(race)32f else 4f) || p.recovery>0f && old.recovery<=0f)return@map p
            var xy=pos(old.pos,p.pos)
            var angle=if(mine && !race)input.yaw else blendAngle(old.yaw,p.yaw,f)
            val speed=mix(old.pace,p.pace)
            val lane=mix(old.lane,p.lane)
            var travel=mix(old.travel,p.travel)+speed*ahead
            if(highway){
                var x=xy.x+lane*ahead
                if(mine){
                    // Immediate steering feedback, bounded to a fraction of a lane.
                    val steer=input.move.x.coerceIn(-1f,1f)
                    val desired=steer*(.68f+.32f*abs(steer))*min(9f,speed*.58f)
                    val correction=if(p.grace>0f)0f else ((desired-lane)*.085f).coerceIn(-.70f,.70f)
                    visualSteer+=(correction-visualSteer)*(1f-exp(-dt*14f))
                    x+=visualSteer
                    angle+=visualSteer*.12f
                    if(travel<lastTravel && lastTravel-travel<5f && p.grace<=0f)travel=lastTravel
                    lastTravel=travel
                }
                xy=Pos(x.coerceIn(-6.55f,6.55f),0f)
            }
            p.copy(pos=xy,yaw=angle,pace=speed,travel=travel,lane=lane,
                stride=if(highway)old.stride+(travel-old.travel)/.33f else blendAngle(old.stride,p.stride,f),
                altitude=mix(old.altitude,p.altitude),vertical=mix(old.vertical,p.vertical),
                crouch=mix(old.crouch,p.crouch))
        }
        val work=if(race && a.work!=null)b.work.copy(timer=mix(a.work.timer,b.work.timer)+ahead) else b.work
        return b.copy(players=players,clock=mix(a.clock,b.clock)+ahead,work=work,guard=pos(a.guard,b.guard),
            facing=blendAngle(a.facing,b.facing,f),gate=mix(a.gate,b.gate))
    }
}
