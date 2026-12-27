package com.campuslinx.unofficial.kitchen

import kotlin.math.*
import kotlin.random.Random

// Kitchen Chaos - shared simulation (plain Kotlin, no Android imports) so the whole game can be
// unit tested on the desktop JVM. A fixed 60 Hz world steps every tick; the HUD/renderer draw
// interpolated snapshots so motion reads the same at 30, 60 or 120 fps.
//
// Loop: grab a raw ingredient from a floor pad -> drop it on the cutting board and CHOP it three
// times -> drop it on the stove, where it cooks (and burns if left too long) -> carry the dish to
// the serving hatch and SERVE it against an order ticket. Every round is 3 minutes, one event at a
// time starts after the first minute (power cut / stove fire / rat), and Mommy Long Legs wakes up
// after 20 seconds to stalk the chefs. Up to four chefs can play (solo, Wi-Fi host or guest).

internal const val STEP=1f/60f

/** One frame of input. [x], [z] are the joystick axes in screen space (+x right, +z down the screen). */
internal data class KitchenInput(val x:Float=0f,val z:Float=0f,val action:Int=0,val dash:Int=0)

// ---- Tuning (metres, seconds) ----
internal const val MAX_PLAYERS=4
internal const val CHEF_RADIUS=.34f
internal const val MAX_SPEED=4.6f          // walk speed; full speed is reached in ACCEL_TIME
internal const val ACCEL_TIME=.10f         // "reach full speed in about 0.1 s"
internal const val BRAKE_TIME=.05f         // "stop with almost no slide" (full speed -> rest in 50 ms)
internal const val TURN_TIME=.10f          // heading settles 90 % of the way in ~0.1 s
internal const val DEADZONE=.18f
internal const val STRIDE_LENGTH=1.10f     // metres of travel per full leg cycle (left + right step)
internal const val DASH_SPEED=11.5f
internal const val DASH_TIME=.22f
internal const val DASH_COOLDOWN=.85f
internal const val STUMBLE_TIME=.34f
internal const val STUMBLE_SPEED=2.3f      // slower bumps just stop, they do not stumble
internal const val STUMBLE_COOLDOWN=.55f
internal const val REACH=.92f              // how far past the item's edge the chef can pick it up
internal const val DROP_REACH=.74f         // how far in front of the feet a dropped item lands
internal const val LIFT_TIME=.22f
internal const val LOWER_TIME=.20f
internal const val LIFT_ARC=.34f
internal const val LOWER_ARC=.20f
internal const val HAND_FORWARD=.50f
internal const val HAND_HEIGHT=.84f
internal const val SQUASH_TIME=.22f

// ---- Game rules ----
internal const val ROUND_TIME=180f         // three-minute rounds
internal const val ORDER_PATIENCE=36f      // seconds a ticket waits before it is lost
internal const val ORDER_GAP=8.5f          // seconds between new tickets for one chef (shrinks with more chefs)
internal const val MAX_ORDERS=5
internal const val CHOP_TAPS=3
internal const val COOK_TIME=6f            // stove: chopped -> cooked
internal const val BURN_TIME=4.5f          // then this long before it burns
internal const val RESPAWN_TIME=2.6f       // a floor pad restocks this long after its ingredient is lifted
internal const val SERVE_REACH=1.15f       // how close to the serving hatch Serve works
internal const val FIRE_TIME=9f            // fire burns out on its own after this long (and burns the pot)
internal const val FIRE_TAPS=3
internal const val REPAIR_REACH=1.50f
internal const val POWER_TIME=10f
internal const val MOMMY_START=20f         // she wakes up after 20 s
internal const val MOMMY_SPEED=2.55f
internal const val MOMMY_LUNGE_COOL=4.2f
internal const val MOMMY_LUNGE_TIME=.5f
internal const val MOMMY_LUNGE_SPEED=5.4f
internal const val MOMMY_HIT=.66f
internal const val MOMMY_RETREAT=5.5f      // after a hit she backs off for a moment
internal const val RAT_SPEED=3.1f
internal const val RAT_LIFE=7f
internal const val EVENT_START=60f          // first event after the first minute
internal const val EV_BREAK=52f             // seconds between events (one at a time, never two at once)
internal val EVENT_ORDER=intArrayOf(EV_FIRE,EV_POWER,EV_RAT)

internal const val FLOOR=0
internal const val LIFT=1
internal const val HELD=2
internal const val LOWER=3
internal const val GONE=4

internal const val RAW=0
internal const val CHOPPED=1
internal const val COOKING=2
internal const val COOKED=3
internal const val BURNT=4

internal const val PREP=0
internal const val STOVE=1
internal const val HATCH=2

internal const val EV_NONE=0
internal const val EV_POWER=1
internal const val EV_FIRE=2
internal const val EV_RAT=3

internal val FOOD_NAMES=arrayOf("Berry Pie","Cheese Melt","Veggie Stew","Blue Cake")
internal val ITEM_COLORS=intArrayOf(0xd8354a,0xf2b134,0x58b84e,0x3f8fe0)

// Room inner faces (the walls stand just outside these). +z is down the screen, away from the
// far wall; the camera sits on the +z side looking toward -z.
internal const val ROOM_HALF_W=6.40f
internal const val ROOM_HALF_D=3.90f

internal data class KitchenBlock(val x0:Float,val z0:Float,val x1:Float,val z1:Float,val height:Float)

// 0 = cutting board (prep), 1 = stove, 2 = serving hatch on the far wall.
internal val KITCHEN_BLOCKS=listOf(
    KitchenBlock(-4.35f,-1.80f,-2.55f,-.70f,1.0f),
    KitchenBlock(1.75f,1.00f,3.95f,2.00f,1.0f),
    KitchenBlock(1.30f,-3.90f,3.30f,-3.30f,.95f),
)
internal val CHEF_SPAWNS=arrayOf(floatArrayOf(0f,1.6f),floatArrayOf(-1.5f,1.9f),floatArrayOf(.9f,2.9f),floatArrayOf(-.9f,2.9f))
internal val PAD_POS=arrayOf(floatArrayOf(-1.20f,.55f),floatArrayOf(1.00f,-1.65f),floatArrayOf(4.75f,-1.45f),floatArrayOf(-5.15f,1.95f))
internal val PAD_SIZE=floatArrayOf(.44f,.44f,.40f,.40f)
internal val FIRE_X=2.85f
internal val FIRE_Z=1.50f
internal val HATCH_SPOT_X=2.30f

internal fun foodName(kind:Int)=FOOD_NAMES[kind.coerceIn(0,3)]
internal fun stageName(stage:Int)=when(stage) {
    RAW->"raw";CHOPPED->"chopped";COOKING->"cooking";COOKED->"cooked";else->"burnt"
}

/** A floor ingredient or a dish as the renderer sees it: an immutable snapshot blended per frame. */
internal data class KitchenItem(val id:Int,val kind:Int,val size:Float,val x:Float,val y:Float,val z:Float,
    val state:Int=FLOOR,val stage:Int=RAW,val t:Float=0f,val fromX:Float=0f,val fromY:Float=0f,val fromZ:Float=0f,
    val toX:Float=0f,val toY:Float=0f,val toZ:Float=0f,val squash:Float=0f,val yaw:Float=0f,val shake:Float=0f,
    val chop:Int=0,val cook:Float=0f,val onStation:Int=-1) {
    val active:Boolean get()=state!=GONE
    fun blend(old:KitchenItem?,f:Float):KitchenItem {
        if(old==null || old.state==GONE || old.id!=id) return this
        val k=f.coerceIn(0f,1f)
        return copy(x=old.x+(x-old.x)*k,y=old.y+(y-old.y)*k,z=old.z+(z-old.z)*k,
            squash=old.squash+(squash-old.squash)*k,yaw=old.yaw+(yaw-old.yaw)*k,shake=old.shake+(shake-old.shake)*k,
            cook=old.cook+(cook-old.cook)*k)
    }
}

internal class LiveItem(val id:Int,var kind:Int,var size:Float,x:Float,z:Float) {
    var x=x;var y=0f;var z=z
    var state=FLOOR;var stage=RAW;var t=0f
    var fromX=0f;var fromY=0f;var fromZ=0f;var toX=0f;var toY=0f;var toZ=0f
    var squash=0f;var yaw=0f;var shake=0f;var chop=0;var cook=0f;var onStation=-1;var pad=-1;var holder=0
    fun snap()=KitchenItem(id,kind,size,x,y,z,state,stage,t,fromX,fromY,fromZ,toX,toY,toZ,squash,yaw,shake,chop,cook,onStation)
    fun reset(kind:Int,size:Float,x:Float,z:Float,pad:Int) {
        this.kind=kind;this.size=size;this.x=x;this.y=0f;this.z=z;state=FLOOR;stage=RAW;t=0f
        fromX=0f;fromY=0f;fromZ=0f;toX=0f;toY=0f;toZ=0f;squash=1f;yaw=0f;shake=0f;chop=0;cook=0f;onStation=-1;this.pad=pad
    }
}

internal data class KitchenChef(var x:Float=0f,var z:Float=0f,var vx:Float=0f,var vz:Float=0f,
    var yaw:Float=PI.toFloat(),var speed:Float=0f,var legPhase:Float=0f,var distance:Float=0f,
    var carry:Int=-1,var dash:Float=0f,var dashCool:Float=0f,var dashYaw:Float=PI.toFloat(),
    var stumble:Float=0f,var stumbleCool:Float=0f,var time:Float=0f,var deny:Float=0f,var active:Boolean=true) {
    /** 0 at rest, 1 at the start of a dash - the renderer leans the body by this. */
    val lean:Float get()=if(dash>0f) (dash/DASH_TIME).coerceIn(0f,1f) else 0f
    /** -1..1 idle breathing wave. */
    val breath:Float get()=sin(time*2.3f)
    /** Walk cycle amount 0..1, from real speed so feet never cycle on the spot. */
    val gait:Float get()=(speed/MAX_SPEED).coerceIn(0f,1f)
    fun blend(old:KitchenChef?,f:Float):KitchenChef {
        if(old==null) return this
        val k=f.coerceIn(0f,1f)
        return copy(x=old.x+(x-old.x)*k,z=old.z+(z-old.z)*k,vx=old.vx+(vx-old.vx)*k,vz=old.vz+(vz-old.vz)*k,
            yaw=old.yaw+wrap(yaw-old.yaw)*k,speed=old.speed+(speed-old.speed)*k,
            legPhase=old.legPhase+(legPhase-old.legPhase)*k,dash=old.dash+(dash-old.dash)*k,
            dashCool=old.dashCool+(dashCool-old.dashCool)*k,stumble=old.stumble+(stumble-old.stumble)*k,
            stumbleCool=old.stumbleCool+(stumbleCool-old.stumbleCool)*k,deny=old.deny+(deny-old.deny)*k,
            dashYaw=old.dashYaw+wrap(dashYaw-old.dashYaw)*k)
    }
}

internal data class KitchenOrder(val id:Int,val kind:Int,val left:Float,val patience:Float) {
    val fraction:Float get()=(left/patience).coerceIn(0f,1f)
}

// Mommy Long Legs. pose: 0 idle, 1 walk A, 2 walk B, 3 claw, 4 lunge.
internal data class KitchenMommy(val x:Float,val z:Float,val yaw:Float=PI.toFloat(),val pose:Int=0,val active:Boolean=false,val speed:Float=0f) {
    fun blend(old:KitchenMommy?,f:Float):KitchenMommy {
        if(old==null) return this
        val k=f.coerceIn(0f,1f)
        return copy(x=old.x+(x-old.x)*k,z=old.z+(z-old.z)*k,yaw=old.yaw+wrap(yaw-old.yaw)*k,speed=old.speed+(speed-old.speed)*k)
    }
}
internal data class KitchenRat(val x:Float,val z:Float,val yaw:Float=0f,val alive:Boolean=true,val run:Float=0f) {
    fun blend(old:KitchenRat?,f:Float):KitchenRat {
        if(old==null) return this
        val k=f.coerceIn(0f,1f)
        return copy(x=old.x+(x-old.x)*k,z=old.z+(z-old.z)*k,yaw=old.yaw+wrap(yaw-old.yaw)*k)
    }
}

internal data class KitchenFrame(val tick:Int,val chefs:List<KitchenChef>,val me:Int,val items:List<KitchenItem>,
    val orders:List<KitchenOrder>,val score:Int,val combo:Int,val served:Int,val stars:Int,val timeLeft:Float,
    val roundOver:Boolean,val target:Int,val action:String,val targetStation:Int,val mommy:KitchenMommy,
    val event:Int,val eventLeft:Float,val power:Float,val rat:KitchenRat?,val fireLeft:Float,
    val events:Int,val note:String,val noteUntil:Int,val orderStamp:Int) {
    /** The local player's chef. */
    val chef:KitchenChef get()=chefs[me.coerceIn(0,chefs.size-1)]
    val carrying:Boolean get()=chef.carry>=0
    val paused:Boolean get()=!chef.active
    fun between(prev:KitchenFrame?,alpha:Float):KitchenFrame {
        if(prev==null || prev.tick>=tick) return this
        val f=alpha.coerceIn(0f,1f)
        return copy(chefs=chefs.mapIndexed { i,c->c.blend(prev.chefs.getOrNull(i),f) },
            items=items.mapIndexed { i,b->b.blend(prev.items.getOrNull(i),f) },
            mommy=mommy.blend(prev.mommy,f),rat=rat?.blend(prev.rat,f))
    }
}

internal class KitchenWorld(players:Int=1,seed:Long=20260001L) {
    val players=players.coerceIn(1,MAX_PLAYERS)
    var tick=0;private set
    var elapsed=0f;private set
    var over=false;private set
    var score=0;private set
    var combo=0;private set
    var served=0;private set
    var stars=0;private set
    val chefs=List(this.players) { i->KitchenChef(x=CHEF_SPAWNS[i][0],z=CHEF_SPAWNS[i][1]) }
    /** Solo/legacy alias for player 1. */
    val chef:KitchenChef get()=chefs[0]

    private val rng=Random(seed)
    private val pads=List(4) { k->KitchenPad(k,PAD_POS[k][0],PAD_POS[k][1],PAD_SIZE[k]) }
    val items=mutableListOf<LiveItem>()
    val orders=mutableListOf<KitchenOrder>()
    private var orderSeq=0
    private var nextOrderAt=0f
    private var orderStamp=1

    // Mommy
    var mommy=KitchenMommy(x=-5.4f,z=-3.0f,active=false);private set
    private var wake=MOMMY_START
    private var mRetreat=0f
    private var mLungeCool=2.5f
    private var mLunge=0f
    private var mPoseT=0f
    private var mWalkPhase=0f

    // Events: one at a time, never before the first minute, never the same kind twice in a row.
    var event=EV_NONE;private set
    private var eventLeft=0f
    private var nextEventAt=EVENT_START
    private var eventCount=0
    var power=0f;private set
    private var fireTaps=0
    var rat:KitchenRat?=null;private set
    private var ratDir=0
    private var ratTarget=-1
    private var ratClock=0f
    private var ratStolen=false

    private val lastAction=IntArray(MAX_PLAYERS)
    private val lastDash=IntArray(MAX_PLAYERS)
    private val lastStumbleAt=FloatArray(MAX_PLAYERS) { -10f }
    private var signals=0
    private var note=""
    private var noteUntil=0

    init {
        // Four raw ingredients on the pads first (ids 0..3, matching the pads), then spare slots that
        // restock pads as ingredients are carried away.
        for(k in 0..3) {
            val it=LiveItem(items.size,k,PAD_SIZE[k],PAD_POS[k][0],PAD_POS[k][1]).also { it.pad=k }
            items.add(it);pads[k].item=it.id
        }
        repeat(8) { items.add(LiveItem(items.size,0,.4f,0f,0f).also { it.state=GONE }) }
        repeat(min(players,2)) { spawnOrder() }
    }

    private fun signal(text:String) { signals++;note=text;noteUntil=tick+110 }
    private fun signal(text:String,ticks:Int) { signals++;note=text;noteUntil=tick+ticks }

    // ---------------------------------------------------------------- queries
    private fun awaitingTransition()=items.any { it.state==LIFT || it.state==LOWER }

    private fun nearHatch(p:KitchenChef):Boolean {
        val b=KITCHEN_BLOCKS[HATCH]
        val cx=p.x.coerceIn(b.x0,b.x1);val cz=p.z.coerceIn(b.z0,b.z1)
        return p.z>b.z1-.05f && hypot(p.x-cx,p.z-cz)<=SERVE_REACH && abs(p.x-HATCH_SPOT_X)<1.15f
    }
    private fun nearFire(p:KitchenChef)=event==EV_FIRE && eventLeft>0f && hypot(p.x-FIRE_X,p.z-FIRE_Z)<=REPAIR_REACH
    private fun stationUnder(tx:Float,tz:Float,margin:Float):Int {
        for(s in 0..1) {
            val b=KITCHEN_BLOCKS[s]
            if(tx>b.x0-margin && tx<b.x1+margin && tz>b.z0-margin && tz<b.z1+margin) return s
        }
        return -1
    }
    /** Where a carried item would land if dropped now. */
    private fun dropPlan(p:KitchenChef,it:LiveItem):FloatArray {
        val tx=p.x+sin(p.yaw)*DROP_REACH;val tz=p.z+cos(p.yaw)*DROP_REACH
        val s=stationUnder(tx,tz,it.size*.5f)
        if(s>=0) {
            val b=KITCHEN_BLOCKS[s];val inset=min(.42f,(b.x1-b.x0)*.5f-.05f)
            return floatArrayOf(tx.coerceIn(b.x0+inset,b.x1-inset),b.height,tz.coerceIn(b.z0+.02f+inset*.35f,b.z1-inset*.35f),s.toFloat())
        }
        return floatArrayOf(tx,tz)
    }

    /** The item the chef's action button would use right now, or -1. */
    fun target(me:Int=0):Int=resolve(me).first
    /** The label on the action button for this chef: Pick up / Drop / Chop / Serve / Repair. */
    fun action(me:Int=0):String=resolve(me).second
    /** Station [resolve] points at: -1 none, 0 prep, 1 stove, 2 hatch, 3 fire. */
    fun targetStation(me:Int=0):Int=resolve(me).third

    private fun resolve(me:Int):Triple<Int,String,Int> {
        val p=chefs[me.coerceIn(0,chefs.size-1)]
        if(p.carry>=0) {
            val it=items[p.carry]
            return if(it.stage==COOKED && nearHatch(p)) Triple(it.id,"Serve",HATCH) else Triple(it.id,"Drop",-1)
        }
        if(nearFire(p)) return Triple(-1,"Repair",3)
        if(awaitingTransition()) return Triple(-1,"Pick up",-1)
        return pickTarget(p)?.let { t ->
            val it=items[t]
            Triple(t,if(it.onStation==PREP && it.stage==RAW) "Chop" else "Pick up",it.onStation)
        } ?: Triple(-1,"Pick up",-1)
    }
    private fun pickTarget(p:KitchenChef):Int? {
        var best=-1;var bestScore=Float.MAX_VALUE
        for(it in items) {
            if(it.state!=FLOOR || it.onStation==HATCH) continue
            if(it.onStation==STOVE && it.stage==COOKING) continue
            val dx=it.x-p.x;val dz=it.z-p.z
            val centre=hypot(dx,dz)
            var edge=centre-it.size*.5f
            // Items sitting on a counter are reached over its edge.
            if(it.onStation>=0) edge=max(0f,centre-.55f-it.size*.4f)
            if(edge>REACH) continue
            val facing=(dx*sin(p.yaw)+dz*cos(p.yaw))/max(.05f,centre)
            val score=edge-.30f*facing
            if(score<bestScore) { bestScore=score;best=it.id }
        }
        return if(best<0) null else best
    }

    private fun mommyNearestChef():Int {
        var best=0;var bestD=Float.MAX_VALUE
        for(i in 0 until players) {
            if(!chefs[i].active) continue
            val d=hypot(chefs[i].x-mommy.x,chefs[i].z-mommy.z)
            if(d<bestD) { bestD=d;best=i }
        }
        return best
    }

    fun snapshot(me:Int=0):KitchenFrame {
        val r=resolve(me)
        return KitchenFrame(tick,chefs.map { it.copy() },me,items.map { it.snap() },orders.map { it.copy() },
            score,combo,served,stars,(ROUND_TIME-elapsed).coerceAtLeast(0f),over,r.first,r.second,r.third,mommy.copy(),
            event,(eventLeft).coerceAtLeast(0f),power,rat?.copy(),if(event==EV_FIRE) eventLeft.coerceAtLeast(0f) else 0f,
            signals,note,noteUntil,orderStamp)
    }

    // ---------------------------------------------------------------- step
    fun step(input:KitchenInput)=step(listOf(input))

    fun step(inputs:List<KitchenInput>) {
        tick++
        for(i in 0 until players) chefs[i].time+=STEP
        if(over) { stepItems();return }
        elapsed+=STEP

        for(i in 0 until players) {
            val p=chefs[i]
            p.deny=max(0f,p.deny-STEP)
            if(!p.active) {
                if(p.carry<0 && !awaitingTransition()) p.speed=0f
                continue
            }
            stepChef(i,inputs.getOrNull(i) ?: KitchenInput())
        }
        stepItems()
        stepPads()
        stepStations()
        stepOrders()
        stepMommy()
        stepEvents()
        if(elapsed>=ROUND_TIME) {
            over=true
            stars=when {
                served<=0 -> 0
                score>=1700*players -> 3
                score>=800*players -> 2
                else -> 1
            }
            signal("Round over",180)
        }
    }

    /** Freeze a chef (dropped/disconnected in co-op, or waiting in the lobby). */
    fun present(i:Int,on:Boolean) {
        if(i !in 0 until players) return
        chefs[i].active=on
        if(!on) {
            chefs[i].speed=0f;chefs[i].dash=0f
            val c=chefs[i].carry
            if(c>=0 && items[c].state==HELD) dropAt(chefs[i],items[c],floorLanding(chefs[i],items[c]))
        }
    }

    private fun stepChef(i:Int,input:KitchenInput) {
        val p=chefs[i]
        p.dashCool=max(0f,p.dashCool-STEP)
        p.stumble=max(0f,p.stumble-STEP)
        if(p.stumbleCool>0f) p.stumbleCool=max(0f,p.stumbleCool-STEP)

        // ---- Joystick ----
        val mag=min(1f,hypot(input.x,input.z))
        val active=mag>DEADZONE
        val ix=if(active) input.x/mag else 0f
        val iz=if(active) input.z/mag else 0f

        // ---- Dash (edge triggered on the button counter) ----
        if(input.dash!=lastDash[i]) {
            lastDash[i]=input.dash
            if(p.dashCool<=0f && p.stumble<=0f) {
                p.dashYaw=if(active) atan2(ix,iz) else p.yaw
                p.dash=DASH_TIME;p.dashCool=DASH_COOLDOWN
                if(i==0) signal("Dash")
            }
        }

        val slowed=if(p.stumble>0f) .22f else 1f
        val top=MAX_SPEED*slowed
        if(p.dash>0f) {
            // Burst: starts at DASH_SPEED and eases down to walking speed over DASH_TIME.
            p.dash=max(0f,p.dash-STEP)
            val k=p.dash/DASH_TIME
            p.speed=top+(DASH_SPEED-top)*(k*k)
            p.yaw+=wrap(p.dashYaw-p.yaw)*(1f-exp(-STEP/.03f))
        } else if(active) {
            p.yaw+=wrap(atan2(ix,iz)-p.yaw)*(1f-exp(-STEP/(TURN_TIME/2.3f)))
            val want=top*mag
            p.speed=if(p.speed<want) min(want,p.speed+top/ACCEL_TIME*STEP)
            else max(want,p.speed-(top/ACCEL_TIME*2.2f)*STEP)
        } else {
            p.speed=max(0f,p.speed-top/BRAKE_TIME*STEP)
        }

        // ---- Move, collide, stumble ----
        val fx=sin(p.yaw);val fz=cos(p.yaw)
        val want=p.speed*STEP
        var nx=p.x+fx*want;var nz=p.z+fz*want
        var blocked=false
        val limX=ROOM_HALF_W-CHEF_RADIUS;val limZ=ROOM_HALF_D-CHEF_RADIUS
        if(nx<-limX) { nx=-limX;blocked=true } else if(nx>limX) { nx=limX;blocked=true }
        if(nz<-limZ) { nz=-limZ;blocked=true } else if(nz>limZ) { nz=limZ;blocked=true }
        for(b in KITCHEN_BLOCKS) {
            val cx=nx.coerceIn(b.x0,b.x1);val cz=nz.coerceIn(b.z0,b.z1)
            val dx=nx-cx;val dz=nz-cz
            val d=hypot(dx,dz)
            if(d>=CHEF_RADIUS) continue
            blocked=true
            if(d>1e-4f) {
                nx=cx+dx/d*CHEF_RADIUS;nz=cz+dz/d*CHEF_RADIUS
            } else {
                // Centre is inside the block: leave through the nearest face.
                val outs=floatArrayOf(nx-b.x0,b.x1-nx,nz-b.z0,b.z1-nz)
                when(outs.indices.minByOrNull { outs[it] }) {
                    0->nx=b.x0-CHEF_RADIUS;1->nx=b.x1+CHEF_RADIUS
                    2->nz=b.z0-CHEF_RADIUS;else->nz=b.z1+CHEF_RADIUS
                }
            }
        }
        // Chefs are solid to each other too (soft separation so nobody gets stuck).
        for(j in 0 until players) {
            if(j==i) continue
            val o=chefs[j]
            val dx=nx-o.x;val dz=nz-o.z;val d=hypot(dx,dz)
            val minD=CHEF_RADIUS*2f
            if(d<minD && d>1e-4f) { nx=o.x+dx/d*minD;nz=o.z+dz/d*minD;blocked=true }
        }
        val moved=hypot(nx-p.x,nz-p.z)
        val impact=if(blocked) p.speed else 0f
        p.x=nx;p.z=nz
        p.vx=if(moved>0f) fx*moved/STEP else 0f
        p.vz=if(moved>0f) fz*moved/STEP else 0f
        // Leg cycle comes from the distance actually travelled, never from clock time.
        p.distance+=moved
        p.legPhase=p.distance/STRIDE_LENGTH*6.283185f
        if(blocked) {
            // A stumble needs speed and a run-up: leaning on a wall or counter never bonks twice.
            if(impact>=STUMBLE_SPEED && p.stumbleCool<=0f && p.distance-lastStumbleAt[i]>1.0f) {
                p.stumble=STUMBLE_TIME;p.stumbleCool=STUMBLE_COOLDOWN;p.speed=0f;p.dash=0f
                lastStumbleAt[i]=p.distance
                if(i==0) signal("Stumble")
            } else if(moved<want*.5f && p.dash<=0f) p.speed=0f
        }

        // ---- Action button (edge triggered) ----
        if(input.action!=lastAction[i]) {
            lastAction[i]=input.action
            act(i)
        }
    }

    // ---------------------------------------------------------------- actions
    private fun refuse(p:KitchenChef,it:LiveItem?,text:String) {
        p.deny=.42f
        if(it!=null) it.shake=1f
        signal(text)
    }

    private fun act(i:Int) {
        val p=chefs[i]
        if(p.stumble>0f || !p.active) return
        if(awaitingTransition()) return
        if(p.carry>=0) {
            val it=items[p.carry]
            if(it.state!=HELD) return
            if(it.stage==COOKED && nearHatch(p)) { serve(p,it);return }
            // Drop where the chef is facing; counters are handled first, then the floor.
            val s=stationUnder(p.x+sin(p.yaw)*DROP_REACH,p.z+cos(p.yaw)*DROP_REACH,it.size*.5f)
            if(s>=0) {
                if(s==STOVE) {
                    if(it.stage!=CHOPPED) {
                        refuse(p,it,when(it.stage) {
                            RAW->"Chop it first!";COOKED->"Already cooked!";BURNT->"It's burnt!";else->"Still cooking!"
                        })
                        return
                    }
                }
                val plan=dropPlan(p,it)
                val b=KITCHEN_BLOCKS[s]
                dropAt(p,it,plan)
                if(s==STOVE) signal("On the stove — cooking",40) else signal("On the board — CHOP it",48)
                return
            }
            // Floor landing: pull it back out of walls, counters and other items.
            var tx=p.x+sin(p.yaw)*DROP_REACH;var tz=p.z+cos(p.yaw)*DROP_REACH
            val half=it.size*.5f
            for(k in 0..3) {
                tx=tx.coerceIn(-ROOM_HALF_W+half,ROOM_HALF_W-half)
                tz=tz.coerceIn(-ROOM_HALF_D+half,ROOM_HALF_D-half)
                for(b in KITCHEN_BLOCKS) {
                    if(tx>b.x0-half && tx<b.x1+half && tz>b.z0-half && tz<b.z1+half) {
                        val outs=listOf(b.x0-half-tx,tx-(b.x1+half),b.z0-half-tz,tz-(b.z1+half))
                        when(outs.indices.minByOrNull { abs(outs[it]) }) {
                            0->tx=b.x0-half;1->tx=b.x1+half;2->tz=b.z0-half;else->tz=b.z1+half
                        }
                    }
                }
                for(o in items) if(o.id!=it.id && o.state==FLOOR && o.onStation<0 &&
                    abs(o.x-tx)<half+o.size*.5f+.02f && abs(o.z-tz)<half+o.size*.5f+.02f) {
                    val ox=tx-o.x;val oz=tz-o.z
                    if(abs(ox)>abs(oz)) tx=o.x+(if(ox>=0) 1 else -1)*(half+o.size*.5f+.03f)
                    else tz=o.z+(if(oz>=0) 1 else -1)*(half+o.size*.5f+.03f)
                }
            }
            if(it.stage==COOKED) signal("Dish dropped — SERVE it at the hatch",40) else signal("Dropped")
            dropAt(p,it,floatArrayOf(tx,0f,tz,-1f))
            return
        }
        // Empty-handed: Repair first, then the highlighted item.
        if(nearFire(p)) { repairFire(p);return }
        val t=pickTarget(p) ?: return
        val it=items[t]
        if(it.onStation==PREP && it.stage==RAW) { chop(p,it);return }
        it.state=LIFT;it.t=0f;it.holder=i
        it.fromX=it.x;it.fromY=it.y;it.fromZ=it.z
        if(it.pad>=0) { pads[it.pad].item=-1;pads[it.pad].respawn=RESPAWN_TIME;it.pad=-1 }
        it.onStation=-1
        // Look at what is being picked up so the reach reads clearly.
        p.yaw=atan2(it.x-p.x,it.z-p.z)
        if(i==0) signal("Picked up")
    }

    private fun dropAt(p:KitchenChef,it:LiveItem,target:FloatArray) {
        it.state=LOWER;it.t=0f
        it.fromX=it.x;it.fromY=it.y;it.fromZ=it.z
        it.toX=target[0];it.toY=target[1];it.toZ=target[2]
        it.onStation=target[3].toInt()
        p.carry=-1
    }
    private fun floorLanding(p:KitchenChef,it:LiveItem):FloatArray {
        val half=it.size*.5f
        return floatArrayOf((p.x+sin(p.yaw)*DROP_REACH).coerceIn(-ROOM_HALF_W+half,ROOM_HALF_W-half),0f,
            (p.z+cos(p.yaw)*DROP_REACH).coerceIn(-ROOM_HALF_D+half,ROOM_HALF_D-half),-1f)
    }

    private fun chop(p:KitchenChef,it:LiveItem) {
        if(it.chop>=CHOP_TAPS) return
        it.chop++;it.squash=1f;it.shake=.7f
        if(it.chop>=CHOP_TAPS) {
            it.stage=CHOPPED;it.chop=0;it.squash=1f
            signal("Chopped! Drop it on the stove",70)
        } else signal("Chop ${it.chop}/$CHOP_TAPS",40)
    }

    private fun serve(p:KitchenChef,it:LiveItem) {
        val order=orders.filter { it.kind==it.kind }.minByOrNull { it.id }
        if(order==null) {
            refuse(p,it,"Nobody ordered ${foodName(it.kind)}!")
            return
        }
        orders.remove(order)
        it.state=GONE;it.onStation=-1;p.carry=-1
        combo=min(combo+1,9);served++
        val bonus=(order.fraction*100f).toInt().coerceIn(0,100)   // faster service = bigger tip
        val gain=100+bonus+combo*25
        score+=gain
        signal("+$gain  ${foodName(it.kind)} served!",70)
        p.yaw=atan2(HATCH_SPOT_X-p.x,-3.7f-p.z)
    }

    private fun repairFire(p:KitchenChef) {
        fireTaps++
        p.yaw=atan2(FIRE_X-p.x,FIRE_Z-p.z)
        if(fireTaps>=FIRE_TAPS) {
            event=EV_NONE;eventLeft=0f;fireTaps=0
            signal("Fire out!",60)
        } else signal("Repair ${fireTaps}/$FIRE_TAPS",40)
    }

    // ---------------------------------------------------------------- items / stations
    private fun stepItems() {
        for(it in items) {
            if(it.shake>0f) it.shake=max(0f,it.shake-STEP/.35f)
            if(it.squash>0f) it.squash=max(0f,it.squash-STEP/SQUASH_TIME)
            if(it.state==GONE) continue
            val p=chefs[it.holder.coerceIn(0,chefs.size-1)]
            when(it.state) {
                LIFT -> {
                    val hx=p.x+sin(p.yaw)*HAND_FORWARD
                    val hz=p.z+cos(p.yaw)*HAND_FORWARD
                    it.t=min(1f,it.t+STEP/LIFT_TIME)
                    val k=it.t*it.t*(3f-2f*it.t)
                    it.x=it.fromX+(hx-it.fromX)*k
                    it.z=it.fromZ+(hz-it.fromZ)*k
                    it.y=it.fromY+(HAND_HEIGHT-it.fromY)*k+sin(PI.toFloat()*it.t)*LIFT_ARC
                    it.yaw=p.yaw
                    if(it.t>=1f) {
                        it.state=HELD;it.y=HAND_HEIGHT;p.carry=it.id;it.squash=1f
                        it.x=hx;it.z=hz
                    }
                }
                HELD -> {
                    val hx=p.x+sin(p.yaw)*HAND_FORWARD
                    val hz=p.z+cos(p.yaw)*HAND_FORWARD
                    val bob=abs(sin(p.legPhase))*.04f*p.gait
                    // Hands carry the item with a touch of lag so turns and dashes feel weighty.
                    val k=1f-exp(-STEP/.045f)
                    it.x+=(hx-it.x)*k;it.z+=(hz-it.z)*k
                    it.y+=(HAND_HEIGHT+bob+sin(p.time*2.3f)*.012f-it.y)*k
                    it.yaw+=wrap(p.yaw-it.yaw)*k
                }
                LOWER -> {
                    it.t=min(1f,it.t+STEP/LOWER_TIME)
                    val k=it.t*it.t*(3f-2f*it.t)
                    it.x=it.fromX+(it.toX-it.fromX)*k
                    it.z=it.fromZ+(it.toZ-it.fromZ)*k
                    it.y=it.fromY+(it.toY-it.fromY)*k+sin(PI.toFloat()*it.t)*LOWER_ARC*min(1f,1.4f-it.t)
                    if(it.t>=1f) {
                        it.state=FLOOR;it.x=it.toX;it.y=it.toY;it.z=it.toZ;it.squash=1f
                        if(it.onStation==STOVE && it.stage==CHOPPED) { it.stage=COOKING;it.cook=0f }
                    }
                }
            }
        }
    }

    private class KitchenPad(val kind:Int,val x:Float,val z:Float,val size:Float) {
        var item=-1;var respawn=0f
    }
    private fun stepPads() {
        for(pad in pads) {
            if(pad.item>=0) continue
            pad.respawn-=STEP
            if(pad.respawn>0f) continue
            val slot=items.firstOrNull { it.state==GONE } ?: continue
            slot.reset(pad.kind,pad.size,pad.x,pad.z,pads.indexOf(pad))
            pad.item=slot.id
        }
    }

    private fun stepStations() {
        for(it in items) {
            if(it.state!=FLOOR || it.onStation!=STOVE) continue
            if(it.stage==COOKING || it.stage==COOKED) {
                it.cook+=STEP
                if(it.stage==COOKING && it.cook>=COOK_TIME) {
                    it.stage=COOKED;it.squash=1f
                    signal("Dish ready — SERVE it!",70)
                }
                if(it.stage==COOKED && it.cook>=COOK_TIME+BURN_TIME) {
                    it.stage=BURNT;it.shake=1f
                    signal("Burnt! It's ruined",70)
                }
            }
        }
    }

    // ---------------------------------------------------------------- orders / score
    private fun spawnOrder() {
        if(orders.size>=MAX_ORDERS) return
        // The very first ticket is always Berry Pie (kind 0) so a round opens the same way every time.
        // After that, prefer a dish with no open ticket so most tickets are distinct, but more chefs
        // get orders faster, so duplicates are allowed (up to two of a kind) once the pool runs dry.
        val open=orders.groupingBy { it.kind }.eachCount()
        val free=(0..3).filter { (open[it] ?: 0)==0 }
        val pool=free.ifEmpty { (0..3).filter { (open[it] ?: 0)<2 } }
        val kind=when {
            orderSeq==0 -> 0
            pool.isEmpty() -> return
            else -> pool[rng.nextInt(pool.size)]
        }
        orders.add(KitchenOrder(orderSeq++,kind,ORDER_PATIENCE,ORDER_PATIENCE))
        orderStamp++
        if(elapsed>0f) signal("New order: ${foodName(kind)}",55)
    }
    private fun orderGap()=ORDER_GAP/(0.62f+0.38f*players)
    private fun stepOrders() {
        nextOrderAt-=STEP
        if(nextOrderAt<=0f) {
            spawnOrder()
            nextOrderAt=orderGap()*(if(orders.size==0) .5f else 1f)
        }
        var lost=false
        val bad=orders.filter { it.left<=0f }
        if(bad.isNotEmpty()) {
            bad.forEach { orders.remove(it) }
            combo=0;lost=true
        }
        for(k in orders.indices) {
            val o=orders[k]
            orders[k]=o.copy(left=o.left-STEP)
        }
        // opened tickets start losing patience only after the tick they appear on
        if(lost) signal("Order lost! Combo reset",80)
    }

    // ---------------------------------------------------------------- Mommy Long Legs
    private fun stepMommy() {
        if(elapsed<wake) { mommy=mommy.copy(active=false,pose=0,speed=0f);return }
        var x=mommy.x;var z=mommy.z;var yaw=mommy.yaw
        val target=mommyNearestChef()
        val tp=chefs[target]
        val dx=tp.x-x;val dz=tp.z-z
        val dist=hypot(dx,dz)
        mPoseT+=STEP
        mLungeCool-=STEP
        if(mRetreat>0f) {
            // Back off after a hit: crawl to the nearest corner and wait.
            mRetreat-=STEP
            val cx=if(x<0) -5.6f else 5.6f;val cz=if(z<0) -3.1f else 3.1f
            val ax=cx-x;val az=cz-z;val ad=hypot(ax,az)
            if(ad>.35f) {
                yaw=turnTo(yaw,atan2(ax,az))
                val r=resolveMommy(x+ax/ad*MOMMY_SPEED*.8f*STEP,z+az/ad*MOMMY_SPEED*.8f*STEP)
                x=r[0];z=r[1]
            }
            mommy=KitchenMommy(x,z,yaw,if(ad>.35f) 1+(floor(mWalkPhase/2.2f).toInt()%2) else 0,true,if(ad>.35f) MOMMY_SPEED*.8f else 0f)
            return
        }
        if(mLunge>0f) {
            mLunge-=STEP
            val step=MOMMY_LUNGE_SPEED*STEP
            x+=sin(yaw)*step;z+=cos(yaw)*step
            val r=resolveMommy(x,z)
            x=r[0];z=r[1]
            mWalkPhase+=1.4f
        } else {
            val lungeAt=dist<2.6f && mLungeCool<=0f && tp.stumble<=0f && tp.active
            if(lungeAt) {
                mLunge=MOMMY_LUNGE_TIME;mLungeCool=MOMMY_LUNGE_COOL;mPoseT=0f
                yaw=atan2(dx,dz)
                signal("Mommy lunges!",50)
            } else {
                val speed=MOMMY_SPEED*(if(players>2) .92f else 1f)
                val wantYaw=atan2(dx,dz)
                yaw=turnTo(yaw,wantYaw)
                val nx=x+sin(yaw)*speed*STEP;val nz=z+cos(yaw)*speed*STEP
                val r=resolveMommy(nx,nz)
                if(hypot(r[0]-x,r[1]-z)<speed*STEP*.3f) {
                    // Blocked: try sliding along either face toward the chef.
                    val ax=resolveMommy(x+sign(dx)*speed*STEP,z);val az=resolveMommy(x,z+sign(dz)*speed*STEP)
                    if(abs(ax[0]-x)>abs(az[1]-z)) { x=ax[0];z=ax[1] } else { x=az[0];z=az[1] }
                } else { x=r[0];z=r[1] }
                x=x.coerceIn(-ROOM_HALF_W+.45f,ROOM_HALF_W-.45f);z=z.coerceIn(-ROOM_HALF_D+.45f,ROOM_HALF_D-.45f)
                mWalkPhase+=speed*STEP
            }
        }
        // Contact: stumble + drop + combo reset, then she backs off.
        for(i in 0 until players) {
            val p=chefs[i]
            if(!p.active) continue
            if(hypot(p.x-x,p.z-z)<MOMMY_HIT) {
                mommyHit(i)
                mRetreat=MOMMY_RETREAT;mLunge=0f
                break
            }
        }
        val moving=mRetreat<=0f
        val pose=when {
            mLunge>0f -> 4
            moving && mWalkPhase>0f -> 1+(floor(mWalkPhase/2.2f).toInt()%2)
            else -> 0
        }
        val spd=if(mLunge>0f) MOMMY_LUNGE_SPEED else if(moving) MOMMY_SPEED else 0f
        mommy=KitchenMommy(x,z,yaw,pose,true,spd)
    }
    private fun turnTo(yaw:Float,want:Float):Float=yaw+wrap(want-yaw)*(1f-exp(-STEP/.11f))
    /** Push Mommy out of counters and the room walls; returns [x,z]. */
    private fun resolveMommy(x0:Float,z0:Float):FloatArray {
        var x=x0.coerceIn(-ROOM_HALF_W+.40f,ROOM_HALF_W-.40f);var z=z0.coerceIn(-ROOM_HALF_D+.40f,ROOM_HALF_D-.40f)
        val r=.40f
        for(b in KITCHEN_BLOCKS) {
            val cx=x.coerceIn(b.x0,b.x1);val cz=z.coerceIn(b.z0,b.z1)
            val dx=x-cx;val dz=z-cz;val d=hypot(dx,dz)
            if(d>=r) continue
            if(d>1e-4f) { x=cx+dx/d*r;z=cz+dz/d*r }
            else {
                val outs=floatArrayOf(x-b.x0,b.x1-x,z-b.z0,b.z1-z)
                when(outs.indices.minByOrNull { outs[it] }) {
                    0->x=b.x0-r;1->x=b.x1+r;2->z=b.z0-r;else->z=b.z1+r
                }
            }
        }
        return floatArrayOf(x,z)
    }
    private fun mommyHit(i:Int) {
        val p=chefs[i]
        p.stumble=STUMBLE_TIME;p.stumbleCool=STUMBLE_COOLDOWN;p.speed=0f;p.dash=0f
        combo=0
        val c=p.carry
        if(c>=0 && items[c].state==HELD) {
            val it=items[c]
            val half=it.size*.5f
            var tx=p.x;var tz=p.z
            for(b in KITCHEN_BLOCKS) {
                if(tx>b.x0-half && tx<b.x1+half && tz>b.z0-half && tz<b.z1+half) {
                    val outs=floatArrayOf(b.x0-half-tx,tx-(b.x1+half),b.z0-half-tz,tz-(b.z1+half))
                    when(outs.indices.minByOrNull { k->abs(outs[k]) }) {
                        0->tx=b.x0-half;1->tx=b.x1+half;2->tz=b.z0-half;else->tz=b.z1+half
                    }
                }
            }
            tx=tx.coerceIn(-ROOM_HALF_W+half,ROOM_HALF_W-half);tz=tz.coerceIn(-ROOM_HALF_D+half,ROOM_HALF_D-half)
            dropAt(p,it,floatArrayOf(tx,0f,tz,-1f))
        }
        signal(if(i==0) "Mommy got you!" else "Mommy got player ${i+1}!",80)
    }

    // ---------------------------------------------------------------- events
    private fun stepEvents() {
        if(power>0f && event!=EV_POWER) power=max(0f,power-STEP*2.5f)
        if(event!=EV_NONE) {
            eventLeft-=STEP
            if(event==EV_FIRE && eventLeft<=0f) fireBurnOut()
            if(eventLeft<=0f) {
                if(event==EV_RAT) rat=null
                event=EV_NONE;eventLeft=0f
                return
            }
            if(event==EV_POWER) power=min(1f,power+STEP*3f)
            if(event==EV_RAT) stepRat()
            return
        }
        if(elapsed>=nextEventAt && elapsed<ROUND_TIME-8f) {
            // Fire first, then power cut, then the rat, repeating - never the same one twice running.
            startEvent(EVENT_ORDER[eventCount%3])
            eventCount++
            nextEventAt=elapsed+EV_BREAK
        }
    }
    private fun startEvent(kind:Int) {
        event=kind
        when(kind) {
            EV_POWER -> { eventLeft=POWER_TIME;signal("POWER CUT! The lights are gone…",120) }
            EV_FIRE -> { eventLeft=FIRE_TIME;fireTaps=0;signal("FIRE on the stove! REPAIR it!",120) }
            EV_RAT -> {
                eventLeft=RAT_LIFE
                var best=0;var bestD=Float.MAX_VALUE
                for(i in pads.indices) {
                    val d=hypot(pads[i].x-(ROOM_HALF_W-1.2f),pads[i].z-(ROOM_HALF_D-1.1f))
                    if(pads[i].item>=0 && d<bestD) { bestD=d;best=i }
                }
                ratTarget=pads[best].item;ratDir=best
                rat=KitchenRat(ROOM_HALF_W-1.0f,ROOM_HALF_D-1.0f);ratClock=0f;ratStolen=false
                signal("A RAT! Dash into it to scare it off",120)
            }
        }
    }
    private fun fireBurnOut() {
        event=EV_NONE;eventLeft=0f;fireTaps=0
        for(it in items) if(it.state==FLOOR && it.onStation==STOVE && (it.stage==COOKING || it.stage==COOKED)) {
            it.stage=BURNT;it.shake=1f
        }
    }
    private fun stepRat() {
        val r=rat ?: return
        ratClock+=STEP
        var x=r.x;var z=r.z;var yaw=r.yaw;var run=r.run
        val targetItem=items.getOrNull(ratTarget)?.takeIf { it.pad>=0 && it.state==FLOOR }
        // Dash into the rat scares it off.
        for(i in 0 until players) {
            val p=chefs[i]
            if(p.active && p.dash>0f && hypot(p.x-x,p.z-z)<.95f) {
                rat=KitchenRat(x,z,yaw,alive=false,run=0f)
                signal("Rat scared off!",60)
                rat=null;event=EV_NONE;eventLeft=0f
                return
            }
        }
        if(targetItem!=null && !ratStolen) {
            val dx=targetItem.x-x;val dz=targetItem.z-z;val d=hypot(dx,dz)
            if(d<.55f) { ratStolen=true;ratClock=0f }
            else {
                val k=min(1f,RAT_SPEED*STEP/d)
                x+=dx*k;z+=dz*k;yaw=atan2(dx,dz);run+=RAT_SPEED*STEP
            }
        } else {
            // Run back to the corner with the ingredient.
            val cx=ROOM_HALF_W-1.0f;val cz=ROOM_HALF_D-1.0f
            val dx=cx-x;val dz=cz-z;val d=hypot(dx,dz)
            if(d<.3f) {
                if(ratStolen && targetItem!=null) stealItem(targetItem)
                rat=null;event=EV_NONE;eventLeft=0f
                return
            }
            val k=min(1f,RAT_SPEED*1.25f*STEP/d)
            x+=dx*k;z+=dz*k;yaw=atan2(dx,dz);run+=RAT_SPEED*1.25f*STEP
        }
        rat=KitchenRat(x,z,yaw,true,run)
    }
    private fun stealItem(it:LiveItem) {
        val pad=it.pad
        it.state=GONE;it.pad=-1
        if(pad>=0) { pads[pad].item=-1;pads[pad].respawn=max(pads[pad].respawn,1.6f) }
        if(chefs[0].carry<0) signal("The rat stole an ingredient!",70)
    }

    internal fun forceEvent(kind:Int) { if(event==EV_NONE) startEvent(kind) }
    internal fun forceMommyAt(x:Float,z:Float) { wake=0f;mRetreat=0f;mommy=KitchenMommy(x,z,0f,0,active=true) }
}

internal fun wrap(a:Float):Float {
    var v=a
    while(v>PI.toFloat()) v-=6.283185f
    while(v<-PI.toFloat()) v+=6.283185f
    return v
}

/** Fixed 60 Hz stepping with interpolation between the last two ticks (same pattern as the physics kit). */
internal class KitchenSession {
    var world=KitchenWorld();private set
    private var accumulator=0.0
    var current=world.snapshot();private set
    private var previous:KitchenFrame?=null
    /** The local player's index in the snapshot (0 solo/host, 1..3 as a guest). */
    var me=0

    fun advance(seconds:Double,input:KitchenInput):KitchenFrame=advance(seconds,listOf(input))
    fun advance(seconds:Double,inputs:List<KitchenInput>):KitchenFrame {
        // One input snapshot is held for every tick crossed this frame; the input counters are
        // edge-triggered inside KitchenWorld so holding the action counter never repeats an action.
        accumulator+=seconds.coerceIn(0.0,.25)*60
        while(accumulator>=1.0) {
            previous=current
            world.step(inputs)
            current=world.snapshot(me)
            accumulator-=1.0
        }
        return current.between(previous,accumulator.toFloat())
    }

    fun reset(players:Int=1) {
        world=KitchenWorld(players)
        accumulator=0.0
        previous=null
        current=world.snapshot(me)
    }
}
