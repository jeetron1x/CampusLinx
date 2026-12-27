package com.campuslinx.unofficial.arena

import com.campuslinx.unofficial.adventure.*
import com.campuslinx.unofficial.physics.Touch
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BattleTest {
    private fun Battle.until(ready:(RingFrame)->Boolean):RingFrame {
        repeat(400){val f=step(.08f);if(ready(f))return f}
        error("Battle did not advance")
    }
    @Test fun rosterSurvivesSaveAndReload() {
        val today=LocalDate.of(2026,1,1)
        var j=Journal()
        for(i in 0..7)j=j.capture(i,today).capture(i,today)
        assertEquals((0..7).associateWith {1},decode(j.encode()).catches)
    }
    @Test fun allPairsResolveWithExactlyOneWinner(){
        for(a in 0..7)for(b in 0..7){
            val battle=Battle(a,b)
            var f=battle.step(0f)
            for(i in 0..1000){
                if(f.phase==0){
                    battle.choose(0,f.turn,if(f.powerA==3)3 else 0)
                    battle.choose(1,f.turn,if(f.powerB==3)3 else 0)
                }
                f=battle.step(.08f)
                if(f.phase==3)break
            }
            assertEquals(3,f.phase)
            assertTrue(f.winner in 0..1)
            assertEquals(0,f.hp(1-f.winner))
            assertTrue(f.hp(f.winner)>0)
        }
    }
    @Test fun illegalMovesCooldownContactAndPierce() {
        for(m in 0..1){
            val game=Battle(0,3)
            game.until {it.phase==0}
            assertFalse(game.choose(0,1,3))
            assertFalse(game.choose(0,0,1))
            assertFalse(game.choose(0,1,-1))
            assertTrue(game.choose(0,1,m))
            assertFalse(game.choose(0,1,0))
            assertTrue(game.choose(1,1,2))
            val pre=game.until {it.phase==2}
            assertEquals(100,pre.hpB)
            val hit=game.until {it.impact}
            assertEquals(m==0,hit.block)
            assertEquals(if(m==0)96 else 68,hit.hpB)
            val next=game.until {it.phase==0}
            assertEquals(hit.hpB,next.hpB)
            assertFalse(game.choose(1,2,2))
            assertTrue(game.choose(1,2,3))
        }
    }
    @Test fun timeoutDefaultsToStrike(){
        val timeout=Battle(3,7).until { it.casting }
        assertEquals(0,timeout.move)
        assertEquals(3,timeout.locked)
    }
    @Test fun oneOpponentAndHiddenMovesOnWire() {
        fun waitFor(test:()->Boolean) {
            repeat(300){ if(test())return; Thread.sleep(10) }
            fail("Timed out waiting for loopback room")
        }
        val host=RingLink(testing=true)
        try{
            host.start()
            waitFor { host.invite.isNotEmpty() }
            val guest=RingLink(host.invite,true)
            try{
                val battle=Battle(0,7)
                battle.until{it.phase==0}
                assertTrue(battle.choose(0,1,1))
                host.frame=battle.step(0f)
                guest.command=Touch(use=8,toss=1,dash=3)
                guest.start()
                waitFor { guest.frame!=null && host.playerInput(1)==guest.command }
                assertEquals(1,guest.me)
                assertEquals(-1,guest.frame!!.move)
                assertEquals(1,guest.frame!!.locked)
                RingLink(host.invite,true).use { extra ->
                    extra.start()
                    waitFor {extra.error.isNotEmpty()}
                }
                val cmd=host.playerInput(1)!!
                assertTrue(battle.choose(1,cmd.toss,cmd.dash-1))
                host.frame=battle.until {it.phase==2 && it.impact}
                waitFor {guest.frame==host.frame}
            }finally{guest.close()}
        }finally{host.close()}
    }
}
