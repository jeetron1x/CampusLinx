package com.campuslinx.unofficial.data

import java.time.DayOfWeek
import java.time.LocalTime

/** One class read from a timetable photo the user imported. [day] is 1 = Monday .. 7 = Sunday. */
data class TimetableSlot(
    val day: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String,
    val room: String = "",
    val code: String = "",
) {
    val dayOfWeek: DayOfWeek get() = DayOfWeek.of(day.coerceIn(1, 7))

    /** Same shape Home already uses for Today's classes. */
    fun toClassSlot(): SampleData.ClassSlot = SampleData.ClassSlot(
        start = start,
        end = end,
        subject = subject,
        room = room,
        code = code,
    )
}

/** Plain-text storage for the imported timetable (SharedPreferences). Holds no portal data. */
object TimetableCodec {
    fun encode(slots: List<TimetableSlot>): String = slots
        .sortedWith(compareBy({ it.day }, { it.start }))
        .joinToString("\n") { s ->
            listOf(
                s.day.toString(),
                "%02d:%02d".format(s.start.hour, s.start.minute),
                "%02d:%02d".format(s.end.hour, s.end.minute),
                s.subject,
                s.room,
                s.code,
            ).joinToString("|") { it.replace('|', '/').replace('\n', ' ').trim() }
        }

    fun decode(raw: String): List<TimetableSlot> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<TimetableSlot>()
        for (line in raw.split('\n')) {
            val p = line.split('|')
            if (p.size < 4) continue
            val day = p[0].toIntOrNull()?.takeIf { it in 1..7 } ?: continue
            val start = parseTime(p[1]) ?: continue
            val end = parseTime(p[2]) ?: continue
            val subject = p[3].trim()
            if (subject.isEmpty() || end <= start) continue
            out.add(
                TimetableSlot(
                    day = day,
                    start = start,
                    end = end,
                    subject = subject,
                    room = p.getOrElse(4) { "" }.trim(),
                    code = p.getOrElse(5) { "" }.trim(),
                ),
            )
        }
        return out
    }

    private fun parseTime(s: String): LocalTime? {
        val p = s.trim().split(':')
        val h = p.getOrNull(0)?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        return runCatching { LocalTime.of(h, m) }.getOrNull()
    }
}
