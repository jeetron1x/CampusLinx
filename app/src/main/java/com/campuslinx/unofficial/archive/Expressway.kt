package com.campuslinx.unofficial.archive

import kotlin.math.*

internal const val RUN_SECONDS=90f
internal const val CRUISE=45f
internal const val PASS_WINDOW=4f
internal const val SPEED_LIMIT=59f

data class RunScore(val points:Int=0,val combo:Int=0,val best:Int=0,val passes:Int=0,
    val hits:Int=0,val until:Float=0f,val charge:Float=.35f,val gain:Int=0,val boosting:Boolean=false)

data class Expressway(val scores:List<RunScore> = List(4){RunScore()}) {
    fun set(id:Int,s:RunScore)=copy(scores=scores.mapIndexed { i,old -> if(i==id) s else old })
    fun ranking(players:List<Explorer>)=players.sortedWith(
        compareByDescending<Explorer>{ scores[it.id].points }.thenBy { scores[it.id].hits }
            .thenByDescending { it.travel }.thenBy { it.id })
}

internal fun streetStart(id:Int)=Explorer(id,Pos(floatArrayOf(-1.8f,1.8f,-5.4f,5.4f)[id],0f))

// Each stream shares one velocity. Bounded offsets keep successive bumpers apart.
// Rendering and simulation sample the same road positions even on a guest device.
internal inline fun trafficAt(seed:Int,t:Float,travel:Float,range:Float,
    visit:(x:Float,z:Float,speed:Float,style:Int)->Unit) {
    for(lane in 0..3) {
        val stream=(lane+seed)%4
        val speed=when(stream){0->16f;1->21f;2->14f;else->18f}
        val gap=when(stream){0->83f;1->104f;2->78f;else->91f}
        val origin=46f+((stream*29+seed*11)%62)+speed*t.coerceAtLeast(0f)-travel
        val rear=if(range>50f) 104f else 10f
        val start=floor((-origin-rear-14f)/gap).toInt().coerceAtLeast(0)
        for(i in start..ceil((range+14f-origin)/gap).toInt()) {
            val hash=(i*1664525+(seed+lane*17)*1013904223).ushr(1)
            val z=origin+i*gap+(hash%25-12)
            if(z in -rear..range) visit((lane-1.5f)*3.6f,z,speed,(hash/71)%23)
        }
    }
}

internal fun Work.driveStreet(e:Explorer,input:Input,dt:Float):Pair<Explorer,Work> {
    val road=requireNotNull(street)
    val old=road.scores[e.id]
    var s=if(timer>=old.until) old.copy(combo=0) else old
    val boost=input.sneak && !input.run && s.charge>0f && e.grace<=0f
    s=s.copy(boosting=boost,charge=if(boost) max(0f,s.charge-dt*.33f) else s.charge)
    val cap=if(boost) SPEED_LIMIT else CRUISE
    val accel=when {
        input.run -> -25f
        boost -> 19f
        e.pace>cap -> -7f
        else -> 12f-8f*e.pace/CRUISE
    }
    var speed=(e.pace+accel*dt).coerceIn(0f,SPEED_LIMIT)
    val steer=input.move.x.coerceIn(-1f,1f)
    val desired=steer*(.68f+.32f*abs(steer))*min(9f,speed*.58f)
    var vx=e.lane+(desired-e.lane)*(1f-exp(-dt*10f))
    var x=e.pos.x+vx*dt
    var dz=speed*dt
    var impact=false
    if(abs(x)>6.55f) {
        x=6.55f*sign(x)
        impact=abs(vx)>1.7f
        vx=-sign(x)*min(3f,abs(vx)*.5f)
    }
    // Test both lateral and longitudinal overlap at <= 1/60 s. A rear hit matches
    // the leader's speed, a side swipe pushes out along the contact normal.
    trafficAt(seed,timer,e.travel,10f) { cx,cz,other,model ->
        val width=contactWidth(e.checkpoint,model)
        val length=contactLength(e.checkpoint,model)
        val before=cz-other*dt
        val side=x-cx
        val edge=abs(side)-width
        if(edge<0f && abs(cz-dz)<length) {
            if(before>=(length-.001f)) {
                dz=min(dz,cz-length)
                impact=impact || speed-other>3f
                speed=min(speed,other)
            } else if(before<=-(length-.001f)) {
                dz=max(dz,cz+length)
                speed=max(speed,other)
            } else {
                val dir=sign(e.pos.x-cx)
                x=cx+dir*(width+.001f)
                vx=dir*2.1f
                impact=true
            }
        } else if(before>=-length && cz-dz< -length && edge in 0f..1.95f && (e.altitude>0f || edge<1.15f) &&
            speed>other+3f && !impact && e.grace<=0f) {
            val chain=min(8,s.combo+1)
            val gain=(if(edge<.6f) 250 else if(edge<1.15f) 150 else 75)*chain
            s=s.copy(points=s.points+gain,combo=chain,best=max(chain,s.best),passes=s.passes+1,
                until=timer+PASS_WINDOW,charge=min(1f,s.charge+.14f),gain=gain)
        }
    }
    // Two neighbouring vehicles may close a diagonal gap in a single tick.
    // Resolve the remaining overlap toward the open lane instead of clipping a trailer.
    trafficAt(seed,timer,e.travel,10f) { cx,cz,_,model ->
        val width=contactWidth(e.checkpoint,model)
        if(abs(cz-dz)<contactLength(e.checkpoint,model)-.002f && abs(x-cx)<width-.0005f) {
            val side=if(x>=cx) 1 else -1
            x=(cx+side*(width+.003f)).coerceIn(-6.55f,6.55f)
            vx=0f
            impact=true
        }
    }
    var grace=max(0f,e.grace-dt)
    if(impact && e.grace<=0f) {
        grace=1.1f
        speed*=.67f
        s=old.copy(combo=0,hits=old.hits+1,until=0f,boosting=false,charge=old.charge*.5f)
    }
    val yaw=atan2(vx,max(speed,18f))*.74f
    val next=e.copy(pos=Pos(x,0f),travel=e.travel+dz,pace=speed,lane=vx,grace=grace,
        altitude=if(abs(steer)>.07f) 1f else e.altitude,stride=(e.stride+dz/.33f)%6.283185f,yaw=yaw,vertical=(e.lane-vx)*.13f)
    return next to copy(street=road.set(e.id,s))
}

// Mirror tips are included in the source bounds. Use the slightly narrower solid body.
internal fun contactWidth(car:Int,model:Int)=(fleetWidth[23+car]+fleetWidth[model])*.465f
internal fun contactLength(car:Int,model:Int)=(fleetLength[23+car]+fleetLength[model])*.5f

internal fun gear(speed:Float)=1+(speed/11f).toInt().coerceIn(0,5)
internal fun gearRev(speed:Float):Float {
    val index=gear(speed)-1
    val base=if(index==0) .14f else .53f
    return base+(1f-base)*((speed-index*11)/11f).coerceIn(0f,1f)
}
