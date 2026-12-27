package com.campuslinx.unofficial.depot

import com.campuslinx.unofficial.physics.Touch
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.*

class LastTrainTest {
    private val map=Layout(File("src/main/assets/depot/maze.txt").readLines())
    private fun game(n:Int=1)=LastTrain(map,1).apply {
        step(List(n){Touch()});reset(true)
    }
    @Test fun padsReachEveryObjective() {
        for((i,s) in stops.withIndex()) {
            val rail=i>=4
            assertTrue("Blocked $i",map.clear(s.x,s.z,rail))
            for(k in 0..3) {
                val x=if(rail)-2.25f+k*.76f else 5.25f+k*.78f
                assertTrue("No path to $i for $k",map.next(x,9.25f,s.x,s.z,rail)>=0)
            }
        }
    }
    @Test fun solidPanelsAndHold() {
        val g=game()
        repeat(165){g.step(listOf(Touch(z=1f,toss=pack(0f,0f,false,false))))}
        assertEquals(0,g.crew[0].focus)
        assertTrue(g.crew[0].z>2.78f)
        repeat(85){g.step(listOf(Touch(toss=pack(0f,0f,true,false))))}
        assertTrue(g.complete(0))
    }
    @Test fun fourClientsShareProgressAndRevive() {
        val g=game(4)
        g.crew[3].fallen=10f
        val pads=List(4) { Touch(toss=pack(0f,0f,it==2,false)) }
        repeat(90){g.step(pads)}
        assertEquals(0f,g.crew[3].fallen,.01f)
        assertTrue(g.crew[3].grace>0)
        fun await(ok:()->Boolean) {
            val end=System.nanoTime()+4_000_000_000L
            while(!ok()) {if(System.nanoTime()>end)fail("Timeout");Thread.sleep(10)}
        }
        DepotLink(test=true).use { h->
            h.start();await {h.invite.isNotEmpty()}
            val peers=List(3){DepotLink(h.invite,true).also {it.start()}}
            try {
                await {peers.all {it.me>0}}
                peers.forEach {it.command=pads[it.me]}
                await {(1..3).all {h.playerInput(it)==pads[it]}}
                val frame=g.frame()
                h.frame=frame
                await {peers.all {it.frame==frame}}
            } finally {peers.forEach {it.close()}}
        }
    }
    @Test fun flashStunsOnlyInView() {
        val g=game()
        g.mx=g.crew[0].x;g.mz=g.crew[0].z-2
        g.step(listOf(Touch(toss=pack(0f,0f,false,false),dash=1)))
        assertTrue(g.stun>4)
        val other=game()
        other.mx=g.mx;other.mz=g.mz
        other.step(listOf(Touch(toss=pack(3.14f,0f,false,false),dash=1)))
        assertEquals(0f,other.stun,0f)
    }
    @Test fun scareAndLoss() {
        val g=game()
        var caught=false
        repeat(60*95) {
            g.step(listOf(Touch()))
            if(g.crew[0].scare>0) caught=true
            if(g.mode==Mode.LOST) {assertTrue(caught);return}
        }
        fail("No contact ${g.mx} ${g.mz}")
    }
    @Test fun completeWithNormalSoloInputs() {
        val g=game()
        var use=0;var dash=0
        repeat(60*165) {tick->
            val p=g.crew[0]
            val i=stops.indices.first {g.open(it)}
            val s=stops[i]
            val next=map.next(p.x,p.z,s.x,s.z,g.rail)
            val tx=map.cx(next);val tz=map.cz(next)
            var dx=tx-p.x;var dz=p.z-tz
            val hold=p.focus>=0
            var key=0
            if(hold) {
                dx=0f;dz=0f
                when(stops[p.focus].job) {
                    Job.PUMP->if(tick%9==0)use++
                    Job.CODE->if(tick%9==0){key=g.code/(if(g.dial==0)100 else if(g.dial==1)10 else 1)%10;use++}
                    Job.DIAL->if(abs(needle(g.time))<.25f)use++
                    else->Unit
                }
            }
            var yaw=atan2(dx,dz)
            if(hypot(g.mx-p.x,g.mz-p.z)<4.5f && p.pulse<=0 && map.sight(p.x,p.z,g.mx,g.mz,g.rail)) {
                yaw=atan2(g.mx-p.x,p.z-g.mz);dash++
            }
            g.step(listOf(Touch(z=if(hold)0f else 1f,use=use,toss=pack(yaw,0f,hold,true,key),dash=dash)))
            if(g.mode==Mode.ESCAPED){assertEquals(127,g.flags);return}
            if(g.mode==Mode.LOST)fail("Lost at $i ${p.x} ${p.z} time ${g.time} path $tx $tz")
        }
        fail("Stuck ${g.frame()}")
    }
}
