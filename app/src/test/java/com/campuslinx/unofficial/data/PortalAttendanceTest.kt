package com.campuslinx.unofficial.data

import com.campuslinx.unofficial.portal.updatedAgoText
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalAttendanceTest {

    private fun rows(vararg items: JSONObject): JSONArray = JSONArray().apply { items.forEach { put(it) } }

    @Test
    fun pairTextIsRead() {
        val row = JSONObject("""{"Subjectname":"Data Structures","Subjectcode":"CSE201","Totalclass":"34/41","Attendanceperc":"82.93"}""")
        val s = PortalAttendance.parseRow(row)!!
        assertEquals("Data Structures", s.name)
        assertEquals("CSE201", s.code)
        assertEquals(34, s.present)
        assertEquals(41, s.total)
    }

    @Test
    fun separateColumnsAreRead() {
        val row = JSONObject("""{"subjectdesc":"Mathematics","presentclass":"18","totalclass":"24"}""")
        val s = PortalAttendance.parseRow(row)!!
        assertEquals("Mathematics", s.name)
        assertEquals(18, s.present)
        assertEquals(24, s.total)
    }

    @Test
    fun percentReconstructsMissingPresent() {
        val row = JSONObject("""{"Subjectname":"Physics","totalclass":"40","attendanceperc":"75"}""")
        val s = PortalAttendance.parseRow(row)!!
        assertEquals(30, s.present)
        assertEquals(40, s.total)
    }

    @Test
    fun percentReconstructsMissingTotal() {
        val row = JSONObject("""{"Subjectname":"Chemistry","present":9,"Attendanceperc":"75"}""")
        val s = PortalAttendance.parseRow(row)!!
        assertEquals(9, s.present)
        assertEquals(12, s.total)
    }

    @Test
    fun rowsWithoutTotalAreSkipped() {
        assertNull(PortalAttendance.parseRow(JSONObject("""{"Subjectname":"No numbers here"}""")))
        assertNull(PortalAttendance.parseRow(JSONObject("""{"Subjectname":"Bad pair","Totalclass":"50/40"}""")))
        assertNull(PortalAttendance.parseRow(JSONObject("""{"Totalclass":"3/4"}""")))
    }

    @Test
    fun htmlAndSpacesAreCleaned() {
        val row = JSONObject("""{"Subjectname":"  Data&nbsp;<b>Structures</b>  ","Totalclass":" 10 / 12 "}""")
        val s = PortalAttendance.parseRow(row)!!
        assertEquals("Data Structures", s.name)
        assertEquals(10, s.present)
        assertEquals(12, s.total)
    }

    @Test
    fun parseRowsKeepsOrderAndSkipsBadRows() {
        val parsed = PortalAttendance.parseRows(
            rows(
                JSONObject("""{"Subjectname":"A","Totalclass":"10/20"}"""),
                JSONObject("""{"Subjectname":"Broken"}"""),
                JSONObject("""{"Subjectname":"B","Totalclass":"9/10"}"""),
            ),
        )
        assertEquals(listOf("A", "B"), parsed.map { it.name })
    }

    @Test
    fun summaryMathSafeOverall() {
        val s = PortalAttendance.Summary(
            listOf(
                SampleData.SubjectAttendance("A", 34, 41, "A1"),
                SampleData.SubjectAttendance("B", 20, 24, "B1"),
            ),
        )
        assertEquals(54, s.overallPresent)
        assertEquals(65, s.overallTotal)
        assertEquals(54 * 100.0 / 65, s.overallPercent, 0.0001)
        assertEquals(0, s.subjectsBelow75)
        assertTrue(s.isSunlit)
        assertEquals(7, s.overallCanMiss)
        assertEquals(0, s.overallMustAttend)
    }

    @Test
    fun summaryMathLowOverall() {
        val s = PortalAttendance.Summary(
            listOf(
                SampleData.SubjectAttendance("A", 10, 20, "A1"),
                SampleData.SubjectAttendance("B", 8, 10, "B1"),
            ),
        )
        assertEquals(1, s.subjectsBelow75)
        assertFalse(s.isSunlit)
        assertEquals(0, s.overallCanMiss)
        assertEquals(3 * 30 - 4 * 18, s.overallMustAttend)
    }

    @Test
    fun summaryMathEmpty() {
        val s = PortalAttendance.Empty
        assertEquals(0, s.overallTotal)
        assertEquals(0.0, s.overallPercent, 0.0)
        assertEquals(0, s.overallCanMiss)
        assertEquals(0, s.overallMustAttend)
        assertTrue(s.isSunlit)
    }

    @Test
    fun updatedAgoTextBuckets() {
        val now = 1_000_000_000_000L
        assertEquals("Not updated yet", updatedAgoText(0L, now))
        assertEquals("Updated just now", updatedAgoText(now - 10_000L, now))
        assertEquals("Updated 3 min ago", updatedAgoText(now - 3 * 60_000L - 5_000L, now))
        assertEquals("Updated 2 h ago", updatedAgoText(now - 2 * 3_600_000L - 60_000L, now))
        assertEquals("Updated 3 d ago", updatedAgoText(now - 3 * 86_400_000L, now))
    }
}
