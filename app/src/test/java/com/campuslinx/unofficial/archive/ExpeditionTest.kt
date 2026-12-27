package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.archive.Mission.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ExpeditionTest {
    @Test fun everyMappedBuildingHasAnImplementedLaunchTarget() {
        val campus=com.campuslinx.unofficial.adventure.Campus(java.io.File("src/main/assets/iter.txt").readText())
        val targets=Mission.entries.map { it.building }+listOf("S-Block","Futsal","Basketball")
        assertEquals(16,targets.distinct().size)
        assertEquals(campus.doors.keys.map { it.title }.toSet(),targets.toSet())
        assertEquals(Mission.entries.size,Mission.entries.map { it.wire }.distinct().size)
    }
    @Test fun everyNewLevelHasFourUnobstructedStartPositions() {
        for(m in Mission.entries.filter { it.extended }) {
            val game=Archive(m)
            (1..3).forEach(game::join)
            val s=game.snapshot()
            for(p in s.players) {
                assertFalse(m.title,m.arena().solids(false).any { it.touches(p.pos,.33f) })
                assertFalse(m.title,s.players.any { it.id!=p.id && (p.pos-it.pos).length()<.68f })
            }
        }
    }
    @Test fun startLineWaitsForHostAndCountdown() {
        val a=Archive(RACE)
        a.join(1)
        val start=a.snapshot()
        // Grid slots sit behind the line on the start straight, all pointing the same way and clear of each other.
        for(p in start.players) {
            assertTrue("grid behind line",p.travel<0f && p.travel>-8f)
            assertTrue(abs(p.yaw-Track.yaw(0f))<.02f)
            assertTrue(start.players.none { it.id!=p.id && (it.pos-p.pos).length()<CAR_R })
        }
        assertEquals(0f,start.work!!.timer,0f)
        val both=mapOf(0 to Input(action=1),1 to Input(action=1))
        // Only the host presses Drive: nothing moves and the clock stays on the grid.
        repeat(75) { a.update(.05f,mapOf(1 to Input(action=1))) }
        assertEquals(0f,a.snapshot().work!!.timer,0f)
        assertFalse(a.snapshot().work!!.world.started)
        repeat(5) { a.update(.05f,mapOf(1 to Input(action=1,move=Pos(1f,0f),run=true))) }
        assertEquals(0f,a.snapshot().work!!.timer,0f)
        assertTrue(a.snapshot().players.all { it.pos==start.players.first { p->p.id==it.id }.pos })
        // Both send the start edge: three second countdown, cars frozen.
        a.update(.05f,both)
        assertEquals(-3f,a.snapshot().work!!.timer,.06f)
        assertTrue(a.snapshot().work!!.world.started)
        val held=a.snapshot().players
        repeat(50) { a.update(.05f,both) }
        assertTrue(a.snapshot().work!!.timer<0f)
        assertTrue(a.snapshot().players.all { p->p.pos==held.first { it.id==p.id }.pos })
        // About one second of green light: the field is rolling but well short of the first corner.
        repeat(30) { a.update(.05f,both) }
        assertTrue(a.snapshot().work!!.timer>0f)
        // Both cars have rolled off the grid; the pole sitter has crossed the line.
        assertTrue(a.snapshot().players.all { p -> p.travel>held.first { it.id==p.id }.travel+3f })
        assertTrue(a.snapshot().players.first { it.id==0 }.travel>0f)
        assertTrue(a.snapshot().players.all { it.travel<12f })
    }
    @Test fun allNewGamesRoundTripAcrossSockets() {
        fun await(check:()->Boolean) {
            val end=System.nanoTime()+3_000_000_000L
            while(!check()) {
                if(System.nanoTime()>=end) fail("No synchronized player state")
                Thread.sleep(10)
            }
        }
        for(m in Mission.entries.filter { it.extended }) {
            LocalRoom(true,test=true,mission=m).use { host ->
                host.start()
                await { host.invite.isNotEmpty() }
                LocalRoom(false,host.invite,true,m).use { guest ->
                    guest.controls=Input(ready=true)
                    guest.start()
                    await { host.tick(0f,Input());guest.frame?.work?.ready(1)==true }
                    val state=host.tick(.05f,Input(action=1,move=Pos(0f,1f)))!!
                    await { guest.frame==state }
                    if(m==FORT) {
                        repeat(4) { host.tick(.1f,Input(action=1,move=Pos(0f,1f))) }
                        val active=host.tick(.04f,Input(action=2))!!
                        await { guest.frame==active }
                        val lane=active.work!!.world.siege!!.lanes.indexOfFirst { it.hp>0 }
                        guest.controls=Input(ready=true,pass=4+lane)
                        await {
                            host.tick(.01f,Input(action=2))
                            guest.frame?.work?.world?.siege?.shots?.get(1)?.lane==lane
                        }
                        val synced=host.tick(.03f,Input(action=2))!!
                        await { guest.frame==synced }
                    } else if(m==STAGE || m==FLOOR7) {
                        guest.controls=Input(ready=true,pass=1)
                        await {
                            host.tick(.01f,Input(action=1))
                            guest.frame?.players?.first { it.id==1 }?.ability?.let { it>0f }==true
                        }
                    }
                    assertTrue(guest.error.isEmpty())
                }
            }
        }
    }
    // Only movement and the same edge-triggered buttons available in the HUD.
    private fun clear(m:Mission) {
        val a=Archive(m)
        var actions=0
        var dodge=0
        var jumping=false
        for(frame in 0..4800) {
            val s=a.snapshot()
            val p=s.players.first()
            val w=s.work!!
            if(s.won) {
                assertTrue(w.world.complete)
                return
            }
            var goal=w.destination(p)
            var tap=s.prompt(0)!=null
            var sprint=true
            if(m==ANOMALY && w.progress==7) {
                val i=(0..2).maxBy { w.bars(it) }
                goal=w.floor.stations[i].front
                tap=w.near(p,true)==i
            }
            if(m==FORT) {
                val index=when {
                    w.world.towers.all { it==2 } -> 5
                    w.hands[0]==0 -> 3
                    else -> w.world.towers.indices.minBy { w.world.towers[it] }
                }
                goal=w.floor.stations[index].front
                tap=tap && w.near(p,true)==index
                w.world.siege?.let { siege ->
                    val target=siege.lanes.indices.filter { siege.lanes[it].hp>0 }.minByOrNull { siege.lanes[it].z }
                    if(target!=null && siege.shots[0].reload<=0) dodge=(dodge/4+1)*4+target
                }
            }
            if(m==ORBIT) {
                sprint=false
                if(!jumping && p.altitude==0f) { tap=true;jumping=true }
                else tap=false
                if(p.altitude>0f) jumping=false
            }
            if(m==FLOOR7 && w.phase in 1.54f..1.61f) dodge++
            if(m==NIGHT && s.prompt(0)=="Hide") tap=false
            if(m==STAGE) {
                if(w.barNear(p.pos,1.35f) && p.ability<=0 && !tap) dodge++
                for(i in 0..2) {
                    val d=w.spot(i).z-p.pos.z
                    if(d in 1.5f..2f && abs(w.copy(timer=w.timer+.35f).spot(i).x-p.pos.x)<1.8f) goal=p.pos
                }
            }
            val next=if(m==ORBIT) goal else w.floor.next(p.pos,goal,true)
            val v=next-p.pos
            if(tap) actions++
            val wait=(goal-p.pos).length()<.18f || (tap && m!=ORBIT)
            a.update(.05f,mapOf(0 to Input(if(wait) Pos() else Pos(0f,1f),atan2(v.x,v.z),
                run=sprint,action=actions,pass=dodge)))
        }
        fail("Could not finish $m, player=${a.snapshot().players.first()} state=${a.snapshot().work}")
    }
    @Test fun ventsAndReactor()=clear(SYSTEM)
    @Test fun bridgeAndBothRescues()=clear(RESCUE)
    @Test fun movingPlatformsAndJump()=clear(ORBIT)
    @Test fun inspectAndFlag()=clear(ANOMALY)
    @Test fun stageAndExit()=clear(STAGE)
    @Test fun windClocksAndEscape()=clear(NIGHT)
    @Test fun upgradeDefensesAndHold()=clear(FORT)
    @Test fun guardianAndPortal()=clear(FLOOR7)
    // A clean test driver: pure-pursuit steering to a lookahead point, drifting around
    // barricades and braking for bends by the same rules the player gets.
    private fun botInput(p:Explorer):Input {
        val look=4f+.42f*p.pace
        val ts=p.travel+look
        var lane=0f
        for((at,l) in raceObstacles) {
            var ds=(at-p.travel)%LAP
            if(ds<0f) ds+=LAP
            if(ds<3f) ds+=LAP
            if(ds>6f && ds<34f) { lane=(if(l>0f) -1f else 1f)*1.15f;break }
        }
        val q=Track.point(ts,lane)
        var err=atan2(q.x-p.pos.x,q.z-p.pos.z)-p.yaw
        while(err>PI.toFloat()) err-=2f*PI.toFloat()
        while(err<-PI.toFloat()) err+=2f*PI.toFloat()
        val steer=(err*2.6f).coerceIn(-1f,1f)
        var brake=false
        var scan=0f
        val stopdist=p.pace*p.pace/(2f*RACE_BRAKE)*1.15f+2f
        while(scan<stopdist) {
            val k=abs(Track.curvature(p.travel+scan)).coerceAtLeast(1e-4f)
            val vmax=sqrt(RACE_TURN*.82f/k)
            val vallow=sqrt(vmax*vmax+2f*RACE_BRAKE*.85f*scan)
            if(vallow<p.pace-.3f) { brake=true;break }
            scan+=1.5f
        }
        return Input(Pos(steer,0f),run=brake)
    }
    // Press Drive once, then feed the steering bot until the race ends.
    private fun drive(a:Archive,maxSeconds:Int=60,steer:(Scene)->Input={botInput(it.players.first())}):Scene {
        val s0=a.update(1f/60f,mapOf(0 to Input(action=1)))
        var scene=s0
        val frames=maxSeconds*60
        for(i in 1..frames) {
            scene=a.update(1f/60f,mapOf(0 to steer(scene)))
            if(scene.won) return scene
        }
        return scene
    }
    @Test fun oneShanghaiLapFromGrid() {
        val a=Archive(RACE)
        // The reference bot laps Shanghai in about 137 s; 170 s covers it with a wide margin.
        val s=drive(a,170)
        assertTrue("race should finish",s.won)
        val p=s.players.first()
        val race=s.work!!.race
        assertEquals(1,LAPS)
        assertTrue("one full lap",p.travel>=LAPS*LAP)
        assertTrue("within gold target: %.2f".format(race.finishTime[0]),race.finishTime[0] in .1f..TARGET_GOLD)
        assertEquals(0,race.hits[0])
        assertEquals(LAPS,race.laps[0])
        assertEquals(LAPS,race.cleanLaps[0])
        // A single lap is both the best and the last lap.
        assertTrue(race.bestLap[0]>0f && race.lastLap[0]>0f)
        assertEquals(race.lastLap[0],race.bestLap[0],0.001f)
        assertTrue(race.currentLapTime(0,s.work!!.timer)==0f)
        assertEquals(listOf(0),race.order)
        assertEquals(0,s.work!!.world.winner)
        assertTrue(s.work!!.world.complete)
        assertEquals("Gold",medalFor(race.finishTime[0]))
        // The steering bot never needed the walls: no barrier contact along the way.
        assertTrue(race.finishTime[0]<TARGET_GOLD)
    }
    @Test fun idleDriverDoesNotFinishOrEarnCleanLaps() {
        val a=Archive(RACE)
        val s=drive(a,45) { Input() }
        assertFalse(s.won)
        val p=s.players.first()
        val race=s.work!!.race
        assertTrue("idle car should not complete a lap, travel=%.1f".format(p.travel),p.travel<LAP)
        assertEquals(0,p.lapsDone())
        assertEquals(0,race.cleanLaps[0])
        assertEquals(0,race.laps[0])
        assertEquals(0f,race.finishTime[0],0f)
        assertTrue("idle car keeps scraping walls",race.hits[0]>0)
        assertTrue(race.order.isEmpty())
    }
    @Test fun brakingSlowsTheCarForCorners() {
        val a=Archive(RACE)
        var s=a.update(1f/60f,mapOf(0 to Input(action=1)))
        repeat(120) { s=a.update(1f/60f,mapOf(0 to Input())) }
        val fast=s.players.first()
        assertTrue("auto-throttle reaches speed, pace=${fast.pace}",fast.pace>14f)
        assertTrue(fast.travel in 15f..30f)
        var brakes=0
        repeat(90) { s=a.update(1f/60f,mapOf(0 to Input(run=true))) }
        val stopped=s.players.first()
        assertEquals(0f,stopped.pace,0.01f)
        assertTrue("braked inside the straight",stopped.travel<42f)
        assertTrue("brake cost distance",stopped.travel-fast.travel<fast.pace)
        assertEquals(0f,s.work!!.race.finishTime[0],0f)
        // Releasing Brake brings the throttle back.
        repeat(30) { brakes++;s=a.update(1f/60f,mapOf(0 to Input())) }
        assertTrue(s.players.first().pace>3f && brakes==30)
    }
    @Test fun wallsCostSpeedAndCountAsHits() {
        // Barrier: a car placed past the measured road edge at 20 m is pushed back and penalised once.
        val lim=Track.half(20f)-CAR_HALF
        val edge=Track.point(20f,lim+.6f)
        val walled=Explorer(0,edge,yaw=Track.yaw(20f),pace=12f,travel=20f)
        val tick=stepCar(walled,Input(Pos(1f,0f)),1f/60f,emptyList())
        assertEquals(1,tick.hits)
        val (_,lat)=Track.project(tick.car.pos,20f)
        assertTrue("clamped inside barriers, lateral=$lat",abs(lat)<=lim+.02f)
        assertTrue("hit costs speed, pace=${tick.car.pace}",tick.car.pace<12f*.8f)
        assertTrue(tick.car.grace>0f)
        // Scraping within the cooldown does not count a new hit every frame.
        val scrape=stepCar(tick.car,Input(Pos(1f,0f)),1f/60f,emptyList())
        assertEquals(0,scrape.hits)
        // The Shanghai circuit runs without barricades on the road.
        assertTrue(raceObstacles.isEmpty())
    }
    @Test fun raceRecordsLapsOrderAndMedals() {
        var r=Race()
        r=r.addHits(0,2)
        assertEquals(2,r.hits[0]);assertEquals(2,r.lapHits[0])
        // Car 0: lap 1 with a hit (16.0 s), lap 2 clean (14.5 s).
        r=r.completeLap(0,16f,16f,clean=false)
        assertEquals(0,r.cleanLaps[0]);assertEquals(1,r.laps[0]);assertEquals(16f,r.bestLap[0]);assertEquals(0,r.lapHits[0])
        assertEquals(16f,r.lapStart[0])
        r=r.completeLap(0,30.5f,14.5f,clean=true)
        assertEquals(1,r.cleanLaps[0]);assertEquals(2,r.laps[0]);assertEquals(14.5f,r.bestLap[0]);assertEquals(14.5f,r.lastLap[0])
        assertEquals(30.5f,r.lapStart[0])
        r=r.finish(0,30.5f)
        assertEquals(30.5f,r.finishTime[0]);assertEquals(listOf(0),r.order)
        // Finishing twice never duplicates the order entry.
        assertEquals(listOf(0),r.finish(0,31f).order)
        r=r.finish(1,32f)
        assertEquals(listOf(0,1),r.order)
        assertEquals(32f,r.finishTime[1])
        val cars=listOf(Explorer(0,Pos()),Explorer(1,Pos()),Explorer(2,Pos(),travel=150f),Explorer(3,Pos(),travel=100f))
        assertEquals(1,r.position(0,cars));assertEquals(2,r.position(1,cars))
        assertEquals(3,r.position(2,cars));assertEquals(4,r.position(3,cars))
        assertEquals(0f,r.currentLapTime(0,40f));assertEquals(40f-r.lapStart[2],r.currentLapTime(2,40f))
        // Untouched slots stay neutral.
        assertEquals(0,r.laps[3]);assertEquals(0f,r.finishTime[3]);assertEquals(0f,r.bestLap[3])
        // Medal thresholds.
        assertTrue(TARGET_GOLD<TARGET_SILVER && TARGET_SILVER<TARGET_BRONZE)
        assertEquals("Gold",medalFor(TARGET_GOLD));assertEquals("Gold",medalFor(30f))
        assertEquals("Silver",medalFor(TARGET_GOLD+.01f));assertEquals("Silver",medalFor(TARGET_SILVER))
        assertEquals("Bronze",medalFor(TARGET_SILVER+.01f));assertEquals("Bronze",medalFor(TARGET_BRONZE))
        assertNull(medalFor(TARGET_BRONZE+.01f));assertNull(medalFor(0f))
        // Solo finish: the host sets the winner, completes the race and there is no co-op window.
        val solo=Archive(RACE).let { a -> drive(a,170) }.work!!
        assertTrue(solo.world.complete);assertEquals(0,solo.world.winner);assertEquals(0f,solo.race.endsAt,0f)
    }
    @Test fun trackIsTheShanghaiInternationalCircuit() {
        // 5.44 km Grand Prix loop: start line on the main straight, heading south-west down it.
        assertEquals(5442.52f,LAP,.6f)
        assertTrue("start ${Track.centre(0f)}",(Track.centre(0f)-Pos(84.23f,330.35f)).length()<.05f)
        assertTrue("start yaw ${Track.yaw(0f)}",abs(Track.yaw(0f)+1.341f)<.03f)
        // Road width comes from the survey: narrowest around 6.3 m half width, widest 9.8 m at the grid.
        assertTrue("half at start ${Track.half(0f)}",Track.half(0f) in 9.5f..10f)
        assertTrue("half at 535 m ${Track.half(535f)}",Track.half(535f) in 6f..6.6f)
        // Closed loop: the last sample flows back into the first without a jump.
        assertTrue((Track.centre(LAP-.1f)-Track.centre(LAP)).length()<.6f)
        assertEquals(Track.centre(0f),Track.centre(LAP))
        assertEquals(Track.centre(30f),Track.centre(30f+LAP))
        // The tightest turn is the T14 hairpin (about 7.6 m radius); curvature is smooth all the way round.
        var maxK=0f
        var prev=Track.curvature(-.5f)
        var s=0f
        while(s<LAP) {
            val c=Track.curvature(s)
            val k=abs(c)
            assertTrue("finite curvature at $s",k.isFinite() && k<.2f)
            if(k>maxK) maxK=k
            val jump=abs(c-prev)
            assertTrue("curvature jump at $s: $jump",jump<.02f)
            prev=c
            s+=.5f
        }
        assertTrue("min radius ${1f/maxK}",1f/maxK>7f && 1f/maxK<9f)
        // The circuit never overlaps itself: sections more than 100 m apart along the lap stay well separated.
        var minSep=Float.MAX_VALUE
        for(i in 0..128) for(j in 0..128) {
            val a=i*LAP/129f;val b=j*LAP/129f
            var ds=abs(a-b);if(ds>LAP/2f) ds=LAP-ds
            if(ds<100f) continue
            val d=(Track.centre(a)-Track.centre(b)).length()
            if(d<minSep) minSep=d
        }
        assertTrue("min separation $minSep",minSep>30f)
        // Steering right drifts the car toward positive lateral offset, left toward negative.
        val straight=Explorer(0,Track.point(10f,0f),yaw=Track.yaw(10f),pace=14f,travel=10f)
        val right=stepCar(straight,Input(Pos(1f,0f)),.2f,emptyList()).car
        val left=stepCar(straight,Input(Pos(-1f,0f)),.2f,emptyList()).car
        val (sr,lr)=Track.project(right.pos,10f);val (sl,ll)=Track.project(left.pos,10f)
        assertTrue("right steer gives positive lateral: $lr",lr>0f && lr>ll)
        assertTrue("left steer gives negative lateral: $ll",ll<0f)
        assertTrue("right steer also advances",sr>10f && sl>10f)
        assertTrue(right.wrongWay()==false && left.wrongWay()==false)
        // Turning around shows wrong way.
        assertTrue(right.copy(yaw=right.yaw+PI.toFloat()).wrongWay())
    }
    @Test fun afterHoursProtocolIsVersionedAndRejectsAliens() {
        assertTrue(RACE.extended)
        LocalRoom(true,test=true,mission=RACE).use { host ->
            host.start()
            val end=System.nanoTime()+3_000_000_000L
            while(host.invite.isEmpty()) {
                if(System.nanoTime()>=end) fail("No invite from host")
                Thread.sleep(10)
            }
            val pieces=host.invite.split(':','/')
            val port=pieces[1].toInt();val key=pieces[2].toInt()
            // A 2.19 build (old After Hours protocol) is refused cleanly instead of desyncing.
            java.net.Socket("127.0.0.1",port).use { s ->
                s.soTimeout=3000
                val out=java.io.DataOutputStream(s.getOutputStream())
                out.writeInt(0x434C0000+RACE.wire);out.writeInt(key);out.flush()
                val src=java.io.DataInputStream(s.getInputStream())
                val reply=try { src.readInt() } catch(_:java.io.IOException) { -1 }
                assertTrue(reply!=0x434C0000+RACE.wire && reply!=0x434C0100+RACE.wire)
            }
            // The 2.20 After Hours protocol completes the handshake and joins as player 2.
            java.net.Socket("127.0.0.1",port).use { s ->
                s.soTimeout=3000
                val out=java.io.DataOutputStream(s.getOutputStream())
                out.writeInt(0x434C0100+RACE.wire);out.writeInt(key);out.flush()
                val src=java.io.DataInputStream(s.getInputStream())
                assertEquals(0x434C0108,0x434C0100+RACE.wire)
                assertEquals(0x434C0108,src.readInt())
                assertEquals(1,src.readInt())
            }
            Thread.sleep(150)
            assertEquals(0,host.connectedGuests)
            assertTrue(host.error.isEmpty())
        }
    }
    @Test fun fallsResetToLastBeacon() {
        val a=Archive(ORBIT)
        repeat(22) { a.update(.05f,mapOf(0 to Input(Pos(0f,1f)))) }
        repeat(20) { a.update(.05f,emptyMap()) }
        assertEquals(0,a.snapshot().players.first().checkpoint)
        assertEquals(0f,a.snapshot().players.first().altitude,0f)
    }
    @Test fun blockedBridgeCannotBeBypassed() {
        val a=Archive(RESCUE)
        repeat(100) { i -> a.update(.05f,mapOf(0 to Input(if(i<12) Pos(1f,0f) else Pos(0f,1f)))) }
        assertTrue(a.snapshot().players.first().pos.z<7f)
    }
    @Test fun unguardedWavesAllowRebuilding() {
        var w=Work(FORT,fault=true)
        repeat(230) { w=w.simulate(.1f) }
        assertFalse(w.fault)
        assertFalse(w.done)
        assertEquals(3,w.world.armor)
    }
    @Test fun patrolAndSpotlightResetPlayers() {
        for(m in listOf(NIGHT,STAGE)) {
            val w=Work(m)
            val e=Explorer(0,if(m==NIGHT) w.phantom else w.spot(0))
            val (first,contact)=w.traverse(e,e,false,.01f)
            if(m==STAGE) {
                assertEquals(0f,contact.grace,0f)
                assertTrue(contact.exposure>0f)
            }
            val (after,player)=if(m==STAGE) first.traverse(contact.copy(exposure=.99f),contact,false,.02f) else first to contact
            assertTrue(player.grace>0 && after.notice>0)
        }
    }
}
