package com.campuslinx.unofficial.hostel

import com.campuslinx.unofficial.physics.Touch
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class TrialsTest {
    private fun win(seed:Int,size:Int) {
        val game=Trials(seed)
        game.step(List(size){Touch()})
        game.start(Round.LIGHT,false)
        val uses=IntArray(size)
        val seen=mutableSetOf<Round>()
        repeat(12000) {
            val commands=List(size) { i->
                val p=game.runners[i]
                when(game.round) {
                    Round.LIGHT->Touch(toss=if(light(game.t)==0)1 else 0)
                    Round.ROPE->{
                        if((ropeETA(game.t) in .29f.. .31f || p.z in 1.2f..1.38f) && p.y<.27f) uses[i]++
                        Touch(use=uses[i],toss=1)
                    }
                    Round.MINGLE->{
                        val need=if(size==1) 1 else if(game.number()==4) when(i){in 0..2->3;3,4->2;else->1} else when(i){in 0..3->4;in 4..6->3;in 7..8->2;else->1}
                        val id=(0..3).single {game.occupants(it)+need==game.number()}
                        Touch((gateX(id)-p.x).coerceIn(-1f,1f),(p.z-gateZ(id)).coerceIn(-1f,1f))
                    }
                    Round.TUG->{
                        if(p.side>0 && beat(game.t+DT)<.01f) uses[i]++
                        Touch(use=uses[i],toss=1)
                    }
                    Round.CLIMB->{
                        val best=(1..6).maxBy {
                            val tile=p.square+it
                            ladders[tile] ?: slides[tile] ?: tile
                        }
                        if(p.target==p.square && meter(game.t+DT)==best) uses[i]++
                        Touch(use=uses[i])
                    }
                }
            }
            game.step(commands)
            seen.add(game.round)
            when(game.phase) {
                Phase.CLEARED->game.next()
                Phase.FAILED->fail("${game.round} seed $seed t ${game.t} ${game.snapshot().note}")
                Phase.FINISH->{assertEquals(5,seen.size)
                    assertEquals(1,game.snapshot().remaining())
                    assertTrue(game.runners[game.winner].done)
                    assertEquals(LAST,game.runners[game.winner].square)
                    return}
                else->Unit
            }
        }
        fail("Did not finish")
    }
    @Test fun eliminatedHostCannotReenterOrWin() {
        val game=Trials()
        game.step(listOf(Touch(),Touch()))
        game.start(Round.LIGHT,false)
        repeat(1300){game.step(listOf(Touch(toss=1),Touch(toss=if(light(game.t)==0)1 else 0)))}
        assertTrue(game.runners[0].outOfPlay)
        assertEquals(Phase.CLEARED,game.phase)
        game.next()
        assertTrue(game.runners[0].outOfPlay)
        assertFalse(game.runners[1].outOfPlay)
    }
    @Test fun sameTickFinalistsDoNotShareFirstPlace() {
        val g=Trials(1)
        val connected=List(MAX_PLAYERS){Touch()}
        g.step(connected)
        g.start(Round.CLIMB,false)
        var use=0
        repeat(4500) {
            val p=g.runners[0]
            if(p.target==p.square && meter(g.t+DT)==(1..6).maxBy {
                val dest=p.square+it
                ladders[dest] ?: slides[dest] ?: dest
            }) use++
            g.step(List(MAX_PLAYERS){ Touch(use=use) })
            if(g.phase==Phase.FINISH) {
                assertEquals(1,g.runners.count {it.done})
                assertEquals(1,g.snapshot().remaining())
                assertTrue(g.runners.all {it.square==LAST})
                return
            }
        }
        fail("Final did not end")
    }
    @Test fun soloTournament() {win(6,1)}
    @Test fun fullTeamAllGroupPatterns() {repeat(16){win(it,15)}}
    private fun loss(which:Round,pad:Touch,reason:String) {
        val game=Trials()
        game.start(which,true)
        repeat(4900){game.step(listOf(pad))}
        assertEquals(Phase.FAILED,game.phase)
        assertTrue(game.snapshot().note.contains(reason))
        game.start(which,true)
        assertFalse(game.runners[0].done)
        assertEquals(Phase.READY,game.phase)
    }
    @Test fun movingOnRed()=loss(Round.LIGHT,Touch(toss=1),"red")
    @Test fun missedJump()=loss(Round.ROPE,Touch(toss=1),"rope")
    @Test fun doorsClose()=loss(Round.MINGLE,Touch(),"doors")
    @Test fun loseTug()=loss(Round.TUG,Touch(),"line")
    @Test fun boardTimeout()=loss(Round.CLIMB,Touch(),"Time")
    @Test fun practiceDoesNotAdvance() {
        val game=Trials()
        game.start(Round.LIGHT,true)
        repeat(1700){game.step(listOf(Touch(toss=if(light(game.t)==0)1 else 0)))}
        assertEquals(Phase.CLEARED,game.phase)
        game.next()
        assertEquals(Phase.LOBBY,game.phase)
    }
    @Test fun fourteenGuestsShareGameAndTransmitControls() {
        fun await(ok:()->Boolean) {
            val end=System.nanoTime()+4_000_000_000L
            while(!ok()) { if(System.nanoTime()>end) fail("Room timeout");Thread.sleep(12) }
        }
        TrialsLink(test=true).use { host->
            host.start();await { host.invite.isNotEmpty() }
            val guests=List(14) { TrialsLink(host.invite,true).also { it.start() } }
            try {
                val g=Trials(4)
                await { guests.all { it.me>0 } }
                assertEquals((1..14).toSet(),guests.map { it.me }.toSet())
                TrialsLink(host.invite,true).use {extra->
                    extra.start()
                    await {extra.error.isNotEmpty()}
                    assertEquals(-1,extra.me)
                }
                guests.forEach {it.command=Touch(use=it.me,toss=1)}
                await { (1..14).all {host.playerInput(it)?.use==it} }
                val pads=List(15){if(it==0) Touch() else host.playerInput(it)}
                g.step(pads);g.start(Round.ROPE,false)
                repeat(170){ g.step(pads) }
                val state=g.snapshot()
                assertTrue(state.players.all {it.active})
                assertTrue(state.players[1].vz>0)
                host.frame=state
                await { guests.all { it.frame==state } }
            } finally { guests.forEach { it.close() } }
        }
    }
}
