package com.campuslinx.unofficial.futsal

import kotlin.math.*

internal const val END=15.5f
internal const val SIDE=9.65f
internal const val POST=1.84f
internal const val BAR=2.05f
internal const val BALL=.165f
internal val rosterNames=listOf("Spider-Man","Black Widow","Hulk","Black Panther","Deadpool",
    "Captain America","Thanos","Thor","Loki","Doctor Strange")

internal data class Pad(val x:Float=0f,val z:Float=0f,val run:Boolean=false,val action:Int=0,val charge:Float=0f)
internal data class Athlete(val id:Int,val model:Int,val side:Int,val role:Int,val keeper:Boolean,
    var x:Float=0f,var z:Float=0f,var vx:Float=0f,var vz:Float=0f,var angle:Float=0f,
    var stride:Float=0f,var energy:Float=1f,var kick:Float=0f,var slide:Float=0f,
    var cooldown:Float=0f,var dive:Float=0f) {
    fun range(xx:Float,zz:Float)=hypot(x-xx,z-zz)
}
internal data class BallState(var x:Float=0f,var z:Float=0f,var y:Float=BALL,var vx:Float=0f,
    var vz:Float=0f,var vy:Float=0f,var rotation:Float=0f,var curve:Float=0f)

internal class Match(val count:Int=3,val hero:Int=0) {
    init { require(count==3 || count==5); require(hero in 0..9) }
    val team=List(count*2) { i ->
        val j=i%count
        Athlete(i,if(i==0) hero else if(i==hero) 0 else i,if(i<count) 1 else -1,j,j==count-1)
    }
    var ball=BallState()
    var waiting=true
    var owner=0
    var home=0
    var away=0
    var remaining=120f
    var stoppage=0f
    var lastGoal=0
    var end=false
    var sound=0
    var effect=0
    var flash=0f
    val human=intArrayOf(0,1)
    private val last=IntArray(2)
    private var friends=false
    private var rebound=0f
    private var lock=0f
    private var lastTouch=-1
    private var held=0f
    private var aiWait=.42f
    private var receiver=-1
    private var shield=-1
    private var shieldTime=0f
    val golden get()=remaining<=0 && home==away
    init { reset(1) }
    private fun reset(side:Int) {
        for(p in team) with(p) {
            x=when(role) { 1 -> -4.3f;2 -> 4.3f;else -> 0f }
            if(keeper) x=0f
            z=-p.side*when {
                keeper -> END-1.15f
                role==0 -> if(p.side==side) .66f else 4.5f
                role==3 -> 10.2f
                else -> 6.7f
            }
            angle=if(p.side>0) 0f else 3.141593f
            vx=0f;vz=0f;kick=0f;slide=0f;cooldown=0f;dive=0f
        }
        human[0]=0;human[1]=1
        waiting=side==1
        ball=BallState()
        own(if(side>0) 0 else count)
    }
    private fun emit(kind:Int) { sound++;effect=kind }
    private fun own(i:Int) {
        if(owner>=0 && owner!=i) {
            val dispossessed=team[owner]
            dispossessed.cooldown=max(dispossessed.cooldown,1.15f)
        }
        owner=i;lastTouch=i;lock=0f;held=0f;receiver=-1;aiWait=if(team[i].keeper) .2f else .25f
        ball.curve=0f
    }
    fun update(seconds:Float,a:Pad,b:Pad?=null) {
        friends=b!=null
        if(waiting) {
            if(a.x*a.x+a.z*a.z<.025f && a.action==last[0]) return
            waiting=false
        }
        var left=seconds.coerceIn(0f,.12f)
        while(left>.000001f && !end) {
            val dt=min(left,1f/90);left-=dt
            if(stoppage>0) {
                stoppage=max(0f,stoppage-dt)
                last[0]=a.action;last[1]=b?.action ?: 0
                if(stoppage<=0f) {
                    if(remaining==0f || max(home,away)>=5) end=true else reset(-lastGoal)
                }
                continue
            }
            remaining=max(0f,remaining-dt)
            if(remaining==0f && home!=away) { end=true;break }
            flash=max(0f,flash-dt)
            lock=max(0f,lock-dt)
            aiWait-=dt;held+=dt;shieldTime-=dt
            handle(0,a)
            if(b!=null) handle(1,b)
            for(side in listOf(1,-1)) {
                val chaser=team.filter { it.side==side && !it.keeper && !controlled(it.id) }
                    .minByOrNull { it.range(ball.x,ball.z) }?.id
                for(p in team) if(p.side==side) {
                    val pad=when(p.id) { human[0]->a;human[1]->b;else->null }
                    if(pad!=null) move(p,pad.x,pad.z,pad.run,dt)
                    else bot(p,p.id==chaser,dt)
                }
            }
            contacts()
            if(owner>=0) {
                val p=team[owner]
                val reach=.62f+.085f*sin(p.stride*2)
                val tx=p.x+sin(p.angle)*reach
                val tz=p.z+cos(p.angle)*reach
                ball.vx=p.vx;ball.vz=p.vz
                ball.x+=(tx-ball.x)*(1-exp(-dt*26))
                ball.z+=(tz-ball.z)*(1-exp(-dt*26))
                ball.y=BALL+.046f*abs(sin(p.stride))
                ball.rotation+=p.range(p.x+p.vx,p.z+p.vz)*dt/BALL
                ball.vy=0f
                if(abs(ball.z)>END || abs(ball.x)>SIDE) { owner=-1;lock=.1f;advanceBall(dt) }
            } else advanceBall(dt)
        }
    }
    private fun controlled(id:Int)=id==human[0] || friends && id==human[1]
    private fun handle(slot:Int,input:Pad) {
        if(input.action==last[slot]) return
        last[slot]=input.action
        val p=team[human[slot]]
        val action=input.action.mod(4)
        if(owner==p.id) {
            if(action==1) {
                val aim=if(abs(input.x)<.09f) (if(p.x>0) -.88f else .88f) else (input.x*1.57f).coerceIn(-1f,1f)
                shoot(p,aim,input.charge)
            }
            else if(action==2) pass(p,input.x,input.z,slot)
        } else if(action==2) {
            val target=team.filter { it.side==1 && !it.keeper && it.id!=p.id && (!friends || it.id!=human[1-slot]) }
                .minByOrNull { it.range(ball.x,ball.z) }
            if(target!=null) human[slot]=target.id
        } else if(action==1 && p.cooldown<=0) {
            val d=max(.01f,p.range(ball.x,ball.z))
            val dx=if(d<4) (ball.x-p.x)/d else sin(p.angle)
            val dz=if(d<4) (ball.z-p.z)/d else cos(p.angle)
            tackle(p,dx,dz)
        }
    }
    private fun tackle(p:Athlete,dx:Float,dz:Float) {
        p.angle=atan2(dx,dz);p.vx=dx*9.3f;p.vz=dz*9.3f
        p.slide=.41f;p.cooldown=1.24f;emit(3)
    }
    private fun shoot(p:Athlete,aim:Float,power:Float) {
        val q=power.coerceIn(0f,1f)
        val target=aim.coerceIn(-1f,1f)*1.53f
        val distance=p.range(target,p.side*END)
        val pace=14f+q*12f
        val flight=distance/pace
        val lift=if(q<.13f) .7f else min(7.6f,4.9f*flight+(.18f+1.54f*q)/max(.25f,flight))
        kick(p,target-p.x,p.side*(END+.12f)-p.z,pace,lift,-aim*q*.88f)
    }
    private fun pass(p:Athlete,dx:Float,dz:Float,slot:Int=-1) {
        val other=team.filter { it.side==p.side && it.id!=p.id && !it.keeper }.maxByOrNull {
            val dist=max(.5f,p.range(it.x,it.z))
            ((it.x-p.x)*dx+(it.z-p.z)*dz)/dist*7f-dist*.12f+it.z*p.side*.13f
        } ?: return
        val eta=min(.65f,p.range(other.x,other.z)/15f)
        kick(p,other.x+other.vx*eta-p.x,other.z+other.vz*eta-p.z,if(p.keeper) 18f else 14f,if(p.keeper) 4.9f else 1.0f,0f)
        if(p.keeper) { shield=p.id;shieldTime=.68f }
        receiver=other.id
        if(slot>=0 && (!friends || human[1-slot]!=other.id)) human[slot]=other.id
    }
    private fun kick(p:Athlete,dx:Float,dz:Float,speed:Float,lift:Float,spin:Float) {
        val len=max(.01f,hypot(dx,dz))
        p.angle=atan2(dx,dz);p.kick=.38f
        ball.x=p.x+dx/len*.63f;ball.z=p.z+dz/len*.63f
        ball.vx=dx/len*speed;ball.vz=dz/len*speed
        ball.vy=lift;ball.curve=spin
        owner=-1;lastTouch=p.id;lock=.32f;receiver=-1
        emit(1)
    }
    private fun move(p:Athlete,x:Float,z:Float,run:Boolean,dt:Float)=with(p) {
        val length=max(1f,hypot(x,z))
        val sprint=run && energy>.025f && x*x+z*z>.05f
        val pace=if(keeper) 5.7f else if(sprint) 7.55f else 5.05f
        energy=(energy+dt*(if(sprint) -.19f else if(!run) .135f else 0f)).coerceIn(0f,1f)
        cooldown=max(0f,cooldown-dt);kick=max(0f,kick-dt);slide=max(0f,slide-dt);dive=max(0f,dive-dt)
        if(slide>0) { vx*=exp(-2.4f*dt);vz*=exp(-2.4f*dt) }
        else {
            val accel=1-exp(-dt*(if(x*x+z*z<.01f) 14f else 8.4f))
            vx+=(x/length*pace-vx)*accel
            vz+=(z/length*pace-vz)*accel
            if(x*x+z*z>.02f && kick<.22f) {
                val delta=atan2(x,z)-angle
                angle+=atan2(sin(delta),cos(delta))*(1-exp(-dt*15))
            }
        }
        this.x+=vx*dt;this.z+=vz*dt
        stride+=hypot(vx,vz)*dt*2.62f
    }
    private fun bot(p:Athlete,chase:Boolean,dt:Float) {
        val s=p.side
        val mine=owner==p.id
        val supports=owner>=0 && team[owner].side==s
        val d=p.range(ball.x,ball.z)
        var tx=ball.x
        var tz=ball.z
        var run=false
        if(p.keeper) {
            tz=-s*(END-1.1f)
            val travel=if(ball.vz*s< -1f) (tz-ball.z)/ball.vz else -1f
            tx=(ball.x*.51f).coerceIn(-1.42f,1.42f)
            if(travel in 0f..0.19f && owner<0) {
                tx=(ball.x+ball.vx*travel).coerceIn(-1.6f,1.6f)
                if(abs(tx-p.x)>.48f && p.cooldown<=0) { p.dive=.47f;p.cooldown=1f }
            }
            if(mine && aiWait<=0) pass(p,0f,s.toFloat())
        } else if(mine) {
            val marker=team.filter { it.side!=s && !it.keeper && (it.z-p.z)*s>-.36f }.minByOrNull { it.range(p.x,p.z) }
            val pressure=marker!=null && marker.range(p.x,p.z)<3.4f
            tx=if(pressure && marker!=null) p.x+(if(p.x>marker.x && p.x<6f || p.x< -6f) 2.65f else -2.65f)
                else 2.9f*sin(remaining*.65f+p.id)
            tz=p.z+s*3.6f
            run=pressure
            if(aiWait<=0) {
                if(END-p.z*s<9f) shoot(p,if(sin(remaining*1.26f)>0) .89f else -.82f,.42f+.16f*sin(remaining))
                else if(pressure && held>.44f && team.any { it.side==s && it.id!=p.id && !it.keeper && it.range(p.x,p.z)>2f }) pass(p,0f,s.toFloat())
            }
        } else if(!supports && (chase || receiver==p.id)) {
            tx+=ball.vx*.11f;tz+=ball.vz*.11f
            run=d>5f
            if(owner>=0 && d<1.54f) {
                // Hold a marking distance so pressure can't push a stationary carrier down the pitch.
                val bearingX=(ball.x-p.x)/max(.01f,d)
                val bearingZ=(ball.z-p.z)/max(.01f,d)
                if(p.cooldown<=0 && held>1.18f && p.slide<=0) tackle(p,bearingX,bearingZ)
                else { tx=ball.x-bearingX*.98f;tz=ball.z-bearingZ*.98f }
            }
        } else {
            tx=(if(p.role%2==0) 4.7f else -4.7f)+ball.x*.22f
            tz=(ball.z+if(supports) 4.4f*s else -4.7f*s).coerceIn(-12f,12f)
            if(p.role==3) { tx=ball.x*.52f;tz=ball.z*.4f-6*s }
        }
        move(p,(tx-p.x)*1.8f,(tz-p.z)*1.8f,run,dt)
        if(p.keeper) p.angle=if(s>0) 0f else 3.141593f
    }
    private fun contacts() {
        for(i in team.indices) for(j in 0 until i) {
            val p=team[i];val q=team[j]
            val r=p.range(q.x,q.z)
            if(r>=.79f) continue
            val dx=if(r<.001f) 1f else (p.x-q.x)/r
            val dz=if(r<.001f) 0f else (p.z-q.z)/r
            val k=(.79f-r)*.5f
            p.x+=dx*k;p.z+=dz*k;q.x-=dx*k;q.z-=dz*k
            val impact=min(0f,(p.vx-q.vx)*dx+(p.vz-q.vz)*dz)*.56f
            p.vx-=impact*dx;p.vz-=impact*dz;q.vx+=impact*dx;q.vz+=impact*dz
        }
        for(p in team) {
            p.x=p.x.coerceIn(-SIDE+.4f,SIDE-.4f)
            p.z=p.z.coerceIn(-END+.42f,END-.42f)
            val reach=if(p.slide>0) 1.17f else if(p.keeper) .96f else .51f
            if(owner>=0 && !team[owner].keeper && team[owner].side!=p.side && held>.19f &&
                p.range(ball.x,ball.z)<reach && (p.keeper || p.slide>0 || controlled(p.id) && held>.67f && p.cooldown<=0)) {
                own(p.id);emit(3)
            }
        }
    }
    internal fun advanceBall(dt:Float) {
        val b=ball
        b.vx+=b.curve*dt;b.curve*=exp(-1.6f*dt)
        val drag=exp(-dt*(if(b.y>BALL+.01f) .12f else .64f))
        b.vx*=drag;b.vz*=drag;b.x+=b.vx*dt;b.z+=b.vz*dt
        b.rotation+=hypot(b.vx,b.vz)*dt/BALL
        b.vy-=9.81f*dt;b.y+=b.vy*dt
        if(b.y<BALL) { b.y=BALL;b.vy=if(b.vy< -1.1f) -b.vy*.49f else 0f }
        if(abs(b.x)>SIDE-BALL) { b.x=sign(b.x)*(SIDE-BALL);b.vx*=-.69f;b.curve=0f;emit(2) }
        if(abs(b.z)>END-BALL-.055f) {
            val frame=abs(abs(b.x)-POST)<BALL+.055f && b.y<BAR+.21f ||
                abs(b.y-BAR)<BALL+.055f && abs(b.x)<POST+.15f
            if(frame || abs(b.x)>=POST || b.y>=BAR) {
                b.z=sign(b.z)*(END-BALL-.06f);b.vz*=-.73f
                if(frame) { b.vx+=sign(b.x)*1.1f;flash=.3f }
                emit(2)
            } else if(abs(b.z)>=END+BALL) {
                lastGoal=if(b.z>0) 1 else -1
                if(lastGoal>0) home++ else away++
                stoppage=2.15f;emit(4);return
            }
        }
        rebound=max(0f,rebound-dt)
        if(rebound>0f) return
        for(p in team) {
            if(p.id==lastTouch && lock>0f || p.id==shield && shieldTime>0f) continue
            val d=p.range(b.x,b.z)
            val reach=if(p.dive>0) .92f else if(p.keeper) .72f else if(p.slide>0) .95f else if(hypot(b.vx,b.vz)<2f) .85f else .63f
            if(d>reach || b.y > (if(p.keeper) 1.84f else 1.55f)) continue
            if(p.keeper || b.y<.65f && (hypot(b.vx,b.vz)<12f || receiver==p.id || p.slide>0)) {
                own(p.id);if(p.keeper) emit(5)
            } else {
                b.vx*=-.47f;b.vz*=-.47f;b.vy=min(b.vy*.42f,1.3f);lastTouch=p.id;lock=.22f;rebound=.09f;emit(2)
            }
            break
        }
    }
}
