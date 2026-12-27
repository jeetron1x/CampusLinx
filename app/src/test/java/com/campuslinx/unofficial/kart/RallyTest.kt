package com.campuslinx.unofficial.kart

import com.campuslinx.unofficial.physics.Touch
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import kotlin.math.*

class RallyTest {
    private val tracks=courses.indices.map {Course(File("src/main/assets/kart/$it.line").readBytes(),it)}
    private fun game(players:Int=1,id:Int=3):Rally {
        val r=Rally(tracks);r.track=id
        val pads=List(players){Touch(toss=4,dash=it)}
        r.step(pads);r.start()
        repeat(194){r.step(pads)}
        assertEquals(RaceMode.LIVE,r.mode)
        return r
    }
    @Test fun allRoutesAreClosedAndBanked() {
        for(c in tracks) {
            assertTrue(c.length>650)
            for(i in 0 until c.length) {
                val s=i.toFloat()
                val gap=sqrt((0..2).sumOf { (c.value(s,it)-c.value(s+1,it)).toDouble().pow(2) })
                assertTrue(gap in .65..1.4)
                assertTrue(abs(c.value(s,7))<=.2f)
            }
        }
    }
    @Test fun finishAllCoursesSoloAndTogether() {
        for(k in courses.indices) for(n in listOf(1,4)) {
            val r=game(n,k)
            var use=0
            while(r.mode==RaceMode.LIVE && r.tick<10000) {
                if(r.charge==r.need)use++
                val pads=List(n){i->
                    val p=r.cars[i]
                    var lane=(i-1.5f)*2.16f
                    val o=r.course.props.firstOrNull {r.course.ahead(p.s,it.at) in 0f..19f}
                    if(o!=null) {
                        val x=o.x(r.time+r.course.ahead(p.s,o.at)/max(8f,p.speed))
                        lane=if(o.kind in listOf(Prop.CELL,Prop.RAMP,Prop.PAD))x else if(x<0f)4f else -4f
                    }
                    Touch(x=((lane-p.x)*.44f-p.sideways*.081f+r.course.value(p.s,6)*6f).coerceIn(-1f,1f),use=use)
                }
                r.step(pads)
            }
            assertEquals("Map $k crew $n ${r.cars.map{it.s}}",RaceMode.WON,r.mode)
        }
    }
    @Test fun collisionLaunchAndSharedBoost() {
        for(o in game().course.props) {
            val r=game(2)
            val p=r.cars[0];p.s=o.at-.06f;p.speed=24f;p.x=o.x(r.time)
            r.step(listOf(Touch(),Touch()))
            when(o.kind) {
                Prop.GATE,Prop.BLOCK,Prop.ROLLER->assertTrue(p.speed<14f && p.hit>0)
                Prop.RAMP->{assertTrue(p.vy>0);repeat(62){r.step(listOf(Touch(),Touch()))};assertEquals(0f,p.air,.01f)}
                Prop.CELL->assertEquals(1,r.charge)
                Prop.PAD->assertTrue(p.turbo>0)
            }
        }
        val g=game(4);g.charge=g.need
        g.step(List(4){Touch(use=1)})
        assertEquals(0,g.charge);assertTrue(g.cars.all {it.turbo>2 && it.shield>3})
    }
    @Test fun disconnectHandsOffToBotAndClockCanExpire() {
        val g=game(4)
        repeat(7800){g.step(listOf(Touch(toss=1)))}
        assertEquals(1,g.count)
        assertFalse(g.cars[3].human)
        assertEquals(RaceMode.LOST,g.mode)
    }
    @Test fun fourWayRoom() {
        fun await(ok:()->Boolean) {
            val end=System.nanoTime()+4_000_000_000L
            while(!ok()) {if(System.nanoTime()>end)fail("Timeout");Thread.sleep(10)}
        }
        RallyLink(test=true).use { h->
            h.start();await {h.invite.isNotEmpty()}
            val peers=List(3){RallyLink(h.invite,true).also {it.start()}}
            try {
                await {peers.all {it.me>0}}
                peers.forEach {it.command=Touch(x=.65f,toss=4,dash=it.me)}
                await {(1..3).all {h.playerInput(it)?.dash==it}}
                val r=game(4)
                repeat(100){r.step(List(4){h.playerInput(it)})}
                val frame=r.view();h.frame=frame
                await {peers.all {it.frame==frame}}
            } finally {peers.forEach {it.close()}}
        }
    }
}
