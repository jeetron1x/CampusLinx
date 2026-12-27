package com.campuslinx.unofficial.portal

import kotlin.random.Random

internal object RefreshPolicy {
    private const val MINUTE = 60_000L
    fun normal(random: Random = Random.Default) = 15 * MINUTE + random.nextLong(5 * MINUTE)
    fun resume(random: Random = Random.Default) = random.nextLong(120_000L)
    fun failure(count: Int, random: Random = Random.Default): Long {
        val base = (MINUTE shl (count - 1).coerceIn(0, 5)).coerceAtMost(25 * MINUTE)
        return base + random.nextLong(base / 5)
    }
    fun manualAllowed(now: Long, last: Long) = last == 0L || now < last || now - last >= 30_000L
}
