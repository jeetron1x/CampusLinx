package com.campuslinx.unofficial.coop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.random.Random

class CoopMathTest {

    @Test fun newCodeIsEightAllowedChars() {
        val rnd = Random(42)
        repeat(200) {
            val code = CoopMath.newCode(rnd)
            assertEquals(8, code.length)
            assertTrue(code.all { it in CoopMath.CODE_CHARS })
            assertTrue(CoopMath.isCode(code))
        }
    }

    @Test fun codesExcludeConfusingCharacters() {
        listOf('0', 'O', '1', 'I').forEach { assertFalse(it in CoopMath.CODE_CHARS) }
    }

    @Test fun isCodeRejectsWrongShapes() {
        assertFalse(CoopMath.isCode("ABCD234"))   // 7 chars
        assertFalse(CoopMath.isCode("ABCD23456")) // 9 chars
        assertFalse(CoopMath.isCode("abcd2345"))  // lower case
        assertFalse(CoopMath.isCode("ABCD2340"))  // zero not allowed
        assertTrue(CoopMath.isCode("ABCD2345"))
    }

    @Test fun normalizeCodeCleansTypedInput() {
        assertEquals("ABCD2345", CoopMath.normalizeCode(" abcd-2345 "))
        assertEquals("ABCD2345", CoopMath.normalizeCode("ABCD 2345"))
    }

    @Test fun weekEndsSundayMidnightIndiaTime() {
        // Friday 25 Dec 2026 -> week started Sunday 20 Dec, ends Saturday 26 Dec.
        val fri = Instant.parse("2026-12-25T06:00:00Z")
        assertEquals("2026-12-20" to "2026-12-26", CoopMath.weekRange(fri))
        // Saturday 23:59 IST (18:29 UTC) is still the same week.
        assertEquals("2026-12-20" to "2026-12-26", CoopMath.weekRange(Instant.parse("2026-12-26T18:29:00Z")))
        // Sunday 00:00 IST (18:30 UTC) starts a new week.
        assertEquals("2026-12-27" to "2027-01-02", CoopMath.weekRange(Instant.parse("2026-12-26T18:30:00Z")))
        // A Sunday morning in IST.
        assertEquals("2026-12-27" to "2027-01-02", CoopMath.weekRange(Instant.parse("2026-12-27T03:00:00Z")))
    }

    @Test fun weekStartIsAlwaysSunday() {
        repeat(60) { offset ->
            val day = LocalDate.of(2026, 12, 1).plusDays(offset.toLong())
            val start = CoopMath.weekStart(day)
            assertEquals(java.time.DayOfWeek.SUNDAY, start.dayOfWeek)
            assertTrue(!start.isAfter(day))
            assertEquals(java.time.DayOfWeek.SATURDAY, CoopMath.weekEnd(start).dayOfWeek)
        }
    }

    @Test fun millisLeftInWeekCountsToSundayMidnightIst() {
        // Saturday 23:30 IST -> 30 minutes left.
        val sat = Instant.parse("2026-12-26T18:00:00Z")
        assertEquals(30 * 60_000L, CoopMath.millisLeftInWeek(sat))
        // Sunday 00:00 IST -> a full week (7 days) is left in the new week.
        val sun = Instant.parse("2026-12-26T18:30:00Z")
        assertEquals(7 * 24 * 3600_000L, CoopMath.millisLeftInWeek(sun))
    }

    @Test fun weekOverOnlyAfterSaturdayIst() {
        assertFalse(CoopMath.isWeekOver("2026-12-26", Instant.parse("2026-12-26T18:29:00Z")))
        assertTrue(CoopMath.isWeekOver("2026-12-26", Instant.parse("2026-12-26T18:30:00Z")))
    }

    @Test fun weekEndAtIsNextSundayMidnightIst() {
        // Week ending Saturday 26 Dec 2026 ends at Sunday 27 Dec 00:00 IST = 26 Dec 18:30 UTC.
        assertEquals(Instant.parse("2026-12-26T18:30:00Z").toEpochMilli(), CoopMath.weekEndAtMillis("2026-12-26"))
        // ... which is the same instant the local "week over" countdown reaches zero.
        val sat = LocalDate.of(2026, 12, 26)
        assertEquals(sat, CoopMath.weekEnd(CoopMath.weekStart(sat)))
        assertEquals("2026-12-20" to "2026-12-26", CoopMath.weekRange(Instant.parse("2026-12-26T18:29:59Z")))
        // a bad date never becomes a (dangerous) 1970 timestamp
        assertEquals(0L, CoopMath.weekEndAtMillis("not-a-day"))
        assertEquals(0L, CoopMath.weekEndAtMillis(""))
    }

    @Test fun nickIsSanitizedForCoop() {
        assertEquals("Tester", CoopPrefs.sanitizeNick("  Tester \n"))
        assertEquals("ab", CoopPrefs.sanitizeNick("a\u0000b"))
        assertEquals(20, CoopPrefs.sanitizeNick("x".repeat(40)).length)
        assertEquals("", CoopPrefs.sanitizeNick("   \n\t "))
    }

    @Test fun bossHealthIsEightHitsPerMember() {
        assertEquals(8, CoopMath.bossHealth(1))
        assertEquals(16, CoopMath.bossHealth(2))
        assertEquals(40, CoopMath.bossHealth(5))
        assertEquals(40, CoopMath.bossHealth(9)) // never more than 5 members
        assertEquals(1f, CoopMath.healthLeft(2, 0), 0.0001f)
        assertEquals(0.5f, CoopMath.healthLeft(2, 8), 0.0001f)
        assertEquals(0f, CoopMath.healthLeft(2, 16), 0.0001f)
        assertTrue(CoopMath.isDefeated(2, 16))
        assertFalse(CoopMath.isDefeated(2, 15))
        assertEquals(0, CoopMath.hitsLeft(2, 20))
    }

    @Test fun hitIdIsUidDayNumber() {
        assertEquals("abc123_2026-12-25_0", CoopMath.hitId("abc123", "2026-12-25", 0))
        assertEquals("abc123_2026-12-25_3", CoopMath.hitId("abc123", "2026-12-25", 3))
    }

    @Test fun maxFourHitsPerPersonPerDay() {
        assertTrue(CoopMath.isHitNumber(0))
        assertTrue(CoopMath.isHitNumber(3))
        assertFalse(CoopMath.isHitNumber(4))
        assertFalse(CoopMath.isHitNumber(-1))
        assertEquals(0, CoopMath.nextHitNumber(0))
        assertEquals(3, CoopMath.nextHitNumber(3))
        assertNull(CoopMath.nextHitNumber(4))
    }

    @Test fun replayAtMostFiveMissedHits() {
        assertEquals(0, CoopMath.replayLimit(0))
        assertEquals(3, CoopMath.replayLimit(3))
        assertEquals(5, CoopMath.replayLimit(5))
        assertEquals(5, CoopMath.replayLimit(12))
    }

    @Test fun focusSessionCountdownAndProgress() {
        val start = 1_000_000L
        val total = 25 * 60_000L
        assertEquals(total, CoopMath.focusRemainingMillis(start, start))
        assertEquals(0L, CoopMath.focusRemainingMillis(start, start + total))
        assertEquals(0L, CoopMath.focusRemainingMillis(start, start + total + 5000))
        assertEquals(0f, CoopMath.focusProgress(start, start), 0.0001f)
        assertEquals(0.5f, CoopMath.focusProgress(start, start + total / 2), 0.0001f)
        assertEquals(1f, CoopMath.focusProgress(start, start + total * 2), 0.0001f)
    }

    @Test fun focusTimerTicksEveryFiveMinutes() {
        val start = 0L
        val minute = 60_000L
        assertEquals(0, CoopMath.focusTicks(start, 4 * minute + 59_000))
        assertEquals(1, CoopMath.focusTicks(start, 5 * minute))
        assertEquals(2, CoopMath.focusTicks(start, 10 * minute))
        assertEquals(5, CoopMath.focusTicks(start, 25 * minute))
        assertEquals(5, CoopMath.focusTicks(start, 40 * minute))
    }

    @Test fun formatClockShowsMinutesAndSeconds() {
        assertEquals("25:00", CoopMath.formatClock(25 * 60_000L))
        assertEquals("04:05", CoopMath.formatClock(245_000L))
        assertEquals("00:00", CoopMath.formatClock(-5))
    }

    @Test fun istDayUsesIndiaDate() {
        // 18:29 UTC on 26 Dec is 23:59 IST on 26 Dec; 18:30 UTC is 00:00 IST on 27 Dec.
        assertEquals("2026-12-26", CoopMath.istDay(Instant.parse("2026-12-26T18:29:00Z")))
        assertEquals("2026-12-27", CoopMath.istDay(Instant.parse("2026-12-26T18:30:00Z")))
    }
}
