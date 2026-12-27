package com.campuslinx.unofficial.hostel

import com.campuslinx.unofficial.archive.Mesh
import com.campuslinx.unofficial.physics.Touch
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HostelTeamsTest {
    private fun lobby(n:Int)=Trials(3).apply { step(List(n){Touch()}) }
    private val mesh=Mesh(63000)
    private fun heads(f:MatchFrame,self:Int=0):List<Int> {
        val ids=mutableListOf<Int>()
        mesh.buffer.clear()
        mesh.live(f,self) { id,x,y,z->
            assertTrue(x.isFinite() && y.isFinite() && z.isFinite())
            if(id!=CPU_ID) assertTrue(y>f.players[id].y+1.78f)
            ids.add(id)
        }
        return ids
    }

    @Test fun rosterFromTwoToFifteenHasNoPadding() {
        for(n in 2..15) {
            val game=lobby(n)
            game.start(Round.TUG,false)
            val f=game.snapshot()
            assertEquals((n+1)/2,f.sideSize(1))
            assertEquals(n/2,f.sideSize(-1))
            assertEquals((0 until n).toList(),heads(f))
            assertFalse(f.soloTug())
            assertEquals(n,f.players.filter {it.playing}.map {it.x}.distinct().size)
        }
        val solo=lobby(1)
        solo.start(Round.TUG,true)
        assertEquals(listOf(0,CPU_ID),heads(solo.snapshot()).sorted())
    }

    @Test fun allRoundsKeepPlayerTagsEvenInOneSpot() {
        val game=lobby(15)
        val ids=(0..14).toList()
        assertEquals(ids,heads(game.snapshot()))
        for(round in Round.entries) {
            game.start(round,true)
            repeat(165){game.step(List(15){Touch()})}
            val f=game.snapshot()
            assertEquals(ids,heads(f,14))
            assertEquals((1..15).map {"P$it"},f.players.map {it.tag})
        }
    }

    @Test fun eliminatedPlayersKeepTheirSeatsOutOfBothTeams() {
        val g=lobby(15)
        g.start(Round.MINGLE,false)
        val survivors=listOf(1,4,5,9,10,12,14)
        g.runners.forEach {it.outOfPlay=it.id !in survivors}
        g.phase=Phase.CLEARED
        g.next()
        val f=g.snapshot()
        assertEquals(survivors,heads(f))
        assertEquals(4,f.sideSize(1))
        assertEquals(3,f.sideSize(-1))
        assertEquals("P15",f.players.last().tag)
    }

    @Test fun oneAgainstOnePullsAndOnlyWinnerAdvances() {
        val g=lobby(2)
        g.start(Round.TUG,false)
        var presses=0
        repeat(690) {
            if(beat(g.t+DT)<.01f) presses++
            g.step(listOf(Touch(),Touch(use=presses,toss=1)))
        }
        assertEquals(Phase.CLEARED,g.phase)
        assertTrue(g.runners[0].outOfPlay)
        g.next()
        assertEquals(Round.CLIMB,g.round)
        assertEquals(listOf(1),heads(g.snapshot()))
    }

    @Test fun oddTeamsWithIdenticalInputsAreBalanced() {
        for(n in 3..15 step 2) {
            val g=lobby(n)
            g.start(Round.TUG,false)
            var taps=0
            repeat(600) {
                if(beat(g.t+DT)<.01f) taps++
                g.step(List(n){Touch(use=taps,toss=1)})
            }
            assertEquals(0f,g.tension,.001f)
            assertEquals(Phase.LIVE,g.phase)
        }
    }

    @Test fun departuresRebalanceBeforeStartAndForfeitDuringPlay() {
        val game=lobby(5)
        game.start(Round.TUG,false)
        val pads=listOf(Touch(),null,Touch(),null,Touch())
        repeat(165){game.step(pads)}
        assertEquals(2,game.snapshot().sideSize(1))
        assertEquals(1,game.snapshot().sideSize(-1))
        game.step(listOf(Touch(),null,null,null,Touch()))
        assertEquals(Phase.CLEARED,game.phase)
        assertEquals(listOf(0,4),heads(game.snapshot()))
    }

    @Test fun stackedLabelsFitWithoutColliding() {
        for(w in listOf(660f,812f)) for(x in listOf(.05f,.5f,.95f)) {
            val boxes=placeTags(List(15){Marker(it,x,.46f)},w,360f,8,false)
            assertEquals(15,boxes.size)
            assertEquals(8,boxes.first().id)
            for(box in boxes) {
                assertTrue(box.x in 16f..w-16f && box.y<box.headY)
                assertFalse(boxes.any { it.id!=box.id && abs(box.x-it.x)<31f && abs(box.y-it.y)<18f })
            }
        }
    }

    @Test fun widestPullFitsBothEndsOfRope() {
        val g=lobby(15)
        g.start(Round.TUG,true)
        val f=g.snapshot()
        for(ratio in listOf(1.33f,1.78f,2.26f)) {
            val z=tugCameraZ(f,ratio)
            val radians=atan(.375f)
            val depth=z/cos(radians)-sin(radians)*1.7f
            val span=depth*tan(53f*PI.toFloat()/360)*ratio
            for(side in listOf(1,-1)) for(pull in listOf(-4.25f,4.25f)) {
                val outside=abs(tugX(side,f.sideSize(side)-1,pull))+.63f
                assertTrue(outside<span*.95f)
            }
        }
    }
}
