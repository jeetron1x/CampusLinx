package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.archive.Mission.*
import org.junit.Assert.*
import org.junit.Test

class ActionModesTest {
    @Test fun manualBoltTravelsThenHitsAndStaggers() {
        var w=Work(FORT).spawnWave()
        val lane=w.world.siege!!.lanes.indexOfFirst { it.hp>0 }
        w=w.launch(0,lane)
        repeat(12) { w=w.simulate(.02f) }
        val s=w.world.siege!!
        assertEquals(4,s.lanes[lane].hp)
        assertTrue(s.shots[0].z>GATE)
        assertSame(w,w.launch(0,lane))
        assertTrue(w.launch(1,lane).world.siege!!.shots[1].reload>0)
        repeat(10) { w=w.simulate(.02f) }
        val hit=w.world.siege!!.lanes[lane]
        assertEquals(2,hit.hp)
        assertTrue(hit.speed<0)
        assertTrue(hit.hit>0)
    }
    @Test fun noAFKVictoryEvenWithFullUpgrades() {
        var w=Work(FORT,world=World(towers=listOf(2,2,2))).spawnWave()
        repeat(4200) { if(w.fault && !w.done) w=w.simulate(1f/60) }
        assertFalse(w.done)
        assertFalse(w.fault)
        assertEquals(listOf(2,2,2),w.world.towers)
    }
    @Test fun movementBurstDoesNotCrossSolidGeometryOrRepeatOnHold() {
        for(m in listOf(STAGE,FLOOR7)) {
            val game=Archive(m)
            val control=mapOf(0 to Input(pass=1))
            repeat(4) { game.update(.1f,control) }
            val p=game.snapshot().players.first()
            assertTrue(p.pos.z in 3.4f..4.1f)
            assertTrue(p.ability>1f)
            repeat(18) { game.update(.1f,control) }
            assertTrue(game.snapshot().players.first().pos.z<4.4f)
            repeat(4) { game.update(.1f,mapOf(0 to Input(pass=2,yaw=3.14159f))) }
            assertTrue(game.snapshot().players.first().pos.z<1.7f)
            repeat(19) { game.update(.1f,emptyMap()) }
            repeat(4) { game.update(.1f,mapOf(0 to Input(pass=3,yaw=3.14159f))) }
            assertTrue(game.snapshot().players.first().pos.z>=.32f)
        }
    }
    @Test fun ropeSavesProgressAndCutsItsBeam() {
        val w=Work(STAGE,progress=1)
        val e=Explorer(0,Pos(0f,curtainBar(1)),exposure=.95f)
        assertFalse(w.barNear(Pos(0f,curtainBar(0)),.1f))
        val evade=w.traverse(e.copy(grace=.2f),e,false,.05f).second
        assertTrue(evade.exposure<e.exposure)
        val (caught,safe)=w.traverse(e,e,false,.05f)
        assertEquals(1,caught.progress)
        assertTrue(safe.pos.z>8f && safe.grace>0)
        assertFalse(w.floor.solids(true).any { it.touches(safe.pos,.33f) })
    }
    @Test fun shockwaveHitsOnlyAtItsVisibleEdge() {
        val w=Work(FLOOR7,progress=3,timer=2.1f)
        val e=Explorer(0,guardian+Pos(w.shockRadius,0f))
        assertTrue(w.traverse(e,e,false,.02f).second.pos.x>e.pos.x)
        assertEquals(e,w.copy(timer=1.79f).traverse(e,e,false,.02f).second)
        assertEquals(e.pos,w.traverse(e.copy(grace=.12f),e,false,.02f).second.pos)
    }
    @Test fun bothRopesRequireCrossingAndCanBePulledFromTheMarkedApproach() {
        for(i in 0..1) {
            val w=Work(STAGE)
            val station=w.floor.stations[i]
            val blocked=Explorer(0,Pos(station.x,curtainBar(i)-.02f))
            assertNull(w.command(blocked))
            val e=blocked.copy(pos=station.front)
            assertEquals("Pull rope",w.command(e))
            assertTrue(w.use(e,true,1).marked(i))
        }
    }
    @Test fun rampartStopsMovementInTheGapsBetweenTurrets() {
        for(x in listOf(-5.6f,-2f,2f,5.6f)) {
            val end=Stacks.shift(Pos(x,5f),Pos(0f,6f),true,room=FORT.arena().solids(true))
            assertTrue(end.z in 6f..6.75f)
        }
    }
    @Test fun simultaneousFriendlyFireCannotTransferDamageToOtherLanes() {
        var w=Work(FORT,sequence=3).spawnWave()
        val occupied=w.world.siege!!.lanes.indices.filter { w.world.siege!!.lanes[it].hp>0 }
        val other=occupied.last()
        repeat(4) { w=w.launch(it,occupied.first()) }
        repeat(30) { w=w.simulate(1f/60) }
        assertEquals(0,w.world.siege!!.lanes[occupied.first()].hp)
        assertEquals(7,w.world.siege!!.lanes[other].hp)
        assertTrue(w.world.siege!!.shots.all { it.lane<0 })
    }
    @Test fun lateJumpIsForgivenOnlyNearTheEdge() {
        val w=Work(ORBIT)
        val e=Explorer(0,Pos(0f,3.12f),altitude=-.025f,vertical=-.7f)
        assertTrue(w.traverse(e,e,true,.016f).second.vertical>0f)
        assertFalse(e.copy(vertical=-1.25f).canJump())
        assertFalse(e.copy(altitude=1.8f,vertical=0f).canJump())
    }
}
