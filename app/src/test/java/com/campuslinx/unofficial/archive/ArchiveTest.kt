package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.adventure.Journal
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class ArchiveTest {
    private fun until(ready:()->Boolean) {
        val start=System.nanoTime()
        while(!ready()) {
            if(System.nanoTime()-start>4_000_000_000L) fail("Room did not reach the expected state")
            Thread.sleep(10)
        }
    }
    @Test fun droppedInputStopsMovementWithoutReplayingButtons() {
        val cmd=Input(Pos(1f,0f),1f,true,action=5,ping=9)
        val sample=Received(cmd,0L)
        assertEquals(cmd,sample.current(100_000_000L))
        assertEquals(cmd.copy(move=Pos(),run=false),sample.current(310_000_000L))
    }
    @Test fun rescueTakesPriorityOverPingsAndDisconnectClearsTarget() {
        val a=Archive()
        a.join(1);a.join(2)
        val s=a.update(.03f,mapOf(1 to Input(ping=1)))
        assertEquals(1,s.assist(0)?.id)
        assertNull(s.assist(1))
        val rescue=s.copy(players=s.players.map { if(it.id==2) it.copy(recovery=3f) else it })
        assertEquals(2,rescue.assist(0)?.id)
        assertNull(rescue.assist(2))
        a.remove(1)
        assertNull(a.snapshot().assist(0))
        assertEquals(0f,a.snapshot().pingTime,0f)
    }
    @Test fun respawnDoesNotRepeatAPing() {
        val a=Archive()
        var caught=false
        repeat(400) { i ->
            val s=a.update(.05f,mapOf(0 to Input(if(i<33) Pos(0f,1f) else Pos(),run=true,ping=1)))
            val p=s.players.first()
            if(p.recovery>0) caught=true
            if(caught && p.grace in .1f..3.8f) {
                assertEquals(0f,s.pingTime,0f)
                return
            }
        }
        fail("Did not respawn")
    }
    @Test fun replacementGuestStartsFreshAndCanDetectHostLeaving() {
        LocalRoom(true,test=true).use { host ->
            host.start()
            until { host.invite.isNotEmpty() }
            LocalRoom(false,host.invite,true).use { first ->
                first.controls=Input(Pos(0f,1f),ping=1)
                first.start()
                until {
                    val s=host.tick(.05f,Input())!!
                    s.ping==1 && s.players.last().pos.z>4f
                }
            }
            // Keep the simulation still until the server has reclaimed the slot.
            until { host.connectedGuests==0 }
            LocalRoom(false,host.invite,true).use { second ->
                second.start()
                until { second.me==1 }
                val s=host.tick(0f,Input())!!
                assertEquals(Pos(-1.4f,2.4f),s.players.last().pos)
                assertEquals(-1,s.ping)
                until { second.frame!=null }
                assertEquals(s,second.frame)
                host.close()
                until { second.error.isNotBlank() }
                assertTrue(second.error.contains("host"))
            }
        }
    }
    @Test fun fullRoomSharesEscapeAndRejectsLateJoins() {
        LocalRoom(true,test=true).use { host ->
            host.start()
            until { host.invite.isNotEmpty() }
            val guests=List(3) { LocalRoom(false,host.invite,true) }
            try {
                guests.forEach { it.controls=Input(sneak=true);it.start() }
                until { host.tick(0f,Input());guests.all { it.frame?.players?.size==4 } }
                assertEquals(setOf(1,2,3),guests.map { it.me }.toSet())
                var presses=0
                var scene=host.frame!!
                for(i in 0 until 3600) {
                    val pos=scene.players.first().pos
                    val dir=Wayfinding.next(pos,scene.goal(pos),scene.gate>=1)-pos
                    val prompt=scene.prompt(0)
                    if(prompt!=null) presses++
                    val cmd=Input(if(prompt==null) Pos(0f,1f) else Pos(),atan2(dir.x,dir.z),sneak=true,action=presses)
                    scene=host.tick(.05f,cmd)!!
                    if(scene.won) break
                }
                assertTrue(scene.won)
                assertEquals(7,scene.mask)
                assertEquals(1f,scene.gate,0f)
                until { guests.all { it.frame?.won==true } }
                guests.forEach { assertEquals(scene,it.frame);assertEquals("",it.error) }
                until { host.connectedGuests==0 }
                LocalRoom(false,host.invite,true).use { late ->
                    late.start()
                    until { late.error.isNotBlank() }
                    assertNull(late.frame)
                }
            } finally { guests.forEach { it.close() } }
        }
    }
    @Test fun sidestepDuringWarningAvoidsCommittedLunge() {
        val a=Archive()
        var dodge:Input?=null
        var burst=false
        repeat(300) { i ->
            val s=a.update(.03f,mapOf(0 to (dodge ?: Input(if(i<55) Pos(0f,1f) else Pos(),run=true))))
            val player=s.players.first()
            if(s.windup>0 && dodge==null) {
                val dir=forward(s.facing)
                val side=if(dir.x>=0) 1f else -1f
                dodge=Input(Pos(-dir.z*side,dir.x*side),run=true)
            }
            assertEquals(0f,player.recovery,0f)
            if(s.burst>0) burst=true else if(burst) return
        }
        fail("Expected a dodgeable attack")
    }
    @Test fun downedTeammateCanBeRevivedWithinReach() {
        val a=Archive()
        a.join(1)
        repeat(350) { i ->
            val s=a.update(.03f,mapOf(
                0 to Input(if(i<55) Pos(0f,1f) else Pos(),run=true),
                1 to Input(if(i<55) Pos(.13f,1f) else Pos(),run=true)))
            val down=s.players.firstOrNull { it.recovery>0f }
            if(down!=null) {
                val other=1-down.id
                assertEquals("Revive",s.prompt(other))
                val result=a.update(.03f,mapOf(other to Input(action=1)))
                assertTrue(result.players[down.id].grace>0f)
                assertEquals(0f,result.players[down.id].recovery,0f)
                return
            }
        }
        fail("Expected the Keeper to catch one teammate")
    }
    @Test fun bothVisibleShelfCornersRequireARealDetour() {
        for(side in listOf(-1f,1f)) {
            val goal=Pos(0f,11.311f)
            var p=Pos(side*3.512f,11.311f)
            assertTrue(Stacks.sees(p,goal,false))
            assertFalse(Stacks.keeperClear(p,goal,false))
            repeat(130) {
                val next=if(Stacks.keeperClear(p,goal,false)) goal else Wayfinding.next(p,goal,false)
                p=Stacks.shift(p,(next-p).limit(.045f),false,Stacks.KEEPER_RADIUS)
                assertTrue(Stacks.valid(p,false,Stacks.KEEPER_RADIUS))
            }
            assertTrue((p-goal).length()<.08f)
        }
    }
    @Test fun diagonalLungeStopsWithoutSlidingAlongShelf() {
        val p=Stacks.lunge(Pos(0f,4f),Pos(5f,2f),false)
        assertTrue(p.x<2f)
        assertEquals(4f+p.x*.4f,p.z,.0001f)
        assertTrue(Stacks.valid(p,false,Stacks.KEEPER_RADIUS))
    }
    @Test fun sprintNoiseTriggersSearchAndCuePrecedesCapture() {
        val a=Archive()
        var alerted=false
        var windup=false
        var burst=false
        repeat(270) { i ->
            val cmd=Input(if(i<33) Pos(0f,1f) else Pos(),run=true)
            val s=a.update(.05f,mapOf(0 to cmd))
            if(s.hunting) alerted=true
            if(s.windup>0f) windup=true
            if(s.burst>0f) { assertTrue(windup);burst=true }
            if(s.players.first().recovery>0) {
                assertTrue(alerted && windup && burst)
                return
            }
        }
        fail("The Keeper never reached a standing target. "+a.snapshot())
    }
    @Test fun quietSpawnDoesNotTriggerAnAttack() {
        val a=Archive()
        repeat(150) {
            val s=a.update(.1f,mapOf(0 to Input(sneak=true)))
            assertEquals(-1,s.alert)
            assertFalse(s.hunting)
        }
    }
    @Test fun completeRunUsingCompassAndActualControls() {
        val game=Archive()
        var presses=0
        repeat(3600) {
            val scene=game.snapshot()
            if(scene.won) {
                assertEquals(7,scene.mask)
                assertEquals(1f,scene.gate,0f)
                return
            }
            val pos=scene.players.first().pos
            val target=scene.goal(pos)
            val dir=Wayfinding.next(pos,target,scene.gate>=1)-pos
            val action=scene.prompt(0)
            if(action!=null) presses++
            val cmd=Input(if(action==null)Pos(0f,1f) else Pos(),atan2(dir.x,dir.z),sneak=true,action=presses)
            game.update(.05f,mapOf(0 to cmd))
            assertTrue(Stacks.valid(game.snapshot().players.first().pos,game.snapshot().gate>=1))
        }
        fail("Unreachable objective: "+game.snapshot())
    }
    @Test fun guardPatrolRemainsClearOfWalls() {
        val a=Archive()
        repeat(800) {
            val s=a.update(.05f,emptyMap())
            assertTrue(Stacks.valid(s.guard,false,.31f))
        }
    }
    @Test fun highVelocityCannotSkipShelfAndGlancingContactsSlide() {
        val p=Stacks.shift(Pos(0f,4f),Pos(8f,1f),false)
        assertTrue(p.x<2f && p.z>4.95f && Stacks.valid(p))
        assertTrue(Stacks.shift(Pos(),Pos(0f,-8f),false).z>=0f)
    }
    @Test fun doorBlocksBeforePowerAndClearsAfter() {
        val p=Pos(0f,22.2f)
        assertTrue(Stacks.shift(p,Pos(0f,8f),false).z<23)
        assertEquals(25.6f,Stacks.shift(p,Pos(0f,3.4f),true).z,.01f)
    }
    @Test fun cameraProbeAndInteractionsRespectFurniture() {
        val a=Pos(0f,5f)
        val d=Pos(4f,0f)
        assertFalse(Stacks.sees(a,a+d,false))
        assertTrue(Stacks.clearance(a,d,false,.21f) in .49f.. .53f)
        assertTrue(Stacks.sees(a,Pos(0f,6f),false))
    }
    @Test fun independentOfFrameTimeAndDiagonalClamped() {
        fun run(hz:Int,move:Pos):Float {
            val a=Archive()
            repeat(hz) { a.update(1f/hz,mapOf(0 to Input(move))) }
            return (a.snapshot().players.first().pos-Pos(0f,2.4f)).length()
        }
        assertEquals(run(60,Pos(0f,1f)),run(30,Pos(0f,1f)),.02f)
        assertTrue(run(60,Pos(1f,1f))<=run(60,Pos(0f,1f))+.02f)
    }
    @Test fun actionRequiresProximityAndIsShared() {
        val a=Archive();a.join(1)
        assertEquals(0,a.update(.02f,mapOf(0 to Input(action=1))).mask)
        repeat(10){ a.update(.1f,mapOf(0 to Input(Pos(0f,1f),action=1))) }
        assertEquals("Recover page",a.snapshot().prompt(0))
        assertEquals(1,a.update(.04f,mapOf(0 to Input(action=2))).mask)
        assertEquals(1,a.update(.04f,mapOf(0 to Input(action=2))).mask)
        assertTrue(a.snapshot().players.size==2)
        assertEquals(100,Journal().archiveClear().archiveClear().xp)
    }
    @Test fun hostAndGuestExchangeRealTcpFrames() {
        LocalRoom(true,test=true).use { host ->
            host.start()
            val start=System.nanoTime()
            while(host.invite.isEmpty() && System.nanoTime()-start<2000000000L) Thread.sleep(10)
            assertTrue(host.invite.isNotBlank())
            LocalRoom(false,host.invite,true).use { guest ->
                guest.controls=Input(Pos(0f,1f),ping=1)
                guest.start()
                repeat(140) {
                    host.tick(.02f,Input())
                    Thread.sleep(10)
                    val s=guest.frame
                    if(s!=null && s.players.any { it.id==1 && it.pos.z>3.4f }) {
                        assertEquals(1,guest.me)
                        assertEquals(1,s.ping)
                        return
                    }
                }
                fail("No guest movement received")
            }
        }
    }
}
