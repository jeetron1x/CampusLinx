package com.campuslinx.unofficial.adventure

import com.campuslinx.unofficial.coop.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ChroniclesTest {
    private val sat = LocalDate.parse("2026-12-26")
    private val sun = sat.plusDays(1)
    private val me = "me"
    private fun hit(id: String = me, n: Int = 0, day: LocalDate = sat) = RaidHitDoc(
        CoopMath.hitId(id, day.toString(), n), id, day.toString(), n, 0,
        day.atStartOfDay(CoopMath.IST).toInstant().toEpochMilli()
    )
    private val party = Party("p", me, listOf(me,"a","b","c").mapIndexed { i, s -> Player(s,s,i) },
        CoopMath.weekStart(sat).toString(), sat.toString(), null,null)
    private fun link(name: String, accepted: Boolean = true) =
        Friendship(name, listOf(me,name),me,accepted,me,0,name,1,1L)

    @Test fun hintSolvesEveryBoard() {
        for (state in 0..63) {
            var b = state
            repeat(6) { if (b != 63) b = Lanterns.press(b,Lanterns.hint(b)) }
            assertEquals(63,b)
        }
    }

    @Test fun everySkyIsPlayable() {
        repeat(365) {
            val moves = Lanterns.daily(sat.plusDays(it.toLong()))
            assertNotEquals(63,Lanterns.apply(63,moves))
        }
        realms.forEach { assertNotEquals(63,Lanterns.apply(63,it.solution)) }
    }

    @Test fun cannotSkipOrReplayRewards() {
        val j = Journal()
        assertEquals(j, j.solve(2,63,sat))
        assertEquals(j, j.solve(0,5,sat))
        val first = j.solve(0,63,sat)
        assertEquals(50, first.xp)
        assertEquals(first,first.solve(0,63,sun))
        assertEquals(0,first.stage)
        assertEquals(1,first.solve(1,63,sat).stage)
    }

    @Test fun fullTrailEvolvesAndPersists() {
        val j = realms.indices.fold(Journal(species=2)) { a,i -> a.solve(i,63,sat) }.wear(2)
        assertEquals(2,j.stage)
        assertEquals(4,j.level)
        assertEquals(12,j.dust)
        assertEquals(4,j.badges.count { it.second })
        assertEquals(j,decode(j.encode()))
    }

    @Test fun cosmeticsCannotOverspendOrChargeTwice() {
        assertEquals(Journal(),Journal().wear(1))
        val j = Journal().solve(0,63,sat).solve(1,63,sat).wear(1)
        assertEquals(0,j.dust)
        assertEquals(j,j.wear(0).wear(1))
        assertEquals(j,j.wear(2))
    }

    @Test fun dailyAndWeeklyQuestClaimsAreUnique() {
        val daily = realms.size
        var j = Journal().solve(daily,63,sat)
        assertEquals(j,j.solve(daily,63,sat))
        val id = j.quests(sat)[1].prize.id
        assertEquals(j,j.claim(id,sat))
        j = j.solve(daily,63,sat.minusDays(1)).solve(daily,63,sat.minusDays(2))
        assertEquals(j,j.claim(id,sun))
        val end = j.claim(id,sat)
        assertEquals(120,end.xp)
        assertEquals(end,end.claim(id,sat))
        assertEquals(0,end.quests(sun)[1].count)
    }

    @Test fun rejectPendingInvalidAndDuplicateHits() {
        val h = hit()
        val hits = listOf(h,h,h.copy(atMillis=0),hit(n=4),hit(day=sun),hit(n=1).copy(id="bad"),
            hit(n=2).copy(atMillis=hit(day=sun).atMillis),hit(n=3).copy(atMillis=0))
        assertEquals(listOf(h),confirmed(hits,sat))
        assertTrue(confirmed(listOf(h),sun).isEmpty())
    }

    @Test fun raidXpAndClaimsCountOnlyOwnSlots() {
        val hits = (0..3).map { hit(n=it) } + hit("a")
        val j = Journal().credit(hits,me,sat)
        assertEquals(100,j.xp)
        assertEquals(j,j.credit(hits,me,sat))
        val claimed = j.quests(sat).fold(j) { a,q -> a.claim(q.prize.id,sat) }
        assertEquals(195,claimed.xp)
        assertEquals(0,claimed.quests(sun).last().count)
        assertEquals(195,claimed.credit(hits,me,sun).xp)
    }

    @Test fun excludeStrangersPendingAndOutsiders() {
        val links = listOf(link("a"),link("b",false),link("outsider"))
        val hits = listOf(hit("a"),hit("a"),hit("b"),hit("c"))
        val rows = standings(me,party,links,hits,sat)
        assertEquals(listOf("a",me),rows.map { it.player.uid })
        assertEquals(listOf(20,0),rows.map { it.glory })
        assertTrue(standings("outsider",party,links,hits,sat).isEmpty())
        assertTrue(standings(me,party,links,hits,sun).isEmpty())
    }

    @Test fun tieDisplayOrderIsStable() {
        val links = listOf(link("b"),link("a"))
        assertEquals(listOf("a","b",me),standings(me,party,links,emptyList(),sat).map { it.player.uid })
    }

    @Test fun questionsHaveOneCorrectChoice() {
        repeat(365) { seed -> spirits.indices.forEach { id -> repeat(3) { round ->
            val q=problem(id,round,seed)
            assertEquals(3,q.choices.distinct().size)
            assertEquals(1,q.choices.count { it==q.answer })
        } } }
    }

    @Test fun firstCaptureAndDailyLimitPersist() {
        val one=Journal().capture(1,sat)
        assertEquals(35,one.xp)
        assertEquals(one,decode(one.encode()).capture(1,sat))
        val two=one.capture(1,sun)
        assertEquals(45,two.xp)
        assertEquals(2,two.catches[1])
        assertEquals(two,two.capture(-1,sun))
    }

    @Test fun fieldGuideUnlocksBadgeAndQuest() {
        val j=spirits.indices.fold(Journal()) { a,i -> a.capture(i,sat) }
        assertTrue(j.badges.last().second)
        assertEquals(j,decode(j.encode()))
        val quest=j.quests(sat).last()
        assertEquals(j.xp+40,j.claim(quest.prize.id,sat).xp)
        assertEquals(0,j.quests(sun).last().count)
    }

    private val campus by lazy { Campus(java.io.File("src/main/assets/iter.txt").readText()) }

    @Test fun everyDoorHasWalkableSpawnAndDistinctRoom() {
        assertEquals(16,campus.doors.size)
        assertEquals(16,campus.doors.keys.map { it.title }.distinct().size)
        campus.doors.forEach { (building,door) ->
            assertTrue(building.title,campus.legal(door))
            assertEquals(building,campus.doors.minByOrNull { (it.value-door).length() }!!.key)
        }
        assertTrue((campus.doors.entries.single { it.key.title=="Central Library" }.value-plaza).length()<17)
    }
    @Test fun analogAccelerationBrakesAndIgnoresSmallDrift() {
        val rest=Point(0f,0f)
        assertEquals(rest,accelerate(rest,Point(.08f,0f),.016f))
        val v=accelerate(rest,Point(1f,0f),.016f)
        assertTrue(v.x>0 && v.x<1 && v.y==0f)
        assertTrue(accelerate(v,rest,.016f).length()<v.length())
        assertEquals(accelerate(rest,Point(1f,0f),.032f).x,accelerate(v,Point(1f,0f),.016f).x,.0001f)
    }
    @Test fun pondBlocksPlayerButBridgeAndParkStopsAreWalkable() {
        assertTrue(campus.legal(south))
        for((name,p) in gardens) assertTrue(name,campus.legal(p))
        assertFalse(campus.legal(lake+Point(0f,9f)))
        for(i in -35..35) assertTrue(campus.legal(lake+Point(i.toFloat(),0f)))
        val p=campus.move(lake,Point(-.8660254f,.5f),22f)
        assertTrue(campus.legal(p) && p.y<=lake.y+3.2f)
    }
    @Test fun furnitureIsSolidButAisleOpen() {
        val seat=Point(39f,44f)
        assertEquals(seat,roomStep(seat,Point(-3f,0f)))
        var p=Point(50f,97f)
        repeat(90) { p=roomStep(p,Point(0f,-1f)) }
        assertEquals(Point(50f,26f),p)
    }
    @Test fun visitOnlyPaysOnceAfterReload() {
        val j=Journal().visit("Central Library")
        assertEquals(15,j.xp)
        assertEquals(j,decode(j.encode()).visit("Central Library"))
    }

    @Test fun mapAndBossPositionsAreValid() {
        assertEquals(14,campus.buildings.size)
        assertTrue(campus.legal(plaza))
        assertTrue(spirits.any { it.within(plaza.x,plaza.y) })
        spirits.forEach { assertTrue(it.name,campus.legal(Point(it.x,it.y))) }
    }
    @Test fun cannotWalkIntoLibraryOrOffCampus() {
        assertFalse(campus.legal(Point(80f,284f)))
        assertFalse(campus.legal(Point(0f,0f)))
        val end=campus.move(plaza,Point(0f,-1f),75f)
        assertTrue(end!=plaza)
        assertTrue(campus.legal(end))
        assertTrue(end.y>285f)
    }
    @Test fun allBossesAccessibleFromSpawn() {
        val queue=java.util.ArrayDeque<Point>()
        val seen=hashSetOf<Point>()
        val left=spirits.toMutableList()
        queue.add(plaza)
        while(queue.isNotEmpty() && left.isNotEmpty()) {
            val p=queue.removeFirst()
            if(!seen.add(p)||!campus.legal(p)) continue
            left.removeAll { it.within(p.x,p.y) }
            for(d in listOf(Point(2f,0f),Point(-2f,0f),Point(0f,2f),Point(0f,-2f))) {
                if(campus.legal(p+d*.5f)) queue.add(p+d)
            }
        }
        assertTrue(left.toString(),left.isEmpty())
    }
}
