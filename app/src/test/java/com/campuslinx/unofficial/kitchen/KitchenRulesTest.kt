package com.campuslinx.unofficial.kitchen

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

// Kitchen Chaos rules: chop -> cook -> serve chain, wrong-action refusals, burning, orders, round
// clock, events and Mommy Long Legs. Same fixed 60 Hz KitchenWorld the phone runs.
class KitchenRulesTest {
    private var press=0
    private var dashPress=0
    private fun tick(w:KitchenWorld,n:Int=1) { repeat(n) { w.step(KitchenInput(action=press,dash=dashPress)) } }
    private fun press(w:KitchenWorld) { press++; w.step(KitchenInput(action=press,dash=dashPress)) }

    /** Lift whatever chef 0 is aiming at and wait for it to settle in the hands. */
    private fun lift(w:KitchenWorld,expect:Int) {
        assertEquals(expect,w.target());press(w);tick(w,16)
        assertEquals(expect,w.chef.carry)
    }
    private fun waitFloor(w:KitchenWorld,id:Int) {
        var g=0;while(w.items[id].state==LOWER && g<40) { tick(w);g++ }
        assertEquals(FLOOR,w.items[id].state)
    }

    @Test fun chopCookAndServeCompletesTheTicket() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        assertEquals(1,w.orders.size);assertEquals(0,w.orders[0].kind)   // first ticket is always Berry Pie
        // Pad 0 -> hands.
        w.chef.x=-1.20f;w.chef.z=1.45f;w.chef.yaw=PI.toFloat()
        assertEquals("Pick up",w.action())
        lift(w,0)
        // Drop it on the cutting board from the south side; it lands on the board top and offers CHOP.
        w.chef.x=-3.45f;w.chef.z=-.35f;w.chef.yaw=PI.toFloat()
        assertEquals("Drop",w.action());press(w);waitFloor(w,0)
        val it=w.items[0]
        assertEquals(PREP,it.onStation);assertEquals(1.0f,it.y,.001f);assertEquals(RAW,it.stage)
        assertTrue(it.z in -1.70f..-.80f)
        assertEquals(0,w.target());assertEquals("Chop",w.action());assertEquals(PREP,w.targetStation())
        // Three chops: the first two are partial, the third turns it into a chopped ingredient.
        press(w);assertEquals(1,it.chop);assertEquals(RAW,it.stage);assertEquals("Chop 1/3",w.snapshot().note)
        press(w);assertEquals(2,it.chop);assertEquals(RAW,it.stage)
        press(w);assertEquals(CHOPPED,it.stage);assertEquals(0,it.chop);assertTrue(w.snapshot().note.startsWith("Chopped"))
        assertEquals("Pick up",w.action())
        // Carry it to the stove and drop it there: raw-on-stove is refused, chopped starts cooking.
        lift(w,0)
        w.chef.x=1.39f;w.chef.z=1.50f;w.chef.yaw=(PI/2).toFloat()
        press(w);waitFloor(w,0)
        assertEquals(STOVE,it.onStation);assertEquals(COOKING,it.stage);assertEquals(1.0f,it.y,.001f)
        // While it cooks the stove item cannot be picked up.
        assertEquals(-1,w.target())
        tick(w,(COOK_TIME*60).toInt()-40)
        assertEquals(COOKING,it.stage)
        assertEquals(-1,w.target())
        tick(w,42)
        assertEquals(COOKED,it.stage)
        assertEquals(0,w.target());assertEquals("Pick up",w.action())
        // Carry the dish to the serving hatch: the button turns into SERVE and completes the ticket.
        lift(w,0)
        w.chef.x=2.30f;w.chef.z=-2.94f;w.chef.yaw=PI.toFloat()
        assertEquals("Serve",w.action());assertEquals(HATCH,w.targetStation())
        val before=w.score
        press(w)
        assertEquals(1,w.served);assertEquals(GONE,it.state);assertEquals(-1,w.chef.carry)
        assertTrue("score ${w.score}",w.score in before+125..before+225)
        assertEquals(1,w.combo)
        assertTrue(w.orders.none { o->o.id==0 })
        // The empty pad restocks a new raw ingredient in a spare slot.
        tick(w,(RESPAWN_TIME*60).toInt()+30)
        assertTrue(w.items.any { i->i.pad==0 && i.state==FLOOR && i.stage==RAW && i.kind==0 })
        assertTrue(w.served==1)
    }

    @Test fun wrongDropsAreRefusedWithAShakeAndNoLoss() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        w.chef.x=-1.20f;w.chef.z=1.45f;w.chef.yaw=PI.toFloat()
        lift(w,0)
        val it=w.items[0]
        // Raw ingredient at the stove: refused, stays in the hands, item shakes.
        w.chef.x=2.85f;w.chef.z=2.34f;w.chef.yaw=PI.toFloat()
        press(w)
        assertEquals(HELD,it.state);assertEquals(0,w.chef.carry)
        assertEquals("Chop it first!",w.snapshot().note);assertTrue(w.chef.deny>0f);assertTrue(it.shake>0f)
        // Raw at the hatch is just a Drop, not a Serve.
        w.chef.x=2.30f;w.chef.z=-2.94f;w.chef.yaw=PI.toFloat()
        assertEquals("Drop",w.action())
        assertEquals(HELD,it.state)
        // A cooked dish nobody ordered is refused at the hatch: it stays in the hands and shakes.
        val w2=KitchenWorld(1)
        w2.chef.x=-1.20f;w2.chef.z=1.45f;w2.chef.yaw=PI.toFloat()
        lift(w2,0)
        val it2=w2.items[0];it2.stage=COOKED
        w2.orders.clear()
        w2.chef.x=2.30f;w2.chef.z=-2.94f;w2.chef.yaw=PI.toFloat()
        assertEquals("Serve",w2.action())
        press(w2)
        assertEquals("Nobody ordered Berry Pie!",w2.snapshot().note)
        assertEquals(HELD,it2.state);assertEquals(0,w2.chef.carry);assertEquals(0,w2.served)
        assertTrue(w2.chef.deny>0f);assertTrue(it2.shake>0f)
    }

    @Test fun stoveBurnsFoodLeftTooLong() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        val it=w.items[1]
        it.x=2.5f;it.z=1.5f;it.y=1.0f;it.onStation=STOVE;it.stage=COOKING;it.pad=-1
        tick(w,(COOK_TIME*60).toInt()+3)
        assertEquals(COOKED,it.stage)
        assertTrue(w.snapshot().note.startsWith("Dish ready"))
        tick(w,(BURN_TIME*60).toInt()+3)
        assertEquals(BURNT,it.stage)
        assertTrue(w.snapshot().note.startsWith("Burnt"))
        // A burnt dish can still be cleared from the stove...
        w.chef.x=2.85f;w.chef.z=2.34f;w.chef.yaw=PI.toFloat()
        assertEquals(1,w.target());assertEquals("Pick up",w.action())
        // ...but it cannot be served.
        lift(w,1)
        it.stage=BURNT
        w.chef.x=2.30f;w.chef.z=-2.94f;w.chef.yaw=PI.toFloat()
        assertEquals("Drop",w.action())
    }

    @Test fun ticketsRunOnPatienceAndMoreChefsBringMoreOrders() {
        press=0;dashPress=0
        val solo=KitchenWorld(1)
        tick(solo,(ORDER_PATIENCE*60).toInt()+5)
        assertTrue("first ticket should have expired",solo.orders.none { it.id==0 })
        tick(solo,1)
        assertTrue(solo.orders.isNotEmpty())
        assertTrue(solo.orders.all { it.left in -1f..ORDER_PATIENCE && it.patience==ORDER_PATIENCE })
        assertTrue("patience is ticking down",solo.orders.any { it.left<ORDER_PATIENCE })
        // Over one minute of idling, four chefs get noticeably more tickets than one.
        val one=KitchenWorld(1);tick(one,3600)
        val four=KitchenWorld(4);tick(four,3600)
        val s1=one.snapshot().orderStamp;val s4=four.snapshot().orderStamp
        assertTrue("solo $s1 four $s4",s1>=5 && s4>=s1*13/10)
        assertTrue("tickets are capped",four.orders.size<=MAX_ORDERS)
        // Every ticket asks for a real dish, and the same dish is never asked for more than twice at once.
        assertTrue(four.orders.groupingBy { it.kind }.eachCount().values.all { it<=2 })
    }

    @Test fun roundEndsAfterThreeMinutesWithStars() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        assertFalse(w.over);assertEquals(ROUND_TIME,w.snapshot().timeLeft,0.01f)
        tick(w,(ROUND_TIME*60).toInt()+60)
        assertTrue(w.over)
        val f=w.snapshot()
        assertEquals(0f,f.timeLeft,0f);assertTrue(f.roundOver)
        assertEquals(0,f.served);assertEquals(0,f.stars)
        // Once over the clock stays frozen and the round cannot be extended by more ticks.
        val t=w.tick;tick(w,120)
        assertEquals(t+120,w.tick);assertEquals(0f,w.snapshot().timeLeft,0f)
    }

    @Test fun eventsArriveOneAtATimeAfterTheFirstMinute() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        tick(w,(EVENT_START*60).toInt()-30)
        assertEquals(EV_NONE,w.event)
        tick(w,40)
        assertEquals(EV_FIRE,w.event);assertTrue(w.snapshot().eventLeft>0f)
        // REPAIR shows up near the stove and three presses put the fire out.
        w.chef.x=2.85f;w.chef.z=2.34f;w.chef.yaw=PI.toFloat()
        assertEquals("Repair",w.action());assertEquals(3,w.targetStation())
        press(w);press(w)
        assertEquals(EV_FIRE,w.event)
        press(w)
        assertEquals(EV_NONE,w.event);assertEquals("Fire out!",w.snapshot().note)
        // Next event ~52 s later: the power cut dims the room for its duration, then restores.
        tick(w,(EV_BREAK*60).toInt()-20)
        assertEquals(EV_NONE,w.event)
        tick(w,30)
        assertEquals(EV_POWER,w.event)
        tick(w,40);assertTrue("power ${w.power}",w.power>.8f)
        tick(w,(POWER_TIME*60).toInt())
        assertEquals(EV_NONE,w.event)
        tick(w,180);assertEquals(0f,w.power,.02f)
        // Then the rat; never two events at once (only one event value exists at any tick).
        tick(w,39*60)
        assertEquals(EV_RAT,w.event);assertNotNull(w.rat)
        assertTrue(w.orders.size<=MAX_ORDERS)
    }

    @Test fun fireBurnsOutOnItsOwnAndRuinsThePot() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        val it=w.items[2]
        it.x=2.85f;it.z=1.5f;it.y=1.0f;it.onStation=STOVE;it.stage=COOKED;it.cook=COOK_TIME+1f;it.pad=-1
        w.forceEvent(EV_FIRE)
        assertEquals(EV_FIRE,w.event)
        // Keep the chef far away so the fire is not repaired.
        w.chef.x=-5.5f;w.chef.z=3.0f
        tick(w,(FIRE_TIME*60).toInt()+5)
        assertEquals(EV_NONE,w.event)
        assertEquals(BURNT,it.stage)
    }

    @Test fun ratStealsIngredientsUnlessScaredOffWithADash() {
        press=0;dashPress=0
        // Left alone, the rat grabs the nearest pad's ingredient and runs.
        val w=KitchenWorld(1)
        w.forceEvent(EV_RAT)
        assertNotNull(w.rat);assertEquals(EV_RAT,w.event)
        var g=0
        while(w.event==EV_RAT && g<600) { tick(w);g++ }
        assertEquals(EV_NONE,w.event);assertNull(w.rat)
        assertTrue("the rat should have taken something",w.items[2].state==GONE)
        tick(w,120)
        assertTrue("the robbed pad restocks",w.items.any { i->i.pad==2 && i.state==FLOOR })
        // Dashing into the rat scares it off before it takes anything.
        press=0;dashPress=0
        val w2=KitchenWorld(1)
        w2.forceEvent(EV_RAT)
        val r=w2.rat!!
        w2.chef.x=r.x-.5f;w2.chef.z=r.z;w2.chef.yaw=(PI/2).toFloat();w2.chef.dashCool=0f;w2.chef.stumble=0f
        dashPress++;w2.step(KitchenInput(dash=dashPress))
        assertEquals(EV_NONE,w2.event);assertNull(w2.rat)
        assertEquals("Rat scared off!",w2.snapshot().note)
        assertEquals(FLOOR,w2.items[2].state)
    }

    @Test fun mommyWakesAfterTwentySecondsHitsAndThenBacksOff() {
        press=0;dashPress=0
        val w=KitchenWorld(1)
        tick(w,(MOMMY_START*60).toInt()-10)
        assertFalse(w.snapshot().mommy.active)
        tick(w,30)
        assertTrue("Mommy should be awake at 20 s",w.snapshot().mommy.active)
        var hitAt=-1;var guard=0
        while(hitAt<0 && guard<16*60) {
            tick(w);guard++
            if(w.snapshot().note=="Mommy got you!") hitAt=w.tick
        }
        assertTrue("Mommy never reached a standing chef",hitAt>0)
        assertTrue(w.chef.stumble>0f || w.chef.stumbleCool>0f)
        assertEquals(0,w.combo)
        // After a hit she retreats: a moment later she is further away than when she landed it.
        val m0=w.snapshot().mommy
        val d0=hypot(m0.x-w.chef.x,m0.z-w.chef.z)
        tick(w,70)
        val m1=w.snapshot().mommy
        assertTrue("she should back off (was $d0, now ${hypot(m1.x-w.chef.x,m1.z-w.chef.z)})",
            hypot(m1.x-w.chef.x,m1.z-w.chef.z)>d0+.4f)
        // She never leaves the room or stands inside a counter.
        tick(w,600)
        val m=w.snapshot().mommy
        assertTrue(abs(m.x)<=ROOM_HALF_W && abs(m.z)<=ROOM_HALF_D)
        for(b in KITCHEN_BLOCKS) {
            val cx=m.x.coerceIn(b.x0,b.x1);val cz=m.z.coerceIn(b.z0,b.z1)
            assertTrue("Mommy inside a counter",hypot(m.x-cx,m.z-cz)>.30f)
        }
        // Getting caught while carrying knocks the ingredient out of the chef's hands.
        press=0;dashPress=0
        val w2=KitchenWorld(1)
        w2.chef.x=-1.20f;w2.chef.z=1.45f;w2.chef.yaw=PI.toFloat()
        kick(w2);tick(w2,16);assertEquals(0,w2.chef.carry)
        w2.forceMommyAt(w2.chef.x+.3f,w2.chef.z)
        tick(w2,1)
        assertEquals(-1,w2.chef.carry);assertEquals(LOWER,w2.items[0].state)
        assertEquals(0,w2.combo)
        assertTrue(w2.snapshot().note=="Mommy got you!")
    }
    private fun kick(w:KitchenWorld) { press++;w.step(KitchenInput(action=press,dash=dashPress)) }

    @Test fun fourChefsAreSimulatedIndependently() {
        press=0;dashPress=0
        val w=KitchenWorld(4)
        assertEquals(4,w.chefs.size)
        val x2=w.chefs[2].x
        val move=KitchenInput(z=-1f)
        repeat(40) { w.step(listOf(KitchenInput(),move,KitchenInput(),KitchenInput())) }
        assertTrue("chef 2 should have walked north",w.chefs[1].z<1.9f-.9f)
        assertEquals(0f,w.chef.speed,0f)
        assertEquals(x2,w.chefs[2].x,.05f)
        // Each chef has their own action button: chef 3 picks up pad 3 (at -5.15, 1.95).
        val w2=KitchenWorld(4)
        w2.chefs[3].x=-5.15f;w2.chefs[3].z=2.90f;w2.chefs[3].yaw=PI.toFloat()
        assertEquals(3,w2.target(3));assertEquals("Pick up",w2.action(3))
        val grab=KitchenInput(action=1)
        w2.step(listOf(KitchenInput(),KitchenInput(),KitchenInput(),grab))
        repeat(16) { w2.step(listOf(KitchenInput(),KitchenInput(),KitchenInput(),grab)) }
        assertEquals(3,w2.chefs[3].carry);assertEquals(-1,w2.chef.carry)
        assertTrue(w2.items[3].z<2.5f)          // in player 4's hands, walking up
        // Chef 2 is far away from it and still sees nothing to pick up.
        assertEquals(-1,w2.target(2))
        // A parked (disconnected) chef stops moving, drops what they hold and cannot act.
        w2.present(3,false)
        assertEquals(-1,w2.chefs[3].carry);assertEquals(LOWER,w2.items[3].state)
        val x=w2.chefs[1].x
        val east=KitchenInput(x=1f)
        // Chef 2 (slot 1) is parked: steering it east does nothing while disconnected.
        w2.present(1,false)
        repeat(30) { w2.step(listOf(KitchenInput(),east,KitchenInput(),KitchenInput())) }
        assertEquals(x,w2.chefs[1].x,0f)
        w2.present(1,true)
        repeat(20) { w2.step(listOf(KitchenInput(),east,KitchenInput(),KitchenInput())) }
        assertTrue(w2.chefs[1].x>x+.5f)
    }
}
