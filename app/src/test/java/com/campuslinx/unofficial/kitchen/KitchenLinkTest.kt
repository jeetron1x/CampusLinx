package com.campuslinx.unofficial.kitchen

import org.junit.Assert.*
import org.junit.Test

// Kitchen Chaos Wi-Fi co-op: one host plus three guests over a real loopback socket, so the
// handshake, input upload and snapshot download are exercised end to end on the desktop JVM.
// (This is simulated loopback only - real phones on Wi-Fi are not covered by unit tests.)
class KitchenLinkTest {
    private fun await(ok:()->Boolean) {
        val end=System.nanoTime()+6_000_000_000L
        while(!ok()) { if(System.nanoTime()>end) fail("Kitchen room timeout");Thread.sleep(12) }
    }

    @Test fun hostAndThreeGuestsShareInputsSnapshotsAndSlots() {
        KitchenLink(testing=true).use { host->
            host.start();await { host.invite.isNotEmpty() }
            val guests=List(3) { KitchenLink(host.invite,true).also { it.start() } }
            try {
                await { guests.all { it.me>0 } }
                assertEquals(setOf(1,2,3),guests.map { it.me }.toSet())
                assertEquals(3,host.guestCount)
                val w=KitchenWorld(4)
                val second=guests.single { it.me==1 }
                second.command=KitchenInput(x=1f,action=1)
                await {
                    val inputs=host.controls(w,KitchenInput())
                    inputs[1].action==1 && inputs[1].x==1f && w.chefs[1].active
                }
                // The host simulates with the guests' inputs: guest 1 walks east.
                val x0=w.chefs[1].x
                repeat(30) { w.step(host.controls(w,KitchenInput())) }
                assertTrue(w.chefs[1].x>x0+.6f)
                val snap=w.snapshot(0)
                host.frame=snap
                await { guests.all { g->g.frame?.tick==snap.tick } }
                // Every guest gets the whole kitchen, and guest 1 is told they are player 2.
                for(g in guests) {
                    val view=g.view(g.me)!!
                    assertEquals(g.me,view.me)
                    assertEquals(snap.score,view.score);assertEquals(snap.served,view.served)
                    assertEquals(snap.timeLeft,view.timeLeft,0f)
                    assertEquals(snap.action,view.action);assertEquals(snap.target,view.target)
                    assertEquals(snap.orders,view.orders);assertEquals(snap.mommy,view.mommy)
                    assertEquals(snap.items.size,view.items.size)
                    assertEquals(snap.items.map { it.id to it.stage },view.items.map { it.id to it.stage })
                    assertEquals(snap.chefs[1].x,view.chefs[1].x,0f)
                    assertEquals(snap.note,view.note)
                    assertEquals(snap.chefs[g.me].x,view.chef.x,0f)
                }
                // A guest leaving frees the slot; the host parks that chef and drops what they held.
                second.close()
                await { host.guestCount==2 }
                val inputs=host.controls(w,KitchenInput())
                assertFalse(w.chefs[1].active)
                assertEquals(KitchenInput(),inputs[1])
                w.step(inputs);host.frame=w.snapshot(0)
                val remaining=guests.filter { it.me!=second.me }
                await { remaining.all { it.frame?.tick==w.tick } }
                assertFalse(guests.single { it.me==3 }.frame!!.chefs[1].active)
                // A different game state (round over, event, rat) also survives the wire.
                val w2=KitchenWorld(4)
                w2.forceEvent(EV_POWER)
                repeat(40) { w2.step(listOf(KitchenInput(),KitchenInput(),KitchenInput(),KitchenInput())) }
                assertTrue(w2.power>0f)
                // Only one event at a time: wait for the power cut to pass before forcing the rat.
                var g=0
                while(w2.event!=EV_NONE && g<900) { w2.step(listOf(KitchenInput(),KitchenInput(),KitchenInput(),KitchenInput()));g++ }
                assertEquals(EV_NONE,w2.event)
                w2.forceEvent(EV_RAT)
                repeat(3) { w2.step(listOf(KitchenInput(),KitchenInput(),KitchenInput(),KitchenInput())) }
                val rich=w2.snapshot(0)
                host.frame=rich
                val third=guests.single { it.me==3 }
                await { third.frame?.tick==rich.tick }
                val view=third.view(3)!!
                assertEquals(EV_RAT,view.event);assertNotNull(view.rat)
                assertTrue(view.power>0f)
                val rr=rich.rat!!
                assertEquals(rr.x,view.rat!!.x,0f);assertEquals(rr.z,view.rat!!.z,0f)
            } finally { guests.forEach { runCatching { it.close() } } }
        }
    }

    @Test fun badInviteAndClosedRoomFailCleanly() {
        // Joining something that is not a kitchen room reports an error instead of hanging or crashing.
        val junk=KitchenLink("127.0.0.1:9/123456",true)
        junk.start()
        val end=System.nanoTime()+8_000_000_000L
        while(junk.error.isEmpty() && System.nanoTime()<end) Thread.sleep(20)
        assertEquals("Room lost or unavailable",junk.error)
        junk.close()
        // Invites must be a private LAN address, never an arbitrary host.
        val bad=KitchenLink("8.8.8.8:5000/123456",true);bad.start()
        val end2=System.nanoTime()+3_000_000_000L
        while(bad.error.isEmpty() && System.nanoTime()<end2) Thread.sleep(20)
        assertEquals("Room lost or unavailable",bad.error)
        bad.close()
    }
}
