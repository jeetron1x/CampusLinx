package com.campuslinx.unofficial.court

import com.campuslinx.unofficial.adventure.Journal
import org.junit.Assert.*
import org.junit.Test

class OvertimeTest {
    private fun play(s:Spot,power:Float=s.target,aim:Float=0f,hz:Int=60):Throw {
        val ball=Throw(s,power,aim)
        repeat(hz*3) {
            ball.step(1f/hz)
            assertTrue(ball.y>=BALL)
            if(ball.done) return ball
        }
        error("Shot never finished")
    }
    @Test fun centeredThrowsScoreFromEverySpot() {
        for(s in spots) for(hz in listOf(20,60,120)) {
            val ball=play(s,hz=hz)
            assertTrue("Spot $s at $hz, ${ball.feedback}",ball.scored)
            assertTrue(ball.scoredAt>1f)
        }
    }
    @Test fun missedShotsBounceAndDoNotScore() {
        for(s in spots) {
            val ball=play(s,0f)
            assertFalse(ball.scored)
            assertTrue(ball.bounced)
            assertFalse(play(s,aim=.6f).scored)
        }
    }
    @Test fun rimAndGlassHaveIndependentCollisions() {
        val shots=(0..100).map { play(spots.first(),it*.01f) }
        assertTrue(shots.any { it.board })
        assertTrue(shots.any { it.rim && !it.scored })
        assertTrue(shots.any { it.scored && !it.board && !it.rim })
    }
    @Test fun duoSwapsEveryTwoAndNeedsFiveScores() {
        for(n in 4..5) {
            val game=Round(true)
            for(i in spots.indices) {
                assertFalse(game.won)
                assertEquals(listOf(1,1,2,2,1,1,2,2)[i],game.player)
                game.record(play(game.spot,if(i<n) game.spot.target else 0f))
            }
            assertTrue(game.finished)
            assertEquals(n,game.score)
            assertEquals(n==5,game.won)
        }
    }
    @Test fun clearAndStampCannotBeFarmed() {
        val first=Journal().overtimeClear()
        assertEquals(95,first.xp)
        assertEquals(12,first.dust)
        assertEquals(first,first.overtimeClear())
        assertEquals(first,Journal().visit("S-Block").overtimeClear())
    }
}
