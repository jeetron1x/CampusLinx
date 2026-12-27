package com.campuslinx.unofficial.data

import java.time.LocalTime
import kotlin.math.abs

/** A line of text found in the timetable photo, with its box in pixels. */
data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val cx: Float get() = (left + right) / 2f
    val cy: Float get() = (top + bottom) / 2f
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * Turns the text lines read from a timetable photo into classes.
 *
 * Two shapes are understood:
 *  - a grid: day names across the top and time rows down the left (or days down the left and
 *    time columns across the top);
 *  - plain lines like "Mon 9:00-10:00 Data Structures | Room 204".
 *
 * The parser is deliberately forgiving: it never invents a class, it just skips what it
 * cannot read. The preview screen lets the user check and fix the result before saving.
 */
object TimetableParser {

    private val DAY_WORD = Regex(
        "\\b(mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val DAY_ONLY = Regex(
        "^(mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\\.?$",
        RegexOption.IGNORE_CASE,
    )
    private val RANGE = Regex(
        "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\s*(?:-|–|—|−|to)\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?",
        RegexOption.IGNORE_CASE,
    )
    private val SINGLE_TIME = Regex("^(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?$", RegexOption.IGNORE_CASE)
    // The value is in a lookahead so two keywords in a row ("Lab Lab 4") are both seen as matches.
    private val ROOM_WORD = Regex(
        "\\b(room|laboratory|lab|class\\s*room|tutorial\\s*room|seminar\\s*hall|hall|lr)\\b\\s*[:\\-]?\\s*(?=([A-Za-z0-9][A-Za-z0-9\\-/]{0,12}))",
        RegexOption.IGNORE_CASE,
    )
    private val SKIP_CELL = Regex("^(break|lunch|recess|interval|gap|free|nil|n/?a|-|—|–)$", RegexOption.IGNORE_CASE)
    private val CODE_SUFFIX = Regex("\\s*\\(([A-Za-z0-9._-]{2,12})\\)\\s*$")

    // ------------------------------------------------------------------ public

    fun parse(lines: List<OcrLine>): List<TimetableSlot> {
        val clean = lines.mapNotNull { l ->
            val t = l.text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
            if (t.isEmpty()) null else l.copy(text = t)
        }
        if (clean.isEmpty()) return emptyList()
        val grid = parseGrid(clean)
        if (grid.isNotEmpty()) return grid.sortedWith(compareBy({ it.day }, { it.start }))
        return parseLines(clean).sortedWith(compareBy({ it.day }, { it.start }))
    }

    /** Text format used by the editable preview: one line per class, e.g. "Mon 09:00-10:00 Maths | Room 101". */
    fun formatLines(slots: List<TimetableSlot>): String = slots
        .sortedWith(compareBy({ it.day }, { it.start }))
        .joinToString("\n") { s ->
            val day = dayShort(s.day)
            val time = "%02d:%02d-%02d:%02d".format(s.start.hour, s.start.minute, s.end.hour, s.end.minute)
            buildString {
                append(day).append(' ').append(time).append(' ').append(s.subject)
                if (s.room.isNotBlank()) append(" | ").append(s.room)
                if (s.code.isNotBlank()) append(" (").append(s.code).append(')')
            }
        }

    fun parseText(text: String): List<TimetableSlot> {
        val lines = text.split('\n').mapIndexed { i, t -> OcrLine(t, 0, i * 10, 100, i * 10 + 9) }
        return parseLines(lines).sortedWith(compareBy({ it.day }, { it.start }))
    }

    // ------------------------------------------------------------------ line-based

    private fun parseLines(lines: List<OcrLine>): List<TimetableSlot> {
        val out = ArrayList<TimetableSlot>()
        for (l in lines) {
            val text = l.text
            val ranges = RANGE.findAll(text).toList()
            val days = DAY_WORD.findAll(text).mapNotNull { dayValue(it.value) }.distinct().toList()
            if (ranges.isEmpty() || days.isEmpty()) continue
            ranges.forEachIndexed { i, m ->
                val start = toTime(m.groupValues[1].toIntOrNull() ?: return@forEachIndexed, m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: 0, m.groupValues[3].ifEmpty { null }) ?: return@forEachIndexed
                var end = toTime(m.groupValues[4].toIntOrNull() ?: return@forEachIndexed, m.groupValues[5].ifEmpty { "0" }.toIntOrNull() ?: 0, m.groupValues[6].ifEmpty { null }) ?: return@forEachIndexed
                if (end <= start) end = end.plusHours(12)
                if (end <= start) return@forEachIndexed
                val segEnd = ranges.getOrNull(i + 1)?.range?.first ?: text.length
                var rest = text.substring(m.range.last + 1, segEnd)
                // A day word may sit right after the time ("9:00-10:00 Mon Maths"): strip all day words.
                rest = DAY_WORD.replace(rest, " ").replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-', '|')
                val (subject, room, code) = splitSubjectRoom(rest)
                if (subject.isBlank()) return@forEachIndexed
                for (d in days) out.add(TimetableSlot(d, start, end, subject, room, code))
            }
        }
        return out
    }

    // ------------------------------------------------------------------ grid

    private fun parseGrid(lines: List<OcrLine>): List<TimetableSlot> {
        val dayAnchors = lines.filter { DAY_ONLY.matches(it.text) }
        if (dayAnchors.size < 2) return emptyList()
        val medianH = median(lines.map { it.height.toFloat() }).coerceAtLeast(8f)
        val tol = medianH * 0.75f

        // Days across the top (one row of day names).
        val rows = cluster(dayAnchors, { it.cy }, tol)
            .filter { c -> c.mapNotNull { dayValue(it.text) }.distinct().size >= 2 }
        val bestRow = rows.maxByOrNull { c -> c.mapNotNull { dayValue(it.text) }.distinct().size }
        if (bestRow != null) {
            val res = parseGridWith(lines, bestRow, across = true, tol = tol)
            if (res.isNotEmpty()) return res
        }

        // Days down the left (one column of day names).
        val cols = cluster(dayAnchors, { it.cx }, tol * 2.5f)
            .filter { c -> c.mapNotNull { dayValue(it.text) }.distinct().size >= 2 }
        val bestCol = cols.maxByOrNull { c -> c.mapNotNull { dayValue(it.text) }.distinct().size }
        if (bestCol != null) {
            val res = parseGridWith(lines, bestCol, across = false, tol = tol)
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    /**
     * Days are columns when [across] is true: the day axis is x (cx) and the time axis is y (cy).
     * Otherwise days are rows: the day axis is y and the time axis is x.
     */
    private fun parseGridWith(
        all: List<OcrLine>,
        dayAnchors: List<OcrLine>,
        across: Boolean,
        tol: Float,
    ): List<TimetableSlot> {
        val posDay: (OcrLine) -> Float = if (across) { l -> l.cx } else { l -> l.cy }
        val posTime: (OcrLine) -> Float = if (across) { l -> l.cy } else { l -> l.cx }

        val headerPos = median(dayAnchors.map(posTime))
        val days = dayAnchors
            .mapNotNull { a -> dayValue(a.text)?.let { d -> d to a } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.minBy { abs(posTime(it) - headerPos) } }
            .toList()
            .sortedBy { posDay(it.second) }
        if (days.size < 2) return emptyList()

        // Edges of the day cells along the day axis.
        val centers = days.map { posDay(it.second) }
        val gaps = centers.zipWithNext { a, b -> b - a }.filter { it > 0f }.sorted()
        val spacing = (gaps.getOrNull(gaps.size / 2) ?: (tol * 4f)).coerceAtLeast(tol * 2f)
        val edges = FloatArray(centers.size + 1)
        edges[0] = centers[0] - spacing / 2f
        for (i in 1 until centers.size) edges[i] = (centers[i - 1] + centers[i]) / 2f
        edges[centers.size] = centers[centers.size - 1] + spacing / 2f

        // Time labels sit in the header strip before the first day band: left of the first day
        // column when days are across the top, above the first day row when days are down the left.
        val timeAnchors = all.filter { l ->
            l !in dayAnchors && posDay(l) < edges[0] && parseTimeLabel(l.text) != null
        }.sortedBy { posTime(it) }
        if (timeAnchors.isEmpty()) return emptyList()

        val tCenters = timeAnchors.map(posTime)
        val tEdges = FloatArray(tCenters.size + 1)
        tEdges[0] = if (headerPos < tCenters[0]) (headerPos + tCenters[0]) / 2f else tCenters[0] - spacing / 2f
        for (i in 1 until tCenters.size) tEdges[i] = (tCenters[i - 1] + tCenters[i]) / 2f
        tEdges[tCenters.size] = Float.MAX_VALUE

        // Resolve the time of every row (single start times borrow the next row's start as their end).
        val times = ArrayList<Pair<LocalTime, LocalTime>>()
        for (i in timeAnchors.indices) {
            val label = parseTimeLabel(timeAnchors[i].text) ?: continue
            val start = label.first
            var end = label.second
            if (end == null) {
                val nextStart = timeAnchors.drop(i + 1).firstNotNullOfOrNull { parseTimeLabel(it.text)?.first }
                end = if (nextStart != null && nextStart > start) nextStart else start.plusHours(1)
            }
            times.add(start to end)
        }

        val out = ArrayList<TimetableSlot>()
        for (r in timeAnchors.indices) {
            val (start, end) = times.getOrNull(r) ?: continue
            val top = tEdges[r]
            val bottom = tEdges[r + 1]
            for (c in days.indices) {
                val day = days[c].first
                val left = edges[c]
                val right = edges[c + 1]
                val cell = all.filter { l ->
                    l !in dayAnchors && l !in timeAnchors &&
                        posDay(l) in left..right && posTime(l) in top..bottom
                }.sortedWith(compareBy({ posTime(it) }, { posDay(it) }))
                val text = cell.joinToString(" ") { it.text }.trim()
                if (text.length < 2 || SKIP_CELL.matches(text)) continue
                if (!text.any { it.isLetter() }) continue
                val (subject, room, code) = splitSubjectRoom(text)
                if (subject.isBlank()) continue
                out.add(TimetableSlot(day, start, end, subject, room, code))
            }
        }
        return out
    }

    // ------------------------------------------------------------------ helpers

    private fun dayValue(token: String): Int? {
        val t = token.trim().trim('.').lowercase()
        if (t.length < 3) return null
        return when (t.take(3)) {
            "mon" -> 1
            "tue" -> 2
            "wed" -> 3
            "thu" -> 4
            "fri" -> 5
            "sat" -> 6
            "sun" -> 7
            else -> null
        }
    }

    fun dayShort(day: Int): String = when (day) {
        1 -> "Mon"; 2 -> "Tue"; 3 -> "Wed"; 4 -> "Thu"; 5 -> "Fri"; 6 -> "Sat"; else -> "Sun"
    }

    fun dayLong(day: Int): String = when (day) {
        1 -> "Monday"; 2 -> "Tuesday"; 3 -> "Wednesday"; 4 -> "Thursday"; 5 -> "Friday"; 6 -> "Saturday"; else -> "Sunday"
    }

    private fun toTime(h: Int, m: Int, ampm: String?): LocalTime? {
        if (m !in 0..59) return null
        var hour = h
        val ap = ampm?.lowercase()?.replace(".", "")
        when (ap) {
            "pm" -> if (hour in 1..11) hour += 12
            "am" -> if (hour == 12) hour = 0
            else -> if (hour in 1..6) hour += 12 // college timetables run in the daytime: 1..6 means 13..18
        }
        if (hour !in 0..23) return null
        return LocalTime.of(hour, m)
    }

    private fun parseTimeLabel(text: String): Pair<LocalTime, LocalTime?>? {
        val t = text.trim().trim('|', '.', ',', ' ')
        RANGE.matchEntire(t)?.let { m ->
            val h1 = m.groupValues[1].toIntOrNull() ?: return null
            val m1 = m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: 0
            val h2 = m.groupValues[4].toIntOrNull() ?: return null
            val m2 = m.groupValues[5].ifEmpty { "0" }.toIntOrNull() ?: 0
            val start = toTime(h1, m1, m.groupValues[3].ifEmpty { null }) ?: return null
            var end = toTime(h2, m2, m.groupValues[6].ifEmpty { null }) ?: return null
            if (end <= start) end = end.plusHours(12)
            if (end <= start) return null
            return start to end
        }
        SINGLE_TIME.matchEntire(t)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: 0
            val start = toTime(h, min, m.groupValues[3].ifEmpty { null }) ?: return null
            return start to null
        }
        return null
    }

    /**
     * Splits "Data Structures Room 204" into ("Data Structures", "Room 204", "").
     * A trailing "(CODE)" (the editable preview format) becomes the third value.
     */
    private fun splitSubjectRoom(text: String): Triple<String, String, String> {
        var t = text.trim().trim(',', ';', '-', '|', ' ')
        if (t.isEmpty()) return Triple("", "", "")
        var code = ""
        CODE_SUFFIX.find(t)?.let { m ->
            code = m.groupValues[1]
            t = t.removeRange(m.range).trim().trim(',', ';', '-', '|', ' ')
        }
        if (t.isEmpty()) return Triple("", "", code)
        // Explicit "Subject | Room" or "Subject, Room 204 / Lab 3".
        val pipe = t.split('|')
        if (pipe.size == 2) return Triple(clean(pipe[0]), clean(pipe[1]), code)
        val comma = t.split(',')
        if (comma.size == 2 && comma[1].trim().length in 2..18) {
            return Triple(clean(comma[0]), clean(comma[1]), code)
        }
        // "Web Technologies Lab Lab 4" / "AI Lab Lab 2": the keyword can appear twice, so prefer
        // the occurrence followed by a number (a real room/lab number) and take the last one.
        val matches = ROOM_WORD.findAll(t).toList()
        val roomMatch = matches.lastOrNull { it.groupValues[2].firstOrNull()?.isDigit() == true } ?: matches.firstOrNull()
        roomMatch?.let { m ->
            val keyword = m.groupValues[1].lowercase()
            val value = m.groupValues[2]
            val room = when {
                keyword == "room" || keyword == "class room" || keyword == "tutorial room" -> "Room $value"
                keyword == "lab" || keyword == "laboratory" -> "Lab $value"
                keyword == "seminar hall" || keyword == "hall" -> "Hall $value"
                else -> "$keyword $value".replaceFirstChar { it.uppercase() }
            }
            // The match stops at the keyword; the value sits right after it (lookahead).
            val valueStart = t.indexOf(value, m.range.last + 1).let { if (it < 0) m.range.last + 1 else it }
            val rest = clean(t.removeRange(m.range.first, (valueStart + value.length).coerceAtMost(t.length)))
            if (rest.isBlank()) return Triple(clean(t.removeRange(m.range.first, (valueStart + value.length).coerceAtMost(t.length))), "", code)
            return Triple(rest, room, code)
        }
        return Triple(clean(t), "", code)
    }

    private fun clean(s: String): String = s.replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-', '|', ':', '.')

    private fun cluster(items: List<OcrLine>, coord: (OcrLine) -> Float, tol: Float): List<List<OcrLine>> {
        val sorted = items.sortedBy(coord)
        val out = ArrayList<MutableList<OcrLine>>()
        for (it in sorted) {
            val last = out.lastOrNull()
            if (last != null && abs(coord(it) - last.sumOf { l -> coord(l).toDouble() }.toFloat() / last.size) <= tol) {
                last.add(it)
            } else {
                out.add(mutableListOf(it))
            }
        }
        return out
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val s = values.sorted()
        return s[s.size / 2]
    }
}
