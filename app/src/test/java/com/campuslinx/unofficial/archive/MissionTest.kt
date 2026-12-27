package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.adventure.Journal
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class MissionTest {
    private fun complete(mission:Mission) {
        val a=Archive(mission)
        var taps=0
        repeat(3600) {
            val scene=a.snapshot()
            val w=scene.work!!
            if(scene.won) {
                assertTrue(w.done)
                if(w.lab) assertTrue(scene.gate>=1 && scene.players.first().pos.z>15.5f)
                else assertEquals(4,w.progress)
                return
            }
            val e=scene.players.first()
            val open=scene.gate>=1
            val decoding=w.lab && w.progress==3 && w.sequence<3
            val goal=if(decoding) w.floor.stations[w.code[w.sequence]].front else w.goal(e)
            val dest=w.floor.next(e.pos,goal,open)-e.pos
            val canUse=scene.prompt(0)!=null && (!decoding || w.near(e,open)==w.code[w.sequence])
            if(canUse) taps++
            val move=if(canUse || (goal-e.pos).length()<.12f) Pos() else Pos(0f,1f)
            val s=a.update(.05f,mapOf(0 to Input(move,atan2(dest.x,dest.z),run=true,action=taps)))
            assertTrue(w.floor.solids(open).none { it.touches(s.players.first().pos,.33f) })
        }
        fail("Stuck: "+a.snapshot())
    }
    @Test fun labCanBeEscaped()=complete(Mission.BLACKOUT)
    @Test fun kitchenCanServeFourDishes()=complete(Mission.KITCHEN)
    private fun at(i:Int,id:Int=0)=Explorer(id,labFloor.stations[i].front)
    @Test fun twoRelaysRequireTwoDifferentOperatorsBeforeTimeout() {
        val start=Work(Mission.BLACKOUT,progress=3,sequence=3)
        val armed=start.use(at(7),false,2)
        assertEquals(5f,armed.timer,0f)
        assertNull(armed.prompt(at(8),false,2))
        assertEquals(4,armed.use(at(8,1),false,2).sequence)
        assertEquals(-1,armed.tick(5.1f).lever)
        assertEquals(-1,armed.leave(0).lever)
        assertEquals(12f,start.use(at(7),false,1).timer,0f)
    }
    @Test fun everyPuzzleCodeWorksAndIncorrectPressResets() {
        for(seed in codes.indices) {
            var w=Work(Mission.BLACKOUT,seed,progress=3)
            w=w.use(at(w.code[0]),false,1)
            assertEquals(0,w.use(at(w.code[0]),false,1).sequence)
            w=w.use(at(w.code[1]),false,1).use(at(w.code[2]),false,1)
            assertEquals(3,w.sequence)
        }
    }
    @Test fun transfersRequireReachAndLineOfSight() {
        val w=Work(Mission.BLACKOUT).carry(0,1)
        val a=Explorer(0,Pos(-3f,5.8f))
        val b=Explorer(1,Pos(-3f,7.4f))
        assertEquals(w,w.handoff(a,listOf(a,b),false))
        val transfer=w.handoff(a,listOf(a,b.copy(pos=Pos(-2f,5.8f))),false)
        assertEquals(listOf(0,1,0,0),transfer.hands)
        assertEquals(0,transfer.leave(1).hands.sum())
    }
    @Test fun anotherCookCanFinishOrBurnTheDish() {
        val stove=Explorer(0,kitchenFloor.stations[3].front)
        val w=Work(Mission.KITCHEN).carry(0,2).use(stove,false,2)
        assertNull(w.prompt(stove,false,2))
        assertEquals(3,w.tick(4f).use(stove.copy(id=1),false,2).hands[1])
        assertTrue(w.tick(9f).notice>0)
        assertEquals(0,w.tick(9f).progress)
    }
    @Test fun awardIsIdempotentForEachMission() {
        var j=Journal()
        for(m in Mission.entries) {
            j=j.missionClear(m)
            assertEquals(j,j.missionClear(m))
        }
        assertEquals(115*Mission.entries.size,j.xp)
        assertEquals(14*Mission.entries.size,j.dust)
    }
    @Test fun incorrectDiagnosisResetsReadingsAndLostCoreIsRecoverable() {
        for(seed in codes.indices) for(case in 0..1) {
            val w=Work(Mission.ECHO,seed,progress=15,sequence=case)
            val bad=(0..3).single { w.reading(it)!=w.reference+(it+1)*w.interval }
            val wrong=Explorer(0,w.drone((bad+1)%4))
            assertEquals(0,w.use(wrong,false,2).progress)
            val player=Explorer(0,w.drone(bad))
            val core=w.use(player,false,2)
            assertEquals(1,core.hands[0])
            assertEquals(w,core.leave(0))
            val ally=Explorer(1,w.drone(bad)+Pos(1f,0f))
            val passed=core.handoff(player,listOf(player,ally),false)
            assertEquals(1,passed.hands[1])
            val next=passed.use(ally.copy(pos=echoFloor.stations[0].front),false,2)
            assertEquals(case+1,next.sequence)
        }
    }
    @Test fun completeBothInvestigationsAgainstMovingRobots() {
        val a=Archive(Mission.ECHO)
        var taps=0
        repeat(2400) {
            val s=a.snapshot()
            val e=s.players.first()
            val w=s.work!!
            if(s.won) { assertEquals(2,w.sequence);return }
            val isolate=w.progress==15 && w.hands[0]==0
            val goal=if(isolate) w.drone(w.suspect) else w.goal(e)
            val d=w.floor.next(e.pos,goal,true)-e.pos
            val interact=s.prompt(0)!=null && (!isolate || w.closest(e,false)==w.suspect)
            if(interact) taps++
            a.update(.05f,mapOf(0 to Input(if(interact) Pos() else Pos(0f,1f),atan2(d.x,d.z),action=taps)))
        }
        fail(a.snapshot().toString())
    }
    @Test fun roomsRejectOtherMissionsAndSynchronizeHeldCells() {
        fun waitFor(check:()->Boolean) {
            val end=System.nanoTime()+3_000_000_000L
            while(!check()) {
                assertTrue("Timed out",System.nanoTime()<end)
                Thread.sleep(12)
            }
        }
        LocalRoom(true,test=true,mission=Mission.BLACKOUT).use { host ->
            host.start()
            waitFor { host.invite.isNotEmpty() }
            LocalRoom(false,host.invite,true,Mission.KITCHEN).use { wrong ->
                wrong.start()
                waitFor { wrong.error.isNotBlank() }
                assertNull(wrong.frame)
            }
            LocalRoom(false,host.invite,true,Mission.BLACKOUT).use { guest ->
                guest.start()
                waitFor { host.tick(0f,Input());guest.frame!=null }
                guest.controls=Input(ready=true)
                waitFor { host.tick(0f,Input());guest.frame?.work?.ready(1)==true }
                repeat(18) { host.tick(.05f,Input(Pos(1f,.82f))) }
                val s=host.tick(.05f,Input(action=1))!!
                assertEquals(2,s.work!!.hands[0])
                waitFor { guest.frame?.work==s.work }
            }
        }
    }
}
