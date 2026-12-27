package com.campuslinx.unofficial.physics

import kotlin.math.*

internal const val STEP=1f/60f
internal const val HALF_W=7.5f
internal const val HALF_D=4.55f
internal enum class Kind { PLAYER, BOX, FRAGILE, HEAVY, CHIP, WALL, DRAWER, DOOR, LAMP }
internal data class Body(val kind:Kind,var x:Float,var z:Float,
    val w:Float=.45f,val d:Float=w,val height:Float=.9f,val mass:Float=1f,
    var y:Float=0f,var vx:Float=0f,var vz:Float=0f,var vy:Float=0f,
    var angle:Float=0f,var stride:Float=0f,var stun:Float=0f,var grip:Int=0,
    var life:Float=0f,var alive:Boolean=true,var grounded:Boolean=false) {
    val player get()=kind==Kind.PLAYER
    val inv get()=if(mass==0f || grip!=0) 0f else 1f/mass
    fun dist(b:Body)=hypot(x-b.x,z-b.z)
    fun blend(old:Body?,f:Float):Body {
        if(old==null || !old.alive) return this
        val delta=angle-old.angle
        return copy(x=old.x+(x-old.x)*f,z=old.z+(z-old.z)*f,y=old.y+(y-old.y)*f,
            angle=old.angle+atan2(sin(delta),cos(delta))*f,stride=old.stride+(stride-old.stride)*f)
    }
}
internal data class Touch(val x:Float=0f,val z:Float=0f,val use:Int=0,val toss:Int=0,val dash:Int=0)
internal data class LabFrame(val tick:Int,val things:List<Body>,val targets:List<Int>,val actions:List<String>,
    val events:Int,val note:String,val hintTime:Int,val lamp:Float,val doorOpen:Boolean,val drawerOpen:Boolean) {
    fun between(prev:LabFrame?,alpha:Float):LabFrame {
        if(prev==null || prev.tick>=tick) return this
        val f=alpha.coerceIn(0f,1f)
        return copy(things=things.mapIndexed { i,b->b.blend(prev.things.getOrNull(i),f) },
            lamp=prev.lamp+(lamp-prev.lamp)*f)
    }
}

// A hinge is an oriented horizontal slab. Compute the least separation on all four axes.
// All other colliders are upright boxes, with y measured at the base.
internal data class Penetration(val x:Float,val z:Float,val amount:Float)
internal fun overlap(a:Body,b:Body):Penetration? {
    val dx=a.x-b.x;val dz=a.z-b.z
    if(b.kind!=Kind.DOOR) {
        val x=a.w+b.w-abs(dx);val z=a.d+b.d-abs(dz)
        if(x<=0 || z<=0) return null
        return if(x<z) Penetration(if(dx>=0) 1f else -1f,0f,x)
            else Penetration(0f,if(dz>=0) 1f else -1f,z)
    }
    val c=cos(b.angle);val s=sin(b.angle)
    var best=Float.MAX_VALUE;var nx=0f;var nz=0f
    fun axis(x:Float,z:Float):Boolean {
        val p=dx*x+dz*z
        val n=a.w*abs(x)+a.d*abs(z)+b.w*abs(c*x+s*z)+b.d*abs(c*z-s*x)-abs(p)
        if(n<best) { best=n;val k=if(p<0) -1f else 1f;nx=k*x;nz=k*z }
        return n>0
    }
    return if(axis(1f,0f)&&axis(0f,1f)&&axis(c,s)&&axis(-s,c)) Penetration(nx,nz,best) else null
}

internal class PhysicsWorld {
    val bodies=mutableListOf<Body>()
    private val prior=Array(4){Touch()}
    private val boost=FloatArray(4)
    private val cooldown=FloatArray(4)
    private val requests=IntArray(4){-1}
    private val until=IntArray(4)
    private val fragments=mutableListOf<Body>()
    var tick=0
        private set
    var events=0
        private set
    private var note=""
    private var expiry=0
    private var hingeSpeed=0f
    private var drawerSpeed=0f
    private var swingSpeed=0f
    var swing=0f
        private set
    var doorOpen=false
        private set
    var drawerOpen=false
        private set
    val door=Body(Kind.DOOR,1f,0f,1f,.088f,2.1f,0f)
    val drawer=Body(Kind.DRAWER,2.75f,3.81f,.83f,.37f,.47f,0f,.55f)
    val lamp=Body(Kind.LAMP,5.28f,1.94f,.38f,.38f,.39f,0f,1.5f)
    init {
        repeat(4) { i->bodies+=Body(Kind.PLAYER,listOf(-4.85f,6.56f,2.2f,-6.5f)[i],
            listOf(-2.47f,-2.08f,-3.1f,2.6f)[i],.325f,.325f,1.62f,3.7f,alive=i==0) }
        bodies+=Body(Kind.BOX,-4.85f,-1.41f)
        bodies+=Body(Kind.BOX,-4.85f,1.05f)
        bodies+=Body(Kind.BOX,-2.62f,-1.41f)
        bodies+=Body(Kind.FRAGILE,-2.62f,2.65f,.64f,.64f,1.32f,1.35f)
        bodies+=Body(Kind.HEAVY,5.08f,-2.08f,.82f,.52f,1.02f,9f)
        bodies+=Body(Kind.BOX,5.78f,.05f)
        bodies+=Body(Kind.WALL,-.7f,0f,.7f,.14f,1.55f,0f)
        bodies+=Body(Kind.WALL,2.89f,0f,.89f,.14f,1.55f,0f)
        bodies+=Body(Kind.WALL,2.75f,4.04f,1f,.5f,1.29f,0f)
        bodies+=door;bodies+=drawer;bodies+=lamp
    }
    private fun signal(s:String,frames:Int=55) { events++;note=s;expiry=tick+frames }
    private fun held(id:Int)=bodies.indexOfFirst { it.alive && it.grip and (1 shl id)!=0 }
    private fun release(b:Body) { b.grip=0;b.vx=0f;b.vz=0f;b.vy=0f }
    fun present(id:Int,yes:Boolean) {
        require(id in 0..3)
        val p=bodies[id]
        if(p.alive==yes) return
        held(id).takeIf { it>=0 }?.let { release(bodies[it]) }
        p.alive=yes;requests[id]=-1;prior[id]=Touch()
        if(yes) { p.vx=0f;p.vz=0f;p.stun=0f }
    }
    internal fun target(id:Int):Int {
        val p=bodies[id]
        if(!p.alive || p.stun>0) return -1
        val h=held(id)
        if(h>=0) return h
        var best=-1;var cost=Float.MAX_VALUE
        for((i,b) in bodies.withIndex()) {
            if(!b.alive || b.grip!=0 || b.player || b.kind==Kind.WALL || b.kind==Kind.CHIP) continue
            val dx=b.x-p.x;val dz=b.z-p.z
            val dist=hypot(dx,dz)
            val reach=when(b.kind) {
                Kind.DOOR -> 2.12f
                Kind.DRAWER,Kind.HEAVY -> 1.83f
                else -> 1.54f
            }
            if(dist>reach || b.y>1.55f) continue
            if(b.kind==Kind.HEAVY && bodies.any { it.grip!=0 && it.dist(b)<.83f }) continue
            if(b.mass>0 && bodies.any { q->q!==b && q.alive && q.mass>0 && !q.player && q.grip==0 &&
                    q.y>=b.y+b.height-.035f && overlap(q,b)!=null }) continue
            if(b===drawer && p.z>=b.z) continue
            if(b!==door && !clearLine(p,b)) continue
            val score=dist-.38f*(dx*sin(p.angle)+dz*cos(p.angle))/max(.05f,dist)-.32f*b.y
            if(score<cost) { cost=score;best=i }
        }
        return best
    }
    private fun clearLine(a:Body,b:Body):Boolean {
        val probe=Body(Kind.CHIP,a.x,a.z,.045f)
        for(j in 1..10) {
            probe.x=a.x+(b.x-a.x)*j/11
            probe.z=a.z+(b.z-(if(b===drawer) b.d else 0f)-a.z)*j/11
            if(bodies.any { it!==b && (it.kind==Kind.WALL || it===door) && overlap(probe,it)!=null }) return false
        }
        return true
    }
    fun snapshot():LabFrame {
        val targets=List(4){target(it)}
        val actions=targets.mapIndexed { i,j ->
            val b=bodies.getOrNull(j)
            when {
                b==null -> "Use"
                b.grip!=0 -> "Drop"
                b===door -> if(doorOpen) "Close" else "Open"
                b===drawer -> if(drawerOpen) "Shut" else "Pull"
                b===lamp -> "Swing"
                b.kind==Kind.HEAVY -> if(requests[i]==j && tick<until[i]) "Waiting" else "Lift ×2"
                else -> "Grab"
            }
        }
        return LabFrame(tick,bodies.map { it.copy() },targets,actions,events,note,expiry,swing,doorOpen,drawerOpen)
    }
    private fun use(id:Int,toss:Boolean) {
        val p=bodies[id]
        val index=target(id)
        if(index<0) { signal("Move closer");return }
        val b=bodies[index]
        if(b.grip!=0) {
            if(toss && b.kind==Kind.HEAVY) { signal("Set it down together");return }
            release(b)
            if(toss) {
                b.vx=sin(p.angle)*9.5f+p.vx*.4f;b.vz=cos(p.angle)*9.5f+p.vz*.4f
                b.vy=1.65f;signal("Thrown")
            } else signal("Dropped")
            return
        }
        if(toss) return
        when(b.kind) {
            Kind.DOOR -> { doorOpen=!doorOpen;signal(if(doorOpen) "Door opening" else "Door closing") }
            Kind.DRAWER -> { drawerOpen=!drawerOpen;signal(if(drawerOpen) "Drawer out" else "Drawer in") }
            Kind.LAMP -> { swingSpeed=if(swing>0) -2.45f else 2.45f;signal("Lamp swinging") }
            Kind.HEAVY -> {
                requests[id]=index;until[id]=tick+240
                val other=(0..3).firstOrNull { it!=id && bodies[it].alive && requests[it]==index &&
                    tick<until[it] && target(it)==index }
                if(other==null) signal("Needs a second player")
                else {
                    requests[id]=-1;requests[other]=-1
                    b.grip=(1 shl id) or (1 shl other);signal("Team lift")
                }
            }
            else -> {
                b.grip=1 shl id
                p.angle=atan2(b.x-p.x,b.z-p.z)
                signal("Picked up")
            }
        }
    }
    private fun controls(id:Int,input:Touch) {
        val p=bodies[id];val old=prior[id]
        prior[id]=input
        if(!p.alive) return
        p.stun=max(0f,p.stun-STEP)
        boost[id]=max(0f,boost[id]-STEP);cooldown[id]=max(0f,cooldown[id]-STEP)
        if(p.stun>0) return
        if(input.toss!=old.toss) use(id,true) else if(input.use!=old.use) use(id,false)
        val item=bodies.getOrNull(held(id))
        val n=hypot(input.x,input.z)
        val heavy=item?.kind==Kind.HEAVY
        if(input.dash!=old.dash && cooldown[id]<=0f && !heavy) {
            boost[id]=.19f;cooldown[id]=.68f;signal("Dash",20)
        }
        if(n>.1f) {
            val delta=atan2(input.x,input.z)-p.angle
            p.angle+=atan2(sin(delta),cos(delta))*.43f
        }
        val speed=when { heavy -> 2.12f;item!=null -> 3.9f;else -> 5.05f }
        val dx=if(n>.1f) input.x/max(1f,n) else 0f
        val dz=if(n>.1f) input.z/max(1f,n) else 0f
        if(boost[id]>0f) {
            p.vx=10f*(if(n>.1f) dx else sin(p.angle));p.vz=10f*(if(n>.1f) dz else cos(p.angle))
        } else {
            val rate=if(n<.1f) .68f else .42f
            p.vx+=(dx*speed-p.vx)*rate;p.vz+=(dz*speed-p.vz)*rate
        }
    }
    private fun fixtures(dt:Float) {
        hingeSpeed+=((if(doorOpen) 1.536f else 0f)-door.angle)*95*dt
        hingeSpeed*=exp(-11f*dt)
        val old=door.angle
        door.angle=(old+hingeSpeed*dt).coerceIn(0f,1.56f)
        if(door.angle==old) hingeSpeed=0f
        door.x=cos(door.angle);door.z=sin(door.angle)
        drawerSpeed+=((if(drawerOpen) 2.91f else 3.81f)-drawer.z)*120*dt
        drawerSpeed*=exp(-14*dt)
        drawer.z=(drawer.z+drawerSpeed*dt).coerceIn(2.89f,3.82f);drawer.vz=drawerSpeed
        swingSpeed+=-6.4f*sin(swing)*dt
        swingSpeed*=exp(-.37f*dt)
        swing=(swing+swingSpeed*dt).coerceIn(-1.15f,1.15f)
        if(abs(swing)>=1.15f) swingSpeed*=-.42f
        lamp.x=5.28f+1.65f*sin(swing);lamp.y=3.15f-1.65f*cos(swing)
        lamp.vx=1.65f*cos(swing)*swingSpeed
    }
    private fun carry(b:Body,dt:Float) {
        val pair=b.kind==Kind.HEAVY
        var tx=0f;var tz=0f
        for(i in 0..3) if(b.grip and (1 shl i)!=0) {
            val p=bodies[i]
            if(!p.alive || p.dist(b)>2.05f || p.stun>0f) { release(b);return }
            tx+=if(pair) p.x*.5f else p.x+.96f*sin(p.angle)
            tz+=if(pair) p.z*.5f else p.z+.96f*cos(p.angle)
        }
        val dx=tx-b.x;val dz=tz-b.z
        val k=min(24f,8f/max(.01f,hypot(dx,dz)))
        b.vx=dx*k;b.vz=dz*k;b.vy=(((if(pair) .66f else 1.29f)-b.y)*20).coerceIn(-6f,7f)
        // Held objects remain solid. Limit each axis separately instead of teleporting through a wall.
        fun blocked()=bodies.any { q -> q!==b && q.alive && !q.player && q.kind!=Kind.CHIP &&
            b.y<q.y+q.height-.001f && b.y+b.height>q.y+.001f && overlap(b,q)!=null }
        val oldY=b.y;b.y+=b.vy*dt;if(blocked()) b.y=oldY
        val oldX=b.x;b.x+=b.vx*dt;if(blocked()) b.x=oldX
        val oldZ=b.z;b.z+=b.vz*dt;if(blocked()) b.z=oldZ
        bounds(b)
    }
    private fun hurt(p:Body,x:Float,z:Float,force:Float) {
        if(!p.player || p.stun>0 || force<5.8f) return
        p.stun=if(force>7.8f) .84f else .39f
        p.vx=x*min(4.7f,force*.47f);p.vz=z*min(4.7f,force*.47f)
        boost[bodies.indexOf(p)]=0f
        signal(if(force>7.8f) "Knockdown" else "Stumble")
    }
    private fun smash(b:Body) {
        if(!b.alive) return
        b.alive=false;signal("Crate broken",76)
        for(i in 0..12) {
            val a=i*2.39996f
            fragments+=Body(Kind.CHIP,b.x+.26f*sin(a),b.z+.26f*cos(a),.09f,.085f,.17f,.14f,
                b.y+.2f+i%4*.2f,3.1f*sin(a),3.1f*cos(a),1.5f+i%5*.5f,angle=a,life=2.65f+i*.035f)
        }
    }
    private fun bounds(b:Body) {
        val wx=HALF_W-b.w;val wz=HALF_D-b.d
        if(abs(b.x)>wx) {
            val n=-sign(b.x);b.x=-n*wx
            if(b.vx*n<0) { val speed=abs(b.vx);b.vx*=-.48f;hurt(b,n,0f,speed) }
        }
        if(abs(b.z)>wz) {
            val n=-sign(b.z);b.z=-n*wz
            if(b.vz*n<0) { val speed=abs(b.vz);b.vz*=-.48f;hurt(b,0f,n,speed) }
        }
        if(b.y<=0f) {
            b.y=0f
            if(b.vy< -6f && b.kind==Kind.FRAGILE) smash(b)
            if(b.vy<0f) b.vy=if(b.vy< -1.8f) -b.vy*.27f else 0f
            b.grounded=b.vy==0f
        }
    }
    private fun solve(a:Body,b:Body) {
        if(!a.alive || !b.alive || a.inv+b.inv==0f || a.y>=b.y+b.height || b.y>=a.y+a.height) return
        if((a.kind==Kind.CHIP || b.kind==Kind.CHIP) && (a.player || b.player)) return
        val hit=overlap(a,b) ?: return
        val above=if(a.y>b.y) a else b;val below=if(a.y>b.y) b else a
        val vertical=below.y+below.height-above.y
        if(!above.player && above.inv>0f && !below.player && vertical<=hit.amount+.003f && vertical<.23f) {
            above.y=below.y+below.height
            val rel=above.vy-below.vy
            if(rel<0) above.vy=below.vy+if(rel< -2.7f) -.19f*rel else 0f
            above.grounded=true
            return
        }
        val x=hit.x;val z=hit.z
        val ra=a.inv/(a.inv+b.inv)
        a.x+=x*hit.amount*ra;a.z+=z*hit.amount*ra
        b.x-=x*hit.amount*(1-ra);b.z-=z*hit.amount*(1-ra)
        val rot=if(b===door) hingeSpeed*(a.x*z-a.z*x) else 0f
        val impact=(b.vx-a.vx)*x+(b.vz-a.vz)*z+rot
        if(impact<=0) return
        if(impact>5.8f && (a.kind==Kind.FRAGILE || b.kind==Kind.FRAGILE)) {
            smash(if(a.kind==Kind.FRAGILE) a else b);return
        }
        if(b===door && abs(impact)>1f) {
            val torque=a.z*x-a.x*z
            hingeSpeed=(hingeSpeed+torque*impact*.34f).coerceIn(-5f,5f)
            if(torque*impact>3f) doorOpen=true
        }
        if(b===lamp) swingSpeed=(swingSpeed-x*impact*.5f).coerceIn(-3f,3f)
        val impulse=impact*(if(impact>3) 1.38f else 1f)
        a.vx+=x*impulse*ra;a.vz+=z*impulse*ra
        b.vx-=x*impulse*(1-ra);b.vz-=z*impulse*(1-ra)
        hurt(a,x,z,impact);hurt(b,-x,-z,impact)
    }
    fun step(commands:List<Touch>) {
        tick++
        val oldX=FloatArray(4){bodies[it].x};val oldZ=FloatArray(4){bodies[it].z}
        for(id in 0..3) controls(id,commands.getOrNull(id) ?: Touch())
        // Limit travel per substep even for a fast throw against the thin edge of a door.
        val dt=STEP/3
        repeat(3) {
            fixtures(dt)
            for(b in bodies) {
                if(!b.alive || b.mass==0f) continue
                if(b.grip!=0) {carry(b,dt);continue}
                if(!b.player) {
                    val drag=exp(-dt*if(b.grounded) 6.9f else .13f)
                    b.vx*=drag;b.vz*=drag;b.vy-=13.8f*dt
                    b.y+=b.vy*dt;b.grounded=false
                    if(b.kind==Kind.CHIP) { b.life-=dt;b.angle+=b.vx*dt*2;if(b.life<=0) b.alive=false }
                } else if(b.stun>0) { b.vx*=exp(-6f*dt);b.vz*=exp(-6f*dt) }
                b.x+=b.vx*dt;b.z+=b.vz*dt
                bounds(b)
            }
            repeat(4) {
                for(i in bodies.indices) {
                    val a=bodies[i]
                    if(!a.alive) continue
                    for(j in i+1 until bodies.size) {
                        val b=bodies[j]
                        if(a.mass==0f) solve(b,a) else solve(a,b)
                    }
                }
                for(b in bodies) if(b.alive && b.mass>0f) bounds(b)
            }
            if(fragments.isNotEmpty()) { bodies.addAll(fragments);fragments.clear() }
        }
        for(i in 0..3) with(bodies[i]) {
            if(stun<=0) stride+=hypot(x-oldX[i],z-oldZ[i])*3.57f
        }
    }
}
