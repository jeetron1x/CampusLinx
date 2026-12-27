package com.campuslinx.unofficial.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Turns the attendance rows sent by the official portal (`getstudentattendancedetail` ->
 * `studentattendancelist`) into the same [SampleData.SubjectAttendance] list the Attendance tab and
 * Home already draw, so real portal numbers can replace the sample ones without changing the UI.
 *
 * Field names seen in the portal's grid rows (case-insensitive, may differ between batches):
 *   "Subjectname"/"Subjectdesc"/"Subjectcode"  -> subject name / code
 *   "Totalclass" = "34/41"                     -> present / total classes
 *   "Attendanceperc" = "82.93"                 -> attendance percentage (used only as a fallback)
 * Rows without a readable total are skipped instead of showing a made-up number.
 */
object PortalAttendance {

    private val TITLE_KEYS = listOf(
        "subjectname", "subjectdesc", "subjectdescription", "paperdesc", "papername",
        "subject", "coursename", "papershortname", "subjecttitle", "componentname", "subjectcode",
    )
    private val CODE_KEYS = listOf("subjectcode", "subject_code", "coursecode", "papercode", "subjectcd")
    private val PAIR = Regex("(\\d{1,3})\\s*/\\s*(\\d{1,3})")

    /** Live attendance for one registration (the current term's rows). */
    class Summary(val subjects: List<SampleData.SubjectAttendance>) {
        val overallPresent: Int get() = subjects.sumOf { it.present }
        val overallTotal: Int get() = subjects.sumOf { it.total }
        val overallPercent: Double get() = if (overallTotal == 0) 0.0 else overallPresent * 100.0 / overallTotal
        val subjectsBelow75: Int get() = subjects.count { !it.isSafe }
        val overallCanMiss: Int get() =
            if (overallTotal == 0 || overallPercent < 75.0) 0 else (overallPresent * 4) / 3 - overallTotal
        val overallMustAttend: Int get() =
            if (overallTotal == 0 || overallPercent >= 75.0) 0 else maxOf(0, 3 * overallTotal - 4 * overallPresent)
        val isSunlit: Boolean get() = subjectsBelow75 == 0
    }

    val Empty = Summary(emptyList())

    fun summary(rows: JSONArray?): Summary = Summary(parseRows(rows))

    /** One [SampleData.SubjectAttendance] per readable row; order follows the portal's rows. */
    fun parseRows(rows: JSONArray?): List<SampleData.SubjectAttendance> {
        if (rows == null) return emptyList()
        val out = ArrayList<SampleData.SubjectAttendance>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            parseRow(row)?.let { out.add(it) }
        }
        return out
    }

    fun parseRow(row: JSONObject): SampleData.SubjectAttendance? {
        val map = LinkedHashMap<String, String>()
        val keys = row.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = scalarText(row.opt(k))
            if (v.isNotEmpty()) map[k] = v
        }
        if (map.isEmpty()) return null
        val name = TITLE_KEYS.firstNotNullOfOrNull { key -> value(map, key) } ?: return null
        val cleanName = clean(name)
        if (cleanName.isEmpty()) return null
        val code = CODE_KEYS.firstNotNullOfOrNull { key -> value(map, key) }
            .orEmpty()
            .let { clean(it) }
            .takeIf { !it.equals(cleanName, ignoreCase = true) }
            .orEmpty()

        var present: Int? = null
        var total: Int? = null

        // 1) "34/41" style text, usually under Totalclass / Totalclasses / Attended.
        for ((k, v) in map) {
            val kl = k.lowercase()
            if (!(kl.contains("class") || kl.contains("attend") || kl.contains("total") || kl.contains("present"))) continue
            val m = PAIR.find(v) ?: continue
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = m.groupValues[2].toIntOrNull() ?: continue
            if (b in a..400 && a in 0..b) {
                present = a
                total = b
                break
            }
        }
        // 2) Separate present / total columns.
        if (present == null || total == null) {
            val p = firstInt(map, "presentclass", "classpresent", "presentcount", "present", "attended", "attendedclass", "totalpresent")
            val t = firstInt(map, "totalclass", "totalclasses", "classestotal", "totalcount", "conducted", "total", "totalattendance", "attendancetotal")
            // Keep whichever column is present; the other may be rebuilt from the percentage below.
            if (p != null) present = p
            if (t != null) total = t
        }
        // 3) Percentage + one of the two numbers.
        val percent = percentOf(map)
        if (percent != null) {
            if (present == null && total != null && total > 0) {
                present = (percent * total / 100.0).roundToInt().coerceIn(0, total)
            } else if (total == null && present != null && percent > 0.0) {
                total = (present * 100.0 / percent).roundToInt().let { t ->
                    if (t in present..400) t else null
                }
            }
        }
        val p = present ?: return null
        val t = total ?: return null
        if (t <= 0 || p < 0 || p > t) return null
        return SampleData.SubjectAttendance(name = cleanName, present = p, total = t, code = code)
    }

    private fun value(map: Map<String, String>, name: String): String? {
        map[name]?.takeIf { it.isNotBlank() }?.let { return it }
        for ((k, v) in map) {
            if (k.trim().equals(name, ignoreCase = true) && v.isNotBlank()) return v
        }
        return null
    }

    private fun firstInt(map: Map<String, String>, vararg names: String): Int? {
        for (n in names) {
            val raw = map.entries.firstOrNull { it.key.trim().lowercase() == n }?.value ?: continue
            raw.trim().toIntOrNull()?.let { return it }
            raw.trim().toDoubleOrNull()?.let { return it.roundToInt() }
        }
        return null
    }

    private fun percentOf(map: Map<String, String>): Double? {
        for ((k, v) in map) {
            val kl = k.lowercase()
            val isPercentKey = kl == "attendanceperc" || kl == "attendancepercent" || kl == "attendancepercentage" ||
                kl == "attperc" || kl == "percentage" || kl == "percent" ||
                (kl.contains("attend") && (kl.contains("perc") || kl.contains("percent")))
            if (!isPercentKey) continue
            val d = v.replace("%", "").replace(",", "").trim().toDoubleOrNull() ?: continue
            if (d >= 0.0 && d <= 100.0) return d
        }
        return null
    }

    private fun scalarText(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is String -> v.trim().let { if (it == "null") "" else it }
        is Number -> if (v.toDouble() == v.toLong().toDouble() && abs(v.toDouble()) < 1e12) v.toLong().toString() else v.toString()
        is Boolean -> v.toString()
        else -> ""
    }

    private fun clean(s: String): String = s
        .replace("&nbsp;", " ", ignoreCase = true)
        .replace(Regex("<[^>]*>"), " ")
        .replace('\u00A0', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
}
