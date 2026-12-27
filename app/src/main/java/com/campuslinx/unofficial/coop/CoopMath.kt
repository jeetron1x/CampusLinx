package com.campuslinx.unofficial.coop

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/**
 * Pure rules math for the co-op friends / parties / weekly raid feature. No Android or
 * Firebase types here so it can be unit-tested on the JVM. The same limits are enforced
 * again by the Firestore security rules (outputs/firestore.rules).
 */
object CoopMath {
    const val MAX_MEMBERS = 5
    const val HITS_PER_MEMBER = 8
    const val MAX_HITS_PER_DAY = 4
    const val FOCUS_MINUTES = 25
    const val INVITE_MINUTES = 10
    const val CODE_LENGTH = 8

    /** No 0/O/1/I so codes are easy to read out loud. Matches the rules' [A-Z2-9]{8}. */
    const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** A week ends Sunday midnight India time, so a week runs Sunday .. Saturday (IST dates). */
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    fun newCode(random: Random = Random.Default): String =
        buildString(CODE_LENGTH) { repeat(CODE_LENGTH) { append(CODE_CHARS[random.nextInt(CODE_CHARS.length)]) } }

    fun isCode(value: String): Boolean = value.length == CODE_LENGTH && value.all { it in CODE_CHARS }

    /** What the user typed / scanned -> the 8-char code form (upper case, no spaces or dashes). */
    fun normalizeCode(input: String): String =
        input.uppercase().filter { it in 'A'..'Z' || it in '2'..'9' || it == '0' || it == '1' || it == 'O' || it == 'I' }.take(CODE_LENGTH)

    fun istDay(instant: Instant = Instant.now()): String = instant.atZone(IST).toLocalDate().toString()

    /** Sunday that starts the week containing [day]. */
    fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

    /** Saturday that ends the week starting on [start] (Sunday 00:00 IST is the boundary). */
    fun weekEnd(start: LocalDate): LocalDate = start.plusDays(6)

    /** (weekStart, weekEnd) as yyyy-MM-dd IST strings for the week containing [instant]. */
    fun weekRange(instant: Instant = Instant.now()): Pair<String, String> {
        val start = weekStart(instant.atZone(IST).toLocalDate())
        return start.toString() to weekEnd(start).toString()
    }

    /** Milliseconds until the week ends (next Sunday 00:00 IST). 0 once it has ended. */
    fun millisLeftInWeek(instant: Instant = Instant.now()): Long {
        val today = instant.atZone(IST).toLocalDate()
        val nextSunday = weekStart(today).plusDays(7).atStartOfDay(IST).toInstant()
        return (nextSunday.toEpochMilli() - instant.toEpochMilli()).coerceAtLeast(0L)
    }

    fun isWeekOver(weekEnd: String, instant: Instant = Instant.now()): Boolean = istDay(instant) > weekEnd

    /**
     * The instant a week whose last day is [weekEnd] (yyyy-mm-dd IST) ends: 00:00 IST the next day.
     * Stored on the party as `weekEndsAt` so the server rules can tell when the week is really over.
     * Returns 0 when [weekEnd] is not a valid date.
     */
    fun weekEndAtMillis(weekEnd: String): Long = runCatching {
        LocalDate.parse(weekEnd).plusDays(1).atStartOfDay(IST).toInstant().toEpochMilli()
    }.getOrDefault(0L)

    /** Boss health = 8 hits x party size. */
    fun bossHealth(partySize: Int): Int = HITS_PER_MEMBER * partySize.coerceIn(1, MAX_MEMBERS)

    fun hitsLeft(partySize: Int, hitsLanded: Int): Int = (bossHealth(partySize) - hitsLanded).coerceAtLeast(0)

    /** 1.0 = full health, 0.0 = defeated. */
    fun healthLeft(partySize: Int, hitsLanded: Int): Float {
        val total = bossHealth(partySize)
        return hitsLeft(partySize, hitsLanded).toFloat() / total
    }

    fun isDefeated(partySize: Int, hitsLanded: Int): Boolean = hitsLeft(partySize, hitsLanded) <= 0

    /** Hit document id: uid_date_number (n is 0..3, the hit's place in that person's day). */
    fun hitId(uid: String, day: String, n: Int): String = "${uid}_${day}_$n"

    fun isHitNumber(n: Int): Boolean = n in 0 until MAX_HITS_PER_DAY

    /** The next hit number for a person who already landed [todaysHits] hits today, or null after 4. */
    fun nextHitNumber(todaysHits: Int): Int? = if (todaysHits in 0 until MAX_HITS_PER_DAY) todaysHits else null

    /** How many missed hits to replay when the app reopens (at most 5). */
    fun replayLimit(unseen: Int): Int = unseen.coerceIn(0, 5)

    /** mm:ss left on a 25-minute focus session that started at [startedAtMillis]. */
    fun focusRemainingMillis(startedAtMillis: Long, nowMillis: Long): Long =
        (startedAtMillis + FOCUS_MINUTES * 60_000L - nowMillis).coerceAtLeast(0L)

    fun focusProgress(startedAtMillis: Long, nowMillis: Long): Float =
        ((nowMillis - startedAtMillis).toFloat() / (FOCUS_MINUTES * 60_000L)).coerceIn(0f, 1f)

    /** 5-minute ticks rung so far (1..5) for a running session. */
    fun focusTicks(startedAtMillis: Long, nowMillis: Long): Int =
        ((nowMillis - startedAtMillis) / (5 * 60_000L)).toInt().coerceIn(0, FOCUS_MINUTES / 5)

    fun formatClock(millis: Long): String {
        val total = (millis / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(total / 60, total % 60)
    }
}
