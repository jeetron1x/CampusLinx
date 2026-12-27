package com.campuslinx.unofficial.kitchen

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

// Kitchen Chaos step 1: camera-independent feel checks. Everything here drives the same
// KitchenWorld.step() the phone runs, at the fixed 60 Hz tick.
class KitchenTest {
    private fun run(w:KitchenWorld,ticks:Int,input:KitchenInput) { repeat(ticks) { w.step(input) } }

    @Test fun fullSpeedInAboutATenthAndStopsWithAlmostNoSlide() {
        val w=KitchenWorld()
        val startZ=w.chef.z
        val north=KitchenInput(z=-1f)
        // 6 ticks = 0.1 s: full walking speed.
        run(w,6,north)
        assertEquals(MAX_SPEED,w.chef.speed,.001f)
        val atSpeedZ=w.chef.z
        assertTrue("moved north",atSpeedZ<startZ)
        // Let go: stopped within 3 ticks, and the slide after letting go is a few centimetres.
        run(w,3,KitchenInput())
        assertEquals(0f,w.chef.speed,0f)
        val slide=atSpeedZ-w.chef.z
        assertTrue("slide was $slide",slide in .05f.. .12f)
        val restZ=w.chef.z
        run(w,30,KitchenInput())
        assertEquals(restZ,w.chef.z,0f)
        // Half stick is slower but still smooth.
        run(w,10,KitchenInput(z=-.5f))
        assertEquals(MAX_SPEED*.5f,w.chef.speed,.01f)
    }

    @Test fun turnTakesAboutATenthAndNeverSnaps() {
        val w=KitchenWorld()
        w.chef.yaw=PI.toFloat()                       // facing north
        val east=KitchenInput(x=1f)
        w.step(east)
        val afterOne=abs(wrap(atan2(1f,0f)-w.chef.yaw))
        assertTrue("first tick already turned $afterOne",afterOne>.9f)
        run(w,5,east)                                  // 0.1 s total
        val error=abs(wrap(atan2(1f,0f)-w.chef.yaw))
        assertTrue("error after 0.1 s was $error",error<.20f)
        assertTrue("turned too far",error>0f)
        run(w,6,east)                                  // 0.2 s total
        assertTrue(abs(wrap(atan2(1f,0f)-w.chef.yaw))<.06f)
        // Reversing direction is smooth too: no instant flip.
        w.step(KitchenInput(x=-1f))
        assertTrue(abs(wrap(atan2(-1f,0f)-w.chef.yaw))>1.0f)
    }

    @Test fun legCycleIsDrivenByDistanceNotTime() {
        val w=KitchenWorld()
        val north=KitchenInput(z=-1f)
        run(w,60,north)
        val d=w.chef.distance
        assertTrue(d>4f)
        // One full cycle per STRIDE_LENGTH metres travelled.
        assertEquals(d/STRIDE_LENGTH*2f*PI.toFloat(),w.chef.legPhase,.02f)
        // Standing still: the clock runs, the legs do not (after the short stop slide).
        run(w,8,KitchenInput())
        val rest=w.chef.distance
        val restPhase=w.chef.legPhase
        assertTrue("stopped",w.chef.speed==0f && rest-d<.12f)
        run(w,90,KitchenInput())
        assertEquals(rest,w.chef.distance,0f)
        assertEquals(restPhase,w.chef.legPhase,0f)
        assertEquals(rest/STRIDE_LENGTH*2f*PI.toFloat(),w.chef.legPhase,.02f)
        // Idle breathing keeps going while standing still.
        val b1=w.chef.breath
        run(w,10,KitchenInput())
        assertNotEquals(b1,w.chef.breath)
    }

    @Test fun pickUpArcsIntoHandsAndDropSquashesAndSettles() {
        val w=KitchenWorld()
        // Stand just south of crate 0, facing it (north).
        w.chef.x=-1.20f;w.chef.z=1.45f;w.chef.yaw=PI.toFloat()
        assertEquals(0,w.target())
        val action=KitchenInput(action=1)
        w.step(action)
        val item=w.items[0]
        assertEquals(LIFT,item.state)
        var peak=0f
        var ticks=0
        while(w.chef.carry<0 && ticks<40) {
            w.step(action);ticks++
            peak=max(peak,item.y)
        }
        assertEquals(0,w.chef.carry)
        assertEquals(HELD,item.state)
        assertTrue("lift took about LIFT_TIME, was ${ticks+1} ticks",(ticks+1) in 13..15)
        // The crate arcs up past its resting height in the hands, then settles down into them.
        assertTrue("arc over the hands: $peak",peak>HAND_HEIGHT+.05f && peak<HAND_HEIGHT+.35f)
        assertEquals(HAND_HEIGHT,item.y,.03f)
        // Held in front of the chef, and the same crate is the highlighted one.
        assertEquals(w.chef.x,item.x,.06f)
        assertTrue(item.z<w.chef.z-.3f)
        assertEquals(0,w.target())
        val held=w.snapshot()
        assertEquals("Drop",held.action)
        assertTrue(held.carrying)
        // Squash after landing in the hands has settled by now (a few ticks later).
        run(w,20,action)
        assertEquals(0f,item.squash,0f)
        // Drop: arcs down in front and lands with a squash.
        w.step(KitchenInput(action=2))
        assertEquals(LOWER,item.state)
        assertTrue(w.chef.carry<0)
        var landTick=0
        while(item.state==LOWER && landTick<30) { w.step(KitchenInput(action=2));landTick++ }
        assertEquals(FLOOR,item.state)
        assertEquals(0f,item.y,0f)
        assertTrue("drop took about LOWER_TIME, was $landTick ticks",landTick in 11..14)
        assertTrue("landed with squash",item.squash>.6f)
        // Landed in front of the chef (north of it), not on top of it.
        assertEquals(w.chef.x,item.x,.01f)
        assertEquals(w.chef.z-DROP_REACH,item.z,.02f)
        // Squash fades out over SQUASH_TIME.
        run(w,16,KitchenInput(action=2))
        assertEquals(0f,item.squash,0f)
        // Highlighted again and the button reads Pick up.
        assertEquals(0,w.target())
        assertEquals("Pick up",w.snapshot().action)
        // The other crates never moved.
        assertEquals(1.00f,w.items[1].x,.001f);assertEquals(-1.65f,w.items[1].z,.001f)
        assertEquals(FLOOR,w.items[1].state)
        // Picking up is not possible while a crate is still travelling.
        w.step(KitchenInput(action=3))
        assertEquals(LIFT,item.state)
        w.step(KitchenInput(action=4))
        assertEquals("second press during the lift is ignored",LIFT,item.state)
    }

    @Test fun highlightUsesReachAndActionOnNothingDoesNothing() {
        val w=KitchenWorld()
        // Spawn point: nothing in reach.
        assertEquals(-1,w.target())
        // One idle tick first: the second opening ticket is announced on tick 1, so it does not count as
        // a reaction to the button press.
        w.step(KitchenInput())
        val before=w.snapshot()
        w.step(KitchenInput(action=1))
        assertEquals(before.events,w.snapshot().events)
        assertEquals(FLOOR,w.items[0].state)
        assertEquals("Pick up",w.snapshot().action)
        // Two crates in reach, one to each side: the one the chef faces wins the highlight.
        w.items[0].x=-.6f;w.items[0].z=0f
        w.items[1].x=.6f;w.items[1].z=0f
        w.chef.x=0f;w.chef.z=0f
        w.chef.yaw=atan2(1f,0f)
        assertEquals(1,w.target())
        w.chef.yaw=atan2(-1f,0f)
        assertEquals(0,w.target())
        // Barely in reach is still pickable, a step further is not.
        w.items[0].x=-5f;w.items[0].z=3f
        w.items[1].x=1.12f
        w.chef.yaw=atan2(1f,0f)
        assertEquals(1,w.target())
        w.items[1].x=1.20f
        assertEquals(-1,w.target())
    }

    @Test fun dashBurstsLeansAndRecharges() {
        val w=KitchenWorld()
        val north=KitchenInput(z=-1f)
        run(w,10,north)
        val cruise=w.chef.speed
        val dash=KitchenInput(z=-1f,dash=1)
        w.step(dash)
        assertTrue("burst speed ${w.chef.speed}",w.chef.speed>cruise+3f)
        assertTrue(w.chef.lean>.85f)
        assertEquals("Dash",w.snapshot().note)
        // The burst fades over DASH_TIME: a few ticks later it is still faster than walking and
        // leaning, and after the full window the chef is back to cruising and upright.
        run(w,4,dash)
        assertTrue(w.chef.speed>MAX_SPEED+.5f)
        assertTrue(w.chef.lean in .3f.. .85f)
        run(w,(DASH_TIME*60f).toInt()-4,dash)
        assertEquals(MAX_SPEED,w.chef.speed,.03f)
        assertEquals(0f,w.chef.lean,0f)
        assertEquals(0f,w.chef.dash,0f)
        // Pressing again during the cooldown does nothing.
        val events=w.snapshot().events
        w.step(KitchenInput(z=-1f,dash=2))
        assertEquals(events,w.snapshot().events)
        assertTrue(w.chef.speed<MAX_SPEED+.1f)
        // After the cooldown a dash from standing still goes the way the chef faces.
        run(w,70,KitchenInput())
        assertEquals(0f,w.chef.dashCool,0f)
        val yaw=w.chef.yaw
        val z0=w.chef.z
        w.step(KitchenInput(dash=3))
        assertTrue(w.chef.speed>9f)
        assertEquals(yaw,w.chef.yaw,.05f)
        assertEquals(events+1,w.snapshot().events)
        // Over the full burst the chef covers about 1.5 m: far more than the ~1 m walking would.
        run(w,(DASH_TIME*60f).toInt(),KitchenInput())
        val burst=z0-w.chef.z
        assertTrue("dash distance $burst",burst>1.45f)
    }

    @Test fun collisionStumblesOnceAndNeverLeavesTheRoom() {
        val w=KitchenWorld()
        val north=KitchenInput(z=-1f)
        val limit=ROOM_HALF_D-CHEF_RADIUS
        var stumbles=0
        var lastEvents=w.snapshot().events
        repeat(240) {
            w.step(north)
            val f=w.snapshot()
            if(f.events!=lastEvents) { lastEvents=f.events;if(f.note=="Stumble") stumbles++ }
            assertTrue(w.chef.z>=-limit-.0001f && w.chef.z<=limit+.0001f)
            assertTrue(w.chef.x>=-ROOM_HALF_W+CHEF_RADIUS-.0001f && w.chef.x<=ROOM_HALF_W-CHEF_RADIUS+.0001f)
        }
        // Pushing into the wall must not bonk over and over.
        assertEquals(1,stumbles)
        assertEquals(-limit,w.chef.z,.001f)
        // When the stumble ends the chef is upright again.
        run(w,30,KitchenInput())
        assertEquals(0f,w.chef.stumble,0f)
        // A sideways walk along the wall moves again (not stuck).
        val x0=w.chef.x
        run(w,20,KitchenInput(x=-1f))
        assertTrue(w.chef.x<x0-.8f)
        // Walking into a counter stumbles as well and keeps the chef outside it.
        val w2=KitchenWorld()
        w2.chef.x=-1.0f;w2.chef.z=1.5f;w2.chef.yaw=atan2(1f,0f)
        var hit=false
        repeat(90) {
            w2.step(KitchenInput(x=1f))
            val b=KITCHEN_BLOCKS[1]
            val cx=w2.chef.x.coerceIn(b.x0,b.x1);val cz=w2.chef.z.coerceIn(b.z0,b.z1)
            assertTrue(hypot(w2.chef.x-cx,w2.chef.z-cz)>=CHEF_RADIUS-.001f)
            if(w2.snapshot().note=="Stumble") hit=true
        }
        assertTrue(hit)
        assertEquals(KITCHEN_BLOCKS[1].x0-CHEF_RADIUS,w2.chef.x,.01f)
    }

    @Test fun dropNeverLandsInsideWallsCountersOrOtherCrates() {
        val w=KitchenWorld()
        // Walk up to crate 1 (1.00, -1.65), pick it up, then stand pinned against the far wall
        // facing it and drop: the landing spot is pulled back inside the room.
        w.chef.x=1.0f;w.chef.z=-.55f;w.chef.yaw=PI.toFloat()
        assertEquals(1,w.target())
        w.step(KitchenInput(action=1))
        run(w,16,KitchenInput(action=1))
        assertEquals(1,w.chef.carry)
        w.chef.x=1.0f;w.chef.z=-(ROOM_HALF_D-CHEF_RADIUS);w.chef.yaw=PI.toFloat()
        w.step(KitchenInput(action=2))
        var guard=0
        while(w.items[1].state==LOWER && guard<30) { w.step(KitchenInput(action=2));guard++ }
        val it=w.items[1]
        assertEquals(FLOOR,it.state)
        assertEquals(-(ROOM_HALF_D-it.size*.5f),it.z,.001f)
        assertTrue(abs(it.x)<=ROOM_HALF_W-it.size*.5f+.001f)
        for(b in KITCHEN_BLOCKS)
            assertFalse(it.x>b.x0-it.size*.5f && it.x<b.x1+it.size*.5f && it.z>b.z0-it.size*.5f && it.z<b.z1+it.size*.5f)
        for(o in w.items) if(o.id!=it.id && o.state==FLOOR)
            assertTrue(abs(o.x-it.x)>=it.size*.5f+o.size*.5f-.001f || abs(o.z-it.z)>=it.size*.5f+o.size*.5f-.001f)
        // Dropping straight onto where another crate sits lands beside it, never inside it.
        val w2=KitchenWorld()
        w2.chef.x=1.0f;w2.chef.z=-.55f;w2.chef.yaw=PI.toFloat()
        assertEquals(1,w2.target())
        w2.step(KitchenInput(action=1));run(w2,16,KitchenInput(action=1))
        assertEquals(1,w2.chef.carry)
        // One DROP_REACH south of crate 0 (-1.20, .55), facing north: the drop spot is crate 0's.
        w2.chef.x=-1.20f;w2.chef.z=.55f+DROP_REACH;w2.chef.yaw=PI.toFloat()
        w2.step(KitchenInput(action=2))
        var g=0
        while(w2.items[1].state==LOWER && g<30) { w2.step(KitchenInput(action=2));g++ }
        val a=w2.items[0];val b=w2.items[1]
        assertEquals(FLOOR,b.state)
        // It lands on one side of crate 0 (whichever axis is nearer), exactly touching, not inside.
        val gap=a.size*.5f+b.size*.5f+.03f
        val dx=abs(b.x-a.x);val dz=abs(b.z-a.z)
        assertTrue("dx=$dx dz=$dz",max(dx,dz) in gap-.01f..gap+.01f)
        assertTrue("dx=$dx dz=$dz",min(dx,dz)<.01f)
    }

    @Test fun fixedStepAndInterpolationAreIndependentOfDrawRate() {
        val slow=KitchenSession();val fast=KitchenSession()
        val north=KitchenInput(z=-1f)
        repeat(220) { slow.advance(1.0/30,north) }
        repeat(880) { fast.advance(1.0/120,north) }
        assertEquals(fast.current,slow.current)
        // A frame that ends half a tick into the next step returns the blend of the two ticks.
        val s=KitchenSession()
        repeat(40) { s.advance(1.0/60,north) }
        val before=s.current.chef.z                       // tick 40
        val half=s.advance(1.5/60,north)                  // one tick runs (41), half a tick is left over
        val stepped=s.world.chef.z                        // tick 41
        assertTrue(stepped<before)
        assertEquals((before+stepped)*.5f,half.chef.z,.001f)
        // Reset puts the room, the chef and every crate back to the start.
        val fresh=KitchenWorld()
        s.reset()
        assertEquals(0,s.current.tick)
        assertEquals(fresh.chef.z,s.current.chef.z,0f)
        assertEquals(fresh.snapshot().items,s.current.items)
    }
}
