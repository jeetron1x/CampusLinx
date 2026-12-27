package com.campuslinx.unofficial.archive

// Blend two host frames on a guest's display clock. Never predict or send back a collision.
internal class StreetFrames {
    private var previous:Scene?=null
    private var current:Scene?=null
    private var stamp=0L
    fun sample(next:Scene,now:Long):Scene {
        if(next!==current) {
            previous=current
            current=next
            stamp=now
        }
        val old=previous ?: return next
        val a=old.work ?: return next
        val b=next.work ?: return next
        val length=b.timer-a.timer
        if(next.won || a.timer<=0f || length !in .001f.. .15f) return next
        val alpha=((now-stamp)/1e9f/length).coerceIn(0f,1f)
        fun mix(x:Float,y:Float)=x+(y-x)*alpha
        return next.copy(work=b.copy(timer=mix(a.timer,b.timer)),players=next.players.map { p ->
            val last=old.players.find { it.id==p.id } ?: return@map p
            p.copy(pos=Pos(mix(last.pos.x,p.pos.x),0f),travel=mix(last.travel,p.travel),
                lane=mix(last.lane,p.lane),yaw=mix(last.yaw,p.yaw),
                stride=last.stride+(p.travel-last.travel)*alpha/.33f)
        })
    }
}
