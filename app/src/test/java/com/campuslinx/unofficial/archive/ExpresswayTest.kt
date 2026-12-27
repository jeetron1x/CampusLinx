package com.campuslinx.unofficial.archive

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ExpresswayTest {
    @Test fun aSingleContinuousCircuitScrapeCountsOnce() {
        val s=0f
        // Sideways to the road: the barrier keeps only this much lateral room for a car at a right angle.
        val lim=Track.half(s)-(CAR_HALF+1.29f*abs(sin(1.57f)))
        var car=carStart(0).copy(pos=Track.point(s,lim+.25f),travel=s,yaw=Track.yaw(s)+1.57f,pace=8f)
        var hits=0
        repeat(80) {
            val tick=stepCar(car,Input(),1f/60,emptyList())
            car=tick.car
            hits+=tick.hits
        }
        assertEquals(1,hits)
    }
    @Test fun fleetFilesAndAudioMatchGarageAndTraffic() {
        val dir=java.io.File("src/main/assets/fleet")
        assertEquals(23+CAR_STYLES,fleetLength.size)
        for(i in fleetLength.indices) {
            val file=dir.resolve("$i.mesh")
            file.inputStream().buffered().use {
                val input=java.io.DataInputStream(it)
                if(i>=23) {
                    // Full-fidelity format: original images embedded byte-for-byte, 5 texture slots
                    // (albedo, emission, normal, metallic/roughness, occlusion), 36-byte vertices
                    // (position, normal, tangent, uv0, uv1).
                    assertEquals(0x43415233,input.readInt())
                    val tris=input.readInt()
                    assertEquals(listOf(228695,872966,235721,168807,192245,234057)[i-23],tris)
                    val maps=input.readInt()
                    assertTrue(maps>0)
                    repeat(maps) {
                        input.readInt();input.readInt()
                        val bytes=input.readInt()
                        assertEquals(bytes,input.skipBytes(bytes))
                    }
                    var faces=0
                    val roles=mutableSetOf<Int>()
                    val usedSlots=mutableSetOf<Int>()
                    while(true) {
                        val n=input.readInt()
                        if(n==0) break
                        assertTrue(n in 1..65535)
                        val idx=input.readInt()
                        assertTrue(idx>0 && idx%3==0)
                        faces+=idx/3
                        // vertexCount, indexCount, then albedo/glow/normal/mr/occ slots, role, transparent, flags.
                        repeat(5) { val s=input.readInt();assertTrue(s in -1 until maps);if(s>=0) usedSlots.add(s) }
                        val role=input.readInt()
                        assertTrue(role in 0..3)
                        roles.add(role)
                        repeat(2) { input.readInt() }
                        input.skipBytes(24*4)
                        val bytes=n*36+idx*2
                        assertEquals(bytes,input.skipBytes(bytes))
                    }
                    assertEquals(tris,faces)
                    assertTrue(roles.any { role -> role in 1..3 })
                    assertTrue(usedSlots.isNotEmpty())
                    assertEquals(-1,input.read())
                    return@use
                }
                val count=input.readInt()
                val faces=input.readInt()
                assertTrue(count in 1..65535 && faces%3==0)
                assertEquals(8L+28L*count+2L*faces,file.length())
            }
        }
        val recordings=mutableSetOf<Int>()
        for(i in 0 until CAR_STYLES) for(k in 0..2) {
            val pcm=dir.resolve("motor${i}_$k.pcm").readBytes()
            assertTrue(pcm.size>6000 && pcm.size%2==0)
            assertTrue(recordings.add(pcm.contentHashCode()))
        }
    }
    @Test fun dragEitherWayToSeeTheFrontWithoutChangingDirection() {
        val pi=PI.toFloat()
        assertEquals(pi,orbitAngle(0f,.4f,false),.001f)
        assertEquals(-pi,orbitAngle(0f,-.4f,false),.001f)
        assertEquals(pi*.5f,orbitAngle(0f,.155f,false),.001f)
        assertEquals(pi,orbitAngle(pi,0f,true),.001f)
    }
    @Test fun brakingBoostAndModelSelectionSurviveStart() {
        val game=Archive(Mission.RACE,true)
        val drive=Input(action=1,ping=5,sneak=true)
        repeat(8) { game.update(.1f,mapOf(0 to drive)) }
        val a=game.snapshot()
        assertEquals(5,a.players.first().checkpoint)
        assertTrue(a.work!!.street!!.scores[0].boosting)
        assertTrue(a.players.first().pace>12f)
        val b=game.update(.1f,mapOf(0 to drive.copy(run=true)))
        assertFalse(b.work!!.street!!.scores[0].boosting)
        assertTrue(b.players.first().pace<a.players.first().pace)
    }
    private fun waitFor(condition:()->Boolean) {
        val end=System.nanoTime()+5_000_000_000L
        while(!condition()) { if(System.nanoTime()>end) fail("Room timed out");Thread.sleep(12) }
    }
    @Test fun clientSeesHostTrafficAndFinalStandings() {
        LocalRoom(true,test=true,mission=Mission.RACE,express=true).use { host ->
            host.start()
            waitFor { host.invite.isNotEmpty() }
            LocalRoom(false,host.invite,true,Mission.RACE).use { wrong ->
                wrong.start()
                waitFor { wrong.error.isNotEmpty() }
            }
            val party=List(3){ LocalRoom(false,host.invite,true,Mission.RACE,true) }
            try {
                party.forEach { it.start();it.controls=Input(ready=true,sneak=true,ping=5) }
                waitFor { host.tick(0f,Input())?.work?.ready==15 }
                val go=Input(action=1)
                repeat(20) { host.tick(.1f,go) }
                assertTrue(host.frame!!.players.all { it.travel==0f })
                repeat(14) { host.tick(.1f,go) }
                waitFor { party.all { it.frame==host.frame } }
                assertTrue(host.frame!!.work!!.street!!.scores.drop(1).all { it.boosting })
                assertTrue(host.frame!!.players.drop(1).all { it.checkpoint==5 })
                repeat(910) { host.tick(.1f,go) }
                assertTrue(host.frame!!.won)
                waitFor { party.all { it.frame==host.frame } }
                assertEquals(4,host.frame!!.players.size)
            } finally { party.forEach { it.close() } }
        }
    }
    @Test fun allStreamsStaySeparatedAndCollisionsRespectBumpers() {
        for(seed in 0..5) {
            var state=Work(Mission.RACE,seed=seed,street=Expressway(),world=World(started=true))
            var e=streetStart(0)
            repeat(5400) { i ->
                val dt=1/60f
                val input=Input(move=Pos(sin(i*.034f),0f),run=i%217<27,sneak=i%121<25)
                val (next,w)=state.tick(dt).driveStreet(e,input,dt)
                e=next;state=w
                assertTrue(abs(e.pos.x)<=6.551f)
                assertTrue(e.pace in 0f..SPEED_LIMIT)
                trafficAt(seed,w.timer,e.travel,10f) { x,z,_,model ->
                    assertFalse("seed $seed tick $i dx ${abs(e.pos.x-x)} dz $z",
                        abs(e.pos.x-x)<contactWidth(0,model)-.001f && abs(z)<contactLength(0,model)-.01f)
                }
            }
            assertTrue(state.street!!.scores[0].hits>0)
            assertTrue(state.street!!.scores[0].passes>0)
        }
    }
    @Test fun closePassComboExpiresAndCannotBeFarmedByFollowing() {
        var w=Work(Mission.RACE,seed=0,street=Expressway(),world=World(started=true))
        var e=streetStart(0).copy(pos=Pos(-3.05f,0f),pace=45f)
        repeat(2) { pass ->
            var target=Float.MAX_VALUE
            trafficAt(0,w.timer,0f,240f) { x,z,_,model ->
                if(x< -5 && z>pass*100) target=min(target,z+contactLength(0,model))
            }
            e=e.copy(travel=target-.16f)
            val (next,state)=w.tick(1/60f).driveStreet(e,Input(),1/60f)
            e=next;w=state
        }
        val s=w.street!!.scores[0]
        assertTrue(s.points>0 && s.best>=2)
        assertEquals(0,s.hits)
        val expired=w.copy(timer=s.until+1f).driveStreet(e.copy(pace=0f),Input(),.01f).second
        assertEquals(0,expired.street!!.scores[0].combo)
        val solo=Archive(Mission.RACE,true)
        repeat(910) { solo.update(.1f,mapOf(0 to Input(action=1))) }
        val end=solo.snapshot()
        assertTrue(end.won)
        assertEquals(0,end.work!!.street!!.scores[0].points)
    }
}
