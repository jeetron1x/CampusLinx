package com.campuslinx.unofficial.physics

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class LabTest {
    @Test fun fullReplayUsesOnlyLiveInputs() {
        val session=LabSession(true)
        val notes=mutableSetOf<String>()
        var opened=0f;var fragments=0;var swing=0f
        repeat(1200) {
            session.advance(1.0/60,emptyList())
            val f=session.current
            notes+=f.note
            opened=max(opened,session.world.door.angle)
            swing=max(swing,abs(f.lamp))
            fragments=max(fragments,f.things.count { it.kind==Kind.CHIP && it.alive })
            for(b in f.things.filter { it.alive && it.mass>0 }) {
                assertTrue(b.y>=0)
                assertTrue(abs(b.x)+b.w<=HALF_W+.001f && abs(b.z)+b.d<=HALF_D+.001f)
            }
        }
        assertEquals(.9f,session.world.bodies[4].y,.01f)
        assertFalse(session.world.bodies[7].alive)
        assertTrue(session.world.drawerOpen)
        assertTrue(opened>1.4f && swing>.48f && fragments>=10)
        assertTrue(notes.containsAll(listOf("Dropped","Thrown","Crate broken","Door opening","Door closing","Knockdown")))
        assertEquals(0f,session.current.things[0].stun,0f)
    }
    @Test fun fixedStepAndInterpolationAreIndependentOfDrawRate() {
        val slow=LabSession(true)
        val fast=LabSession(true)
        repeat(220) { slow.advance(1.0/30,emptyList()) }
        repeat(880) { fast.advance(1.0/120,emptyList()) }
        assertEquals(fast.current,slow.current)
        val session=LabSession()
        val command=listOf(Touch(1f))
        val before=session.current.things.first().x
        val half=session.advance(1.5/60,command)
        val after=session.current.things.first().x
        assertTrue(after>before)
        assertEquals((before+after)*.5f,half.things[0].x,.0001f)
    }
    @Test fun heavyNeedsTwoAndDropsOnDisconnect() {
        val world=PhysicsWorld()
        val a=world.bodies.first();a.x=3.76f;a.z=-2.08f
        val case=world.bodies[8]
        val lift=Touch(use=1)
        world.step(listOf(lift))
        assertEquals(0,case.grip)
        world.present(1,true)
        world.step(listOf(lift,lift))
        assertEquals(3,case.grip)
        repeat(25) { world.step(List(2){ lift.copy(z=1f) }) }
        assertTrue(case.y>.5f && a.vz in 1.8f..2.2f)
        world.present(1,false)
        repeat(45) {world.step(listOf(lift))}
        assertEquals(0,case.grip)
        assertEquals(0f,case.y,.002f)
    }
    @Test fun wallsStopFastThrowsAndNoCatchingThroughDoor() {
        val world=PhysicsWorld()
        world.bodies[0].apply { x=1f;z=-.66f }
        val box=world.bodies[4].apply { x=1f;z=.74f }
        assertEquals(Kind.DOOR,world.bodies[world.target(0)].kind)
        world.bodies[0].x=-5f
        box.apply { x=-.68f;z=-1.9f;vz=12f;y=.4f }
        repeat(40) {
            world.step(emptyList())
            assertTrue(box.z<-.54f)
        }
        assertTrue(box.vz<0)
    }
    @Test fun pushingSettlesAndGravityBounces() {
        val w=PhysicsWorld()
        val b=w.bodies[4]
        val start=b.z
        repeat(12){ w.step(listOf(Touch(z=1f))) }
        assertTrue(b.z>start)
        repeat(120){ w.step(emptyList()) }
        assertTrue(abs(b.vz)<.01f)
        b.x=-6f;b.y=2f
        var bounced=false
        repeat(180) { w.step(emptyList());if(b.vy>.3f) bounced=true }
        assertTrue(bounced);assertEquals(0f,b.y,.001f)
    }
    @Test fun threeGuestsReceiveAuthoritativeObjects() {
        fun await(ok:()->Boolean) {
            val end=System.nanoTime()+4_000_000_000L
            while(!ok()) { if(System.nanoTime()>end) fail("Room timeout");Thread.sleep(12) }
        }
        LabLink(testing=true).use { h ->
            h.start();await { h.invite.isNotEmpty() }
            val guests=List(3) { LabLink(h.invite,true).also { it.start() } }
            try {
                val w=PhysicsWorld()
                await { guests.all { it.me>0 } }
                assertEquals(setOf(1,2,3),guests.map { it.me }.toSet())
                val second=guests.single { it.me==1 }
                second.command=Touch(use=1)
                await { h.controls(w,Touch())[1].use==1 }
                w.bodies[0].apply { x=3.76f;z=-2.08f }
                repeat(18){w.step(h.controls(w,Touch(use=1)))}
                val snapshot=w.snapshot()
                assertEquals(3,snapshot.things[8].grip)
                h.frame=snapshot
                await { guests.all { it.frame==snapshot } }
                second.close();await { h.controls(w,Touch());!w.bodies[1].alive }
                assertEquals(0,w.bodies[8].grip)
            } finally { guests.forEach { it.close() } }
        }
    }
}
