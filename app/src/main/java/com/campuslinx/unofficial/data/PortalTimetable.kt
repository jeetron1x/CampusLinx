package com.campuslinx.unofficial.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

/**
 * Turns the class timetable sent by the official portal into the same [TimetableSlot] list that
 * the photo import produces and that Home's "Today's classes" already reads.
 *
 * The portal's shape (`response.timeTableinfo`, from `studentstaffView/getstudent-timetable`):
 *
 *   {
 *     "TimetableList": [
 *       { "mon": [ { "Time": "9:00-10:00", "Subject": "…", "Faculty": "…", "Room": "…" } ],
 *         "tue": [ … ], "wed": [ … ], "thu": [ … ], "fri": [ … ], "sat": [ … ] }
 *     ],
 *     "Days": [ … ]          // the portal's own page ignores this and uses fixed Monday..Saturday columns
 *   }
 *
 * Each day value is a JSON array of cell objects, but a single object or a plain string is accepted
 * too. Real replies sometimes split one class into single-field objects side by side
 * (`{Time}`, `{Subject}`, `{Faculty}`, `{Room}`); those are merged back into one cell. The parser
 * only places a class when its Time can be understood as a clock range; the rest are counted in
 * [Result.skipped] so the screen can say so instead of silently losing them.
 */
object PortalTimetable {

    /** Day columns exactly as the portal's own template names them (Monday..Saturday; Sunday is read too). */
    private val DAY_KEYS = listOf(
        "mon" to 1, "tue" to 2, "wed" to 3, "thu" to 4, "fri" to 5, "sat" to 6, "sun" to 7,
    )

    // Minutes may be one digit: the real portal sends times like "08:0 AM to 09:0 AM".
    private val RANGE = Regex(
        "(\\d{1,2})(?:[:.](\\d{1,2}))?(?:[:.](\\d{1,2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\s*" +
            "(?:-|–|—|−|\\bto\\b)\\s*" +
            "(\\d{1,2})(?:[:.](\\d{1,2}))?(?:[:.](\\d{1,2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?",
        RegexOption.IGNORE_CASE,
    )

    /** Placeholder text the portal (or a clerk) puts in empty grid cells. */
    private val EMPTY_SUBJECT = Regex("^(break|lunch|recess|interval|gap|free|nil|n/?a|null|-+|—|–|\\.+)$", RegexOption.IGNORE_CASE)

    /** A trailing subject code in brackets: "Data Structures (CSE101)" -> code = "CSE101". */
    private val CODE_SUFFIX = Regex("\\s*\\(([A-Za-z0-9._-]{2,12})\\)\\s*$")

    /** Slots ready for Home, plus how many portal cells were left out because their Time was not readable. */
    data class Result(val slots: List<TimetableSlot>, val skipped: Int = 0)

    /** Parses the portal's `timeTableinfo` object. Never throws on odd shapes: unreadable cells are counted. */
    fun parse(timeTableInfo: JSONObject?): Result {
        if (timeTableInfo == null) return Result(emptyList())
        val rows = timeTableInfo.optJSONArray("TimetableList") ?: return Result(emptyList())
        val out = ArrayList<TimetableSlot>()
        var skipped = 0
        for (r in 0 until rows.length()) {
            val row = rows.optJSONObject(r) ?: continue
            for ((key, day) in DAY_KEYS) {
                val value = row.opt(key)?.takeUnless { it == JSONObject.NULL } ?: continue
                for (cell in cellsOf(value)) {
                    val subject = clean(cell.str("Subject"))
                    if (subject.isEmpty() || EMPTY_SUBJECT.matches(subject)) continue
                    val range = parseRange(cell.str("Time"))
                    if (range == null) {
                        skipped++
                        continue
                    }
                    val room = clean(cell.str("Room"))
                    val codeMatch = CODE_SUFFIX.find(subject)
                    val code = codeMatch?.groupValues?.get(1).orEmpty()
                    val name = if (codeMatch != null) subject.removeRange(codeMatch.range).trim() else subject
                    out.add(
                        TimetableSlot(
                            day = day,
                            start = range.first,
                            end = range.second,
                            subject = name.ifEmpty { subject },
                            room = room,
                            code = code,
                        ),
                    )
                }
            }
        }
        val sorted = out.distinct().sortedWith(compareBy({ it.day }, { it.start }, { it.end }, { it.subject }, { it.room }))
        return Result(sorted, skipped)
    }

    /**
     * Reads "9:00-10:00", "9.00 to 10.00", "2:00-3:00 PM", "09:00:00 - 10:00:00" into start/end times.
     * Hours 1..6 without AM/PM mean afternoon (13..18) because college timetables run in daytime; if the
     * end lands before the start, 12 hours are added (e.g. "11:30-12:30" stays as it is, "12:30-1:30" -> 13:30).
     */
    fun parseRange(text: String): Pair<LocalTime, LocalTime>? {
        val t = normalize(text.replace("&nbsp;", " ", ignoreCase = true))
            .replace(Regex(" +"), " ").trim().trim('|', ',', ';', ' ')
        if (t.isEmpty()) return null
        rangeOf(RANGE.matchEntire(t))?.let { return it }
        // The time may sit inside extra words ("Period 3: 9:00-10:00"). Prefer a part that clearly looks
        // like a clock time (has ":" or AM/PM) so something like "Period 1-2" is not taken for a range.
        val all = RANGE.findAll(t).toList()
        val pick = all.lastOrNull { it.value.contains(':') || it.value.contains('m', ignoreCase = true) }
        rangeOf(pick)?.let { return it }
        // Last resort: two stand-alone clock times with any words between them ("09:00 HRS 10:00").
        // A colon (or dot) after the hour is required so "Period 1-2" is never read as a time range.
        val clocks = CLOCK.findAll(t).take(2).toList()
        if (clocks.size < 2) return null
        val g1 = clocks[0].groupValues
        val g2 = clocks[1].groupValues
        val start = toTime(g1[1].toIntOrNull() ?: return null, g1[2].toIntOrNull() ?: 0, g1[4].ifEmpty { null }) ?: return null
        var end = toTime(g2[1].toIntOrNull() ?: return null, g2[2].toIntOrNull() ?: 0, g2[4].ifEmpty { null }) ?: return null
        if (end <= start) end = end.plusHours(12)
        if (end <= start) return null
        return start to end
    }

    private val CLOCK = Regex(
        "(?<![\\d.])(\\d{1,2})[:.](\\d{1,2})(?:[:.](\\d{1,2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?![a-z])",
        RegexOption.IGNORE_CASE,
    )

    private fun rangeOf(m: MatchResult?): Pair<LocalTime, LocalTime>? {
        if (m == null) return null
        val g = m.groupValues
        val h1 = g[1].toIntOrNull() ?: return null
        val m1 = g[2].ifEmpty { "0" }.toIntOrNull() ?: 0
        val ap1 = g[4].ifEmpty { null }
        val h2 = g[5].toIntOrNull() ?: return null
        val m2 = g[6].ifEmpty { "0" }.toIntOrNull() ?: 0
        val ap2 = g[8].ifEmpty { null }
        val start = toTime(h1, m1, ap1) ?: return null
        var end = toTime(h2, m2, ap2) ?: return null
        if (end <= start) end = end.plusHours(12)
        if (end <= start) return null
        return start to end
    }

    private fun toTime(h: Int, m: Int, ampm: String?): LocalTime? {
        if (m !in 0..59) return null
        var hour = h
        val ap = ampm?.lowercase()?.replace(".", "")
        when (ap) {
            "pm" -> if (hour in 1..11) hour += 12
            "am" -> if (hour == 12) hour = 0
            // College timetables run in the daytime: 1..6 without a marker means 13..18.
            else -> if (hour in 1..6) hour += 12
        }
        if (hour !in 0..23) return null
        return LocalTime.of(hour, m)
    }

    // ------------------------------------------------------------------ JSON cell reading

    /** Every cell inside a day value: an array of cells, a single object, or just a text. */
    private fun cellsOf(value: Any?): List<JCell> = when (value) {
        is JSONArray -> arrayCells(value)
        is JSONObject -> listOf(JCell(value))
        is String -> value.takeIf { it.isNotBlank() && it != "null" }?.let { listOf(textCell(it)) } ?: emptyList()
        else -> emptyList()
    }

    /**
     * Reads one day's array. The portal normally sends one complete object per class
     * (`{Time, Subject, Faculty, Room}`), but the real reply also splits a class into single-field
     * objects in sequence (`{Time}`, `{Subject}`, `{Faculty}`, `{Room}`) — one after another.
     * Partial objects are merged back into one cell; a field name that already appeared starts the
     * next class. Complete objects (2+ fields) are always cells on their own.
     */
    private fun arrayCells(arr: JSONArray): List<JCell> {
        val out = ArrayList<JCell>()
        var pending: JSONObject? = null
        fun flush() {
            pending?.let { out.add(JCell(it)) }
            pending = null
        }
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                null, JSONObject.NULL -> Unit
                is JSONObject -> when {
                    item.length() >= 2 -> {
                        flush()
                        out.add(JCell(item))
                    }
                    item.length() == 1 -> {
                        val key = item.keys().next()
                        val open = pending
                        if (open != null && open.has(key)) flush()
                        val target = if (open != null && pending === open) open else JSONObject().also { pending = it }
                        target.put(key, item.opt(key) ?: "")
                    }
                    else -> Unit // empty {} placeholder
                }
                is String -> if (item.isNotBlank() && item != "null") {
                    flush()
                    out.add(textCell(item))
                }
                else -> Unit
            }
        }
        flush()
        return out
    }

    /** A plain "9:00-10:00 Subject" string (not the usual shape, but cheap to accept). */
    private fun textCell(raw: String): JCell {
        val t = normalize(raw).replace(Regex(" +"), " ").trim()
        val m = RANGE.find(t)
        val time = m?.value.orEmpty()
        val rest = if (m != null) t.removeRange(m.range).trim(' ', '-', '|', ':', ',') else ""
        return JCell(time = time, subject = rest)
    }

    private class JCell(private val obj: JSONObject? = null, private val time: String = "", private val subject: String = "") {
        fun str(name: String): String = obj?.let { lookup(it, name) } ?: when (name.lowercase()) {
            "time" -> time
            "subject" -> subject
            else -> ""
        }
    }

    /** Case-insensitive field lookup; accepts scalar values only (a nested object/array reads as blank). */
    private fun lookup(obj: JSONObject, name: String): String {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!k.trim().equals(name, ignoreCase = true)) continue
            return when (val v = obj.opt(k)) {
                null, JSONObject.NULL -> ""
                is String -> v
                is Number, is Boolean -> v.toString()
                else -> ""
            }
        }
        return ""
    }

    private fun clean(s: String): String = normalize(s
        .replace("&nbsp;", " ", ignoreCase = true)
        .replace(Regex("<[^>]*>"), " "))
        .replace(Regex(" +"), " ")
        .trim()
        .let { if (it.equals("null", ignoreCase = true)) "" else it }

    /**
     * Makes portal text safe for the time regex: every Unicode space (non-breaking, narrow
     * no-break, thin, ideographic, ...) becomes a plain space, and invisible format characters
     * (zero-width space/joiner, BOM, bidi marks) and control characters are dropped.
     */
    internal fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            val type = Character.getType(c)
            when {
                c == ' ' -> sb.append(' ')
                c == '\t' || c == '\n' || c == '\r' -> sb.append(' ')
                Character.isWhitespace(c) || Character.isSpaceChar(c) -> sb.append(' ')
                Character.isISOControl(c) || type == Character.FORMAT.toInt() || type == Character.UNASSIGNED.toInt() -> Unit
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}
