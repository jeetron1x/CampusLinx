package com.campuslinx.unofficial.archive

import kotlin.math.*

// After Hours: Circuit is the real Shanghai International Circuit Grand Prix loop (5.44 km, 16 turns,
// driven clockwise), reconstructed from the uploaded layout model. Track resamples the embedded 5 m
// survey centreline to a uniform 0.5 m polyline so the car can be projected onto it cheaply every
// tick; the road's real half width varies around the lap and is stored per station in CircuitData.

internal const val LAPS=1
internal const val TRACK_HALF=4.2f          // nominal half width of the retired procedural street; the circuit uses Track.half
internal const val CAR_HALF=.92f            // car half width used against barriers
internal const val RACE_TOP=86f             // top speed (m/s) ~ 310 km/h
internal const val RACE_TURN=25f            // steering grip constant (m/s^2); corner speed = sqrt(TURN / curvature)
internal const val RACE_BRAKE=36f           // braking deceleration (m/s^2)
internal const val RACE_BOOST=12f           // engine acceleration at rest (m/s^2)
internal const val RACE_SPIN=3.0f           // low speed yaw rate cap (rad/s)
internal const val RACE_STEER_RATE=9f       // how fast the steering eases toward the stick (1/s)
internal const val OBSTACLE_R=1.35f         // barricade clearance radius
internal const val CAR_R=1.95f              // car-to-car contact distance

// Medal targets for the single flying lap in seconds. The reference steering bot laps in ~137 s.
internal const val TARGET_GOLD=140f
internal const val TARGET_SILVER=160f
internal const val TARGET_BRONZE=190f
// Co-op: once the first driver finishes, everyone else has this long to cross the line.
internal const val FINISH_WINDOW=45f

// Barricades on the road: distance along the lap to lateral offset (metres). The Shanghai circuit is
// run without them; the mechanism stays for the street tooling and tests.
internal val raceObstacles:List<Pair<Float,Float>> = emptyList()

internal object Track {
    // Width of the smoothing kernel applied to the resampled centreline, in metres.
    private const val SMOOTH=2.0f

    val length:Float
    private val n:Int
    private val fx:FloatArray
    private val fz:FloatArray
    private val halfStations:FloatArray

    init {
        // 1. The surveyed 5 m stations, read as a closed loop (the last station joins back to the first).
        val steps=CircuitData.steps
        val xs=CircuitData.x
        val zs=CircuitData.z
        // 2. Total arc length around the closed loop.
        var total=0f
        for(i in 0 until steps) {
            val j=(i+1)%steps
            total+=hypot(xs[j]-xs[i],zs[j]-zs[i])
        }
        length=total
        val samples=(total/.5f).roundToInt().coerceAtLeast(64)
        n=samples
        fx=FloatArray(n);fz=FloatArray(n)
        // 3. Resample at equal spacing so index and distance map linearly.
        val step=total/n
        var out=0
        var target=0f
        var acc=0f
        var px=xs[0];var pz=zs[0]
        for(i in 1..steps) {
            val j=i%steps
            val cx=xs[j];val cz=zs[j]
            val d=hypot(cx-px,cz-pz)
            while(out<n && target<=acc+d+1e-5f) {
                val u=if(d>1e-5f) ((target-acc)/d).coerceIn(0f,1f) else 0f
                fx[out]=px+(cx-px)*u
                fz[out]=pz+(cz-pz)*u
                out++
                target+=step
            }
            acc+=d
            px=cx;pz=cz
        }
        while(out<n) { fx[out]=fx[0];fz[out]=fz[0];out++ }
        // 4. Gaussian smoothing of the closed polyline. The survey polygon puts its turning at a few
        //    vertices (the T14 hairpin turns ~37 degrees at one vertex), so a 2 m kernel rounds them
        //    into arcs the car can follow. tools/circuit_shanghai.py uses the same kernel for the mesh.
        val spread=SMOOTH/step
        val radius=ceil(3f*spread).toInt()
        val kernel=FloatArray(2*radius+1)
        var sum=0f
        for(k in -radius..radius) { val w=exp(-.5f*(k/spread)*(k/spread));kernel[k+radius]=w;sum+=w }
        for(k in kernel.indices) kernel[k]/=sum
        val sx=FloatArray(n);val sz=FloatArray(n)
        for(i in 0 until n) {
            var ax=0f;var az=0f
            for(k in -radius..radius) {
                val idx=((i+k)%n+n)%n
                val w=kernel[k+radius]
                ax+=fx[idx]*w;az+=fz[idx]*w
            }
            sx[i]=ax;sz[i]=az
        }
        System.arraycopy(sx,0,fx,0,n)
        System.arraycopy(sz,0,fz,0,n)
        halfStations=CircuitData.half
    }

    // Measured road half width (metres, kerb to kerb) at a lap distance, linear between the 5 m stations.
    fun half(s:Float):Float {
        val m=halfStations.size
        val u=wrap(s)*m/length
        val i=u.toInt()%m
        val j=(i+1)%m
        val f=u-floor(u)
        return halfStations[i]+(halfStations[j]-halfStations[i])*f
    }

    private fun wrap(s:Float):Float {
        var x=s%length
        if(x<0f) x+=length
        return x
    }
    private fun index(s:Float):Int=((wrap(s)/length*n).toInt())%n
    fun centre(s:Float):Pos {
        val u=wrap(s)/length*n
        val i=u.toInt()%n
        val j=(i+1)%n
        val f=u-floor(u)
        return Pos(fx[i]+(fx[j]-fx[i])*f,fz[i]+(fz[j]-fz[i])*f)
    }
    fun yaw(s:Float):Float {
        val a=centre(s+.4f)-centre(s-.4f)
        return atan2(a.x,a.z)
    }
    fun right(s:Float):Pos {
        val y=yaw(s)
        return Pos(cos(y),-sin(y))
    }
    fun point(s:Float,lateral:Float):Pos {
        val c=centre(s);val r=right(s)
        return Pos(c.x+r.x*lateral,c.z+r.z*lateral)
    }
    // Projects a world position onto the road near a known lap distance.
    // Returns distance along the track (unwrapped near hint) and signed lateral offset.
    fun project(p:Pos,hint:Float):Pair<Float,Float> {
        val window=14
        val base=index(hint)
        var best=0
        var bestD=Float.MAX_VALUE
        for(k in -window..window) {
            val i=((base+k)%n+n)%n
            val dx=p.x-fx[i];val dz=p.z-fz[i]
            val d=dx*dx+dz*dz
            if(d<bestD) { bestD=d;best=i }
        }
        val i=best
        val j=(i+1)%n
        val tx=fx[j]-fx[i];val tz=fz[j]-fz[i]
        val segLen=hypot(tx,tz).coerceAtLeast(1e-4f)
        val ox=p.x-fx[i];val oz=p.z-fz[i]
        val along=(ox*tx+oz*tz)/segLen
        val u=along.coerceIn(0f,segLen)
        // Wrapped distance in sample space, unwrapped to sit nearest the hint.
        val s=(i+u/segLen)*length/n
        var diff=s-wrap(hint)
        if(diff>length/2f) diff-=length
        else if(diff<-length/2f) diff+=length
        val rx=tz/segLen;val rz=-tx/segLen
        val lateral=ox*rx+oz*rz
        return (hint+diff) to lateral
    }
    // Global projection (used by tests and debugging, not on the hot path).
    fun nearest(p:Pos):Pair<Float,Float> {
        var s=0f
        var best=Float.MAX_VALUE
        for(i in 0 until n) {
            val dx=p.x-fx[i];val dz=p.z-fz[i]
            val d=dx*dx+dz*dz
            if(d<best) { best=d;s=i*length/n }
        }
        return project(p,s)
    }
    // Signed curvature (1/m) around a lap distance, for scenery and tests.
    fun curvature(s:Float):Float {
        val y0=yaw(s-.6f);val y1=yaw(s+.6f)
        var d=y1-y0
        while(d>PI.toFloat()) d-=2f*PI.toFloat()
        while(d<-PI.toFloat()) d+=2f*PI.toFloat()
        return d/1.2f
    }
}

// LAP is the lap distance for code and tests that expect the constant name.
internal val LAP:Float get()=Track.length

internal fun circuit(s:Float,lane:Float):Pos=Track.point(s,lane)
internal fun courseYaw(s:Float,lane:Float=0f):Float=Track.yaw(s)

// Grid: four staggered slots on the start straight, all behind the line.
internal fun carStart(id:Int):Explorer {
    val lane=if(id%2==0) -1.45f else 1.45f
    val row=id/2
    val s=-2.8f-row*2.9f
    return Explorer(id,Track.point(s,lane),yaw=Track.yaw(s),travel=s,lane=0f,pace=0f)
}

internal data class CarTick(val car:Explorer,val hits:Int,val reset:Boolean=false)

// Drives one car for a tick. Steering is input.move.x, Brake is input.run.
// Nothing here follows the circuit: the player has to steer.
// Explorer field usage for RACE: pace=forward speed (m/s), lane=lateral slip (m/s),
// travel=lap distance (m), vertical=body roll visual, grace=contact cooldown,
// recovery=stuck timer, stride=wheel rotation, altitude=eased steering position (-1..1), checkpoint unused.
// `hits` counts barrier scrapes and barricade knocks; car-to-car contact only costs speed.
internal fun stepCar(car:Explorer,input:Input,dt:Float,others:List<Explorer>):CarTick {
    val f0=forward(car.yaw)
    val r0=Pos(f0.z,-f0.x)
    var vx=f0.x*car.pace+r0.x*car.lane
    var vz=f0.z*car.pace+r0.z*car.lane
    val speed=hypot(vx,vz)

    // Steering: yaw rate falls with speed, so fast corners need braking. The stick is eased in
    // (~0.1 s) so a quick thumb flick turns smoothly instead of snapping the car sideways.
    var yaw=car.yaw
    val target=input.move.x.coerceIn(-1f,1f)
    val steer=car.altitude+(target-car.altitude)*min(1f,dt*RACE_STEER_RATE)
    if(speed>.6f && abs(steer)>.001f) {
        val omega=(steer*RACE_TURN/max(6.5f,speed)).coerceIn(-RACE_SPIN,RACE_SPIN)
        yaw+=omega*dt
    }
    val f=forward(yaw)
    val r=Pos(f.z,-f.x)
    var along=vx*f.x+vz*f.z
    var lat=vx*r.x+vz*r.z

    // Auto-throttle (no pedal needed) unless Brake is held.
    if(input.run) along=max(0f,along-RACE_BRAKE*dt)
    else along=min(RACE_TOP,along+RACE_BOOST*(1f-along/RACE_TOP)*dt)
    // Lateral grip: looser under braking so the car can slide into a hairpin.
    lat*=exp(-(if(input.run) 3.2f else 8.2f)*dt)
    vx=f.x*along+r.x*lat
    vz=f.z*along+r.z*lat

    var x=car.pos.x+vx*dt
    var z=car.pos.z+vz*dt
    var cooldown=max(0f,car.grace-dt)
    var hits=0
    var contact=false

    // Road barrier: clamp the lateral offset and remove inward velocity.
    val (s,lateral)=Track.project(Pos(x,z),car.travel)
    // Project the nose and tail onto the track normal when entering a wall at an angle.
    val across=abs(sin(yaw-Track.yaw(s)))
    val limit=Track.half(s)-(CAR_HALF+1.29f*across)
    if(abs(lateral)>limit) {
        val side=if(lateral>0f) 1f else -1f
        val tr=Track.right(s)
        val over=abs(lateral)-limit
        x-=tr.x*side*over;z-=tr.z*side*over
        val vn=(vx*tr.x+vz*tr.z)*side
        if(vn>0f) { vx-=tr.x*side*vn;vz-=tr.z*side*vn }
        // Once per contact a real hit costs speed; scraping is a steady drag.
        val scale=if(cooldown==0f) { hits++;.70f } else exp(-3.0f*dt)
        cooldown=.55f
        vx*=scale;vz*=scale
        contact=true
    }

    // Striped barricades as round solids on the road.
    for((at,l) in raceObstacles) {
        val q=Track.point(at,l)
        val dx=x-q.x;val dz=z-q.z
        val d=hypot(dx,dz)
        if(d<OBSTACLE_R) {
            val nx=if(d>1e-4f) dx/d else r.x
            val nz=if(d>1e-4f) dz/d else r.z
            val push=OBSTACLE_R-d
            x+=nx*push;z+=nz*push
            val inward=vx*nx+vz*nz
            if(inward<0f) { vx-=nx*inward*1.2f;vz-=nz*inward*1.2f }
            vx*=.72f;vz*=.72f
            contact=true
            if(cooldown==0f) hits++
            cooldown=.55f
        }
    }

    // Car-to-car contact: circles; the car behind loses more speed.
    for(o in others) {
        if(o.id==car.id) continue
        val dx=x-o.pos.x;val dz=z-o.pos.z
        val d=hypot(dx,dz)
        if(d<CAR_R) {
            val nx=if(d>1e-4f) dx/d else 1f
            val nz=if(d>1e-4f) dz/d else 0f
            val push=CAR_R-d
            val trailing=o.travel>car.travel
            if(trailing) { x+=nx*push*.7f;z+=nz*push*.7f } else { x-=nx*push*.3f;z-=nz*push*.3f }
            val inward=vx*nx+vz*nz
            if(inward<0f) { vx-=nx*inward*1.15f;vz-=nz*inward*1.15f }
            val scale=if(trailing) .84f else .95f
            vx*=scale;vz*=scale
            contact=true
        }
    }

    // Keep speed forward only; collisions may have flipped `along` slightly.
    val f2=forward(yaw)
    val r2=Pos(f2.z,-f2.x)
    along=max(0f,vx*f2.x+vz*f2.z)
    lat=vx*r2.x+vz*r2.z

    // Marshal reset if the car has been wedged against something while on throttle.
    val stuck=if((contact || car.recovery>0f && cooldown>.35f) && along<1.5f && !input.run) car.recovery+dt else 0f
    var reset=false
    var pos=Pos(x,z)
    if(stuck>2.0f) {
        val (ns,nl)=Track.project(pos,car.travel)
        pos=Track.point(ns,if(nl>=0f) 1.15f else -1.15f)
        yaw=Track.yaw(ns)
        along=0f;lat=0f;cooldown=1.0f;reset=true
    }
    val (s2,l2)=Track.project(pos,s)
    return CarTick(car.copy(
        pos=pos,yaw=yaw,pace=along,lane=lat,travel=s2,
        vertical=(lat*.035f).coerceIn(-.42f,.42f),grace=cooldown,recovery=if(reset) 0f else stuck,
        stride=car.stride+speed*dt*2.85f,checkpoint=0,altitude=steer
    ),hits,reset)
}

// Laps completed (may be 0 while still before the line on lap 1).
internal fun Explorer.lapsDone():Int=floor(travel/LAP).toInt().coerceAtLeast(0)
// Current lap to show to the driver: 1..LAPS.
internal fun Explorer.displayLap():Int=(lapsDone()+1).coerceIn(1,LAPS)
internal fun Explorer.speedKmh():Int=(pace*3.6f).roundToInt()
internal fun Explorer.wrongWay():Boolean=cos(yaw-Track.yaw(travel))<-.35f

// Host-owned race statistics. All lists are indexed by player id (0..3).
data class Race(
    val lapStart:List<Float> = List(4){0f},    // race clock when the current lap began
    val lastLap:List<Float> = List(4){0f},     // last completed lap time (0 = none yet)
    val bestLap:List<Float> = List(4){0f},     // best completed lap time (0 = none yet)
    val finishTime:List<Float> = List(4){0f},  // race clock at the finish line (0 = still racing)
    val laps:List<Int> = List(4){0},           // completed laps
    val hits:List<Int> = List(4){0},           // barrier / barricade hits
    val lapHits:List<Int> = List(4){0},        // hits in the current lap
    val cleanLaps:List<Int> = List(4){0},      // completed laps without a hit
    val order:List<Int> = emptyList(),         // finish order
    val endsAt:Float = 0f                      // co-op finish window deadline (0 = none)
) {
    fun addHits(id:Int,n:Int)=copy(
        hits=hits.mapIndexed { i,v -> if(i==id) v+n else v },
        lapHits=lapHits.mapIndexed { i,v -> if(i==id) v+n else v }
    )
    fun completeLap(id:Int,clock:Float,time:Float,clean:Boolean)=copy(
        lapStart=lapStart.mapIndexed { i,v -> if(i==id) clock else v },
        lastLap=lastLap.mapIndexed { i,v -> if(i==id) time else v },
        bestLap=bestLap.mapIndexed { i,v -> if(i==id) if(v<=0f || time<v) time else v else v },
        laps=laps.mapIndexed { i,v -> if(i==id) v+1 else v },
        cleanLaps=cleanLaps.mapIndexed { i,v -> if(i==id) v+(if(clean) 1 else 0) else v },
        lapHits=lapHits.mapIndexed { i,v -> if(i==id) 0 else v }
    )
    fun finish(id:Int,clock:Float)=copy(
        finishTime=finishTime.mapIndexed { i,v -> if(i==id) clock else v },
        order=if(id in order) order else order+id
    )
    fun position(id:Int,players:List<Explorer>):Int {
        val done=order.indexOf(id)
        if(done>=0) return done+1
        val me=players.firstOrNull { it.id==id } ?: return order.size+1
        val ahead=order.size+players.count { it.id!=id && finishTime[it.id]<=0f && it.travel>me.travel }
        return ahead+1
    }
    fun currentLapTime(id:Int,clock:Float):Float=if(finishTime[id]>0f) 0f else max(0f,clock-lapStart[id])
}

internal fun medalFor(time:Float):String?=when {
    time<=0f -> null
    time<=TARGET_GOLD -> "Gold"
    time<=TARGET_SILVER -> "Silver"
    time<=TARGET_BRONZE -> "Bronze"
    else -> null
}
