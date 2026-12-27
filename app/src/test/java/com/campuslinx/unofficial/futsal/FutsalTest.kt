package com.campuslinx.unofficial.futsal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FutsalTest {
    @Test fun allRosterCombinationsAndStationaryKickoff() {
        for(n in listOf(3,5)) for(hero in 0..9) {
            val m=Match(n,hero)
            assertEquals(n*2,m.team.map { it.model }.distinct().size)
            assertEquals(hero,m.team[0].model)
            assertEquals(2,m.team.count { it.keeper })
            repeat(100){ m.update(.1f,Pad()) }
            assertEquals(120f,m.remaining,0f)
            assertEquals(0,m.owner)
            m.update(.1f,Pad(0f,1f,true))
            assertTrue(m.team[0].energy<1f && m.ball.z>0f)
        }
    }
    @Test fun switchingAfterPassAndNetworkTeammateOwnership() {
        for(coop in listOf(false,true)) {
            val m=Match()
            val pass=Pad(action=6)
            repeat(20){ m.update(.025f,pass,if(coop) Pad() else null) }
            assertEquals(if(coop) 0 else 1,m.human[0])
            assertEquals(1,m.owner)
        }
    }
    @Test fun postCrossbarAndBoardsRebound() {
        for((x,y) in listOf(POST to .41f,0f to BAR,4f to .5f)) {
            val m=Match()
            m.owner=-1;m.ball=BallState(x,END-.29f,y,vz=24f)
            m.advanceBall(.01f)
            assertTrue(m.ball.vz<0)
            assertEquals(0,m.home)
        }
        val m=Match()
        m.ball=BallState(SIDE-.21f,0f,vx=21f)
        m.advanceBall(.01f)
        assertTrue(m.ball.vx<0 && m.ball.x<=SIDE-BALL)
    }
    @Test fun completeCrossingOnlyAndGoldenGoal() {
        val m=Match()
        m.waiting=false;m.remaining=0f;m.owner=-1
        m.ball=BallState(1f,END-.01f,.71f,vz=10f)
        m.update(.01f,Pad())
        assertEquals(0,m.home)
        m.update(.02f,Pad())
        assertEquals(1,m.home)
        repeat(25){ m.update(.1f,Pad()) }
        assertTrue(m.end)
        assertEquals(1,m.home)
    }
    @Test fun chargingIncreasesShotSpeedAndActionsDoNotRepeat() {
        fun shot(q:Float):Float {
            val m=Match()
            repeat(2){ m.update(.05f,Pad(action=5,charge=q)) }
            assertEquals(1,m.sound)
            return m.ball.vz
        }
        assertTrue(shot(1f)>shot(.1f)+7f)
    }
    @Test fun scriptedMovementMaintainsCourtBounds() {
        for(n in listOf(3,5)) {
            val m=Match(n)
            var input=0
            repeat(2400) { frame ->
                if(frame%19==0) input+=4
                m.update(.05f,Pad(sin(frame*.012f),1f,true,input+1,.7f))
                for(p in m.team) {
                    assertTrue(p.x in -SIDE..SIDE && p.z in -END..END && p.energy in 0f..1f)
                }
                assertTrue(m.ball.y>=BALL)
            }
        }
    }
    @Test fun beatsKeeperWithOpenAngledShot() {
        val m=Match(3)
        m.team.last().x=1.42f
        m.team[0].x=3.4f;m.team[0].z=9.3f
        m.ball.x=3.4f;m.ball.z=9.94f
        repeat(20){ m.update(.04f,Pad(x=-1f,action=5,charge=.63f)) }
        assertEquals(1,m.home)
    }
    @Test fun matchesKeepMovingUnderPressure() {
        for(n in listOf(3,5)) {
            val m=Match(n)
            var maxZ=0f
            var minZ=0f
            var kicks=0
            var previous=0
            var kicksOff=5
            var idle=0
            var idleMax=0
            repeat(900) {
                if(it>0 && m.waiting) kicksOff+=4
                m.update(.05f,Pad(action=kicksOff,charge=.64f))
                if(!m.end && m.stoppage==0f && m.owner<0 && hypot(m.ball.vx,m.ball.vz)<.05f) idle++ else idle=0
                idleMax=max(idleMax,idle)
                if(m.sound!=previous && m.effect==1) kicks++
                previous=m.sound
                maxZ=max(m.ball.z,maxZ);minZ=min(m.ball.z,minZ)
            }
            assertTrue("Stalled free ball",idleMax<55)
            assertTrue("Expected repeated attacks",kicks>=8 && m.home+m.away>=1)
            assertTrue("Play stayed in midfield",minZ < -9f || maxZ>9f)
        }
    }
    @Test fun guestMovementAndHostScoreTravelAcrossLocalSocket() {
        fun until(ok:()->Boolean) {
            val start=System.nanoTime()
            while(!ok()) {
                if(System.nanoTime()-start>3500000000L) fail("Timed out")
                Thread.sleep(12)
            }
        }
        FutsalRoom(true,loopback=true).use { h ->
            h.start();until { h.invite.isNotEmpty() }
            FutsalRoom(false,h.invite,true).use { g ->
                g.start();g.input=Pad(.5f,.5f,true)
                until { h.input.run }
                val m=Match(5,4)
                m.update(.1f,Pad(0f,1f),h.input);m.home=2
                h.state=m
                until { g.state?.home==2 }
                assertEquals(4,g.state!!.hero)
                assertEquals(m.team[1],g.state!!.team[1])
                assertFalse(g.state!!.waiting)
            }
        }
    }
    @Test fun badHandshakeDoesNotKillHostRoom() {
        fun until(ok:()->Boolean) {
            val start=System.nanoTime()
            while(!ok()) {
                if(System.nanoTime()-start>3500000000L) fail("Timed out")
                Thread.sleep(12)
            }
        }
        FutsalRoom(true,loopback=true).use { h ->
            h.start();until { h.invite.isNotEmpty() }
            val parts=h.invite.split(':','/')
            val badKey=if(parts[2]=="100001") "100002" else "100001"
            FutsalRoom(false,"${parts[0]}:${parts[1]}/$badKey",true).use { bad ->
                bad.start()
                until { bad.error.isNotEmpty() }
            }
            assertTrue(h.error.isEmpty())
            FutsalRoom(false,h.invite,true).use { good ->
                good.start()
                until { good.connected && h.connected }
            }
        }
    }
}
