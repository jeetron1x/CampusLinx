package com.campuslinx.unofficial.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class PortalTimetableTest {

    private fun sample(): JSONObject = JSONObject(
        """
        {
          "TimetableList": [
            {
              "mon": [
                {"Time": "9:00-10:00", "Subject": "Data Structures", "Faculty": "A. Rao", "Room": "E-510"},
                {"Time": "10:00-11:00", "Subject": "LUNCH", "Faculty": "", "Room": ""},
                {"Time": "1:00-2:00", "Subject": "UPM LAB", "Faculty": "S. Khan", "Room": "E-115"}
              ],
              "tue": null,
              "wed": [{"Time": "11:00-12:00", "Subject": "Mathematics (MATH101)", "Faculty": "R. Iyer", "Room": "GR-1"}],
              "thu": [],
              "fri": [{"Time": "2:00-3:00 PM", "Subject": "DFT (GR-1, E-459)", "Faculty": "K. Das", "Room": "E-459"}],
              "sat": [{"Time": "", "Subject": "Sports", "Faculty": "", "Room": "Ground"}]
            },
            {
              "mon": [
                {"Time": "9:00-10:00", "Subject": "Data Structures", "Faculty": "A. Rao", "Room": "E-510"},
                {"Time": "9:00-10:00", "Subject": "null", "Faculty": "", "Room": ""}
              ],
              "tue": [{"Time": "10:30-11:20", "Subject": "Physics", "Faculty": "", "Room": "Lab 2"}]
            }
          ],
          "Days": ["Monday", "Tuesday"]
        }
        """.trimIndent(),
    )

    @Test fun parsesPortalRowsIntoSlots() {
        val result = PortalTimetable.parse(sample())
        val slots = result.slots
        // Monday 9-10 (duplicate row collapsed), Monday 1-2, Tuesday 10:30-11:20, Wednesday 11-12, Friday 2-3 PM.
        assertEquals(5, slots.size)
        assertEquals(1, result.skipped) // the Saturday cell without a Time

        val first = slots[0]
        assertEquals(1, first.day)
        assertEquals(LocalTime.of(9, 0), first.start)
        assertEquals(LocalTime.of(10, 0), first.end)
        assertEquals("Data Structures", first.subject)
        assertEquals("E-510", first.room)
        assertEquals("", first.code)

        val lab = slots[1]
        assertEquals(1, lab.day)
        assertEquals(LocalTime.of(13, 0), lab.start)
        assertEquals(LocalTime.of(14, 0), lab.end)
        assertEquals("UPM LAB", lab.subject)
        assertEquals("E-115", lab.room)

        // Sorted by day, then start time: Tuesday's Physics comes before Wednesday's Mathematics.
        val physics = slots[2]
        assertEquals(2, physics.day)
        assertEquals(LocalTime.of(10, 30), physics.start)
        assertEquals(LocalTime.of(11, 20), physics.end)
        assertEquals("Physics", physics.subject)
        assertEquals("Lab 2", physics.room)

        val maths = slots[3]
        assertEquals(3, maths.day)
        assertEquals("Mathematics", maths.subject)
        assertEquals("MATH101", maths.code)
        assertEquals("GR-1", maths.room)

        val dft = slots[4]
        assertEquals(5, dft.day)
        assertEquals(LocalTime.of(14, 0), dft.start)
        assertEquals(LocalTime.of(15, 0), dft.end)
    }

    @Test fun parsesTimeRangeVariants() {
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("9:00-10:00"))
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 30), PortalTimetable.parseRange("9.00 to 10.30"))
        assertEquals(LocalTime.of(14, 0) to LocalTime.of(15, 0), PortalTimetable.parseRange("2:00-3:00 PM"))
        assertEquals(LocalTime.of(14, 0) to LocalTime.of(15, 0), PortalTimetable.parseRange("2:00 PM-3:00"))
        assertEquals(LocalTime.of(11, 0) to LocalTime.of(12, 0), PortalTimetable.parseRange("11:00 AM - 12:00 PM"))
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("09:00:00 - 10:00:00"))
        assertEquals(LocalTime.of(12, 30) to LocalTime.of(13, 30), PortalTimetable.parseRange("12:30-1:30"))
        assertEquals(LocalTime.of(11, 0) to LocalTime.of(12, 0), PortalTimetable.parseRange("11:00-12:00"))
        // Extra words around the time are ignored, and "1-2" is not mistaken for a time range.
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("Period 1-2: 9:00-10:00"))
        assertEquals(LocalTime.of(15, 0) to LocalTime.of(16, 50), PortalTimetable.parseRange("3:00–4:50"))
        assertNull(PortalTimetable.parseRange(""))
        assertNull(PortalTimetable.parseRange("Lunch"))
        assertNull(PortalTimetable.parseRange("10:00"))
        assertNull(PortalTimetable.parseRange("Room 204"))
        assertNull(PortalTimetable.parseRange("Period 1-2"))
        // Two clock times with words between them, or HTML entities around the dash.
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("09:00 HRS 10:00"))
        assertEquals(LocalTime.of(9, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("9:00&nbsp;-&nbsp;10:00"))
    }

    /** The real portal format seen on the phone: "08:0 AM to 09:0 AM" (single-digit minutes). */
    @Test fun parsesPortalSingleDigitMinuteTimes() {
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(9, 0), PortalTimetable.parseRange("08:0 AM to 09:0 AM"))
        assertEquals(LocalTime.of(10, 0) to LocalTime.of(11, 0), PortalTimetable.parseRange("10:0 AM to 11:0 AM"))
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("08:0 AM to 10:0 AM"))
        assertEquals(LocalTime.of(14, 50) to LocalTime.of(15, 50), PortalTimetable.parseRange("02:50 PM to 03:50 PM"))
        assertEquals(LocalTime.of(15, 50) to LocalTime.of(16, 50), PortalTimetable.parseRange("03:50 PM to 04:50 PM"))
        assertEquals(LocalTime.of(16, 50) to LocalTime.of(17, 50), PortalTimetable.parseRange("04:50 PM to 05:50 PM"))
        assertEquals(LocalTime.of(8, 5) to LocalTime.of(9, 5), PortalTimetable.parseRange("8:5 AM - 9:5 AM"))
        assertEquals(LocalTime.of(12, 0) to LocalTime.of(13, 0), PortalTimetable.parseRange("12:0 PM to 01:0 PM"))
    }

    /** Invisible characters some portal replies carry: non-breaking, narrow no-break, zero-width. */
    @Test fun parsesTimesWithInvisibleCharacters() {
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(9, 0), PortalTimetable.parseRange("08:0\u00A0AM\u00A0to\u00A009:0\u00A0AM"))
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(9, 0), PortalTimetable.parseRange("08:0\u202FAM to\u200909:0 AM"))
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(9, 0), PortalTimetable.parseRange("\u200B08:0 AM to 09:0 AM\u200B"))
        assertEquals(LocalTime.of(14, 50) to LocalTime.of(15, 50), PortalTimetable.parseRange("02:50\u202FPM\u00A0to\u00A003:50\u202FPM"))
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(9, 0), PortalTimetable.parseRange("08:0&nbsp;AM&nbsp;to&nbsp;09:0 AM"))
        assertEquals(LocalTime.of(8, 0) to LocalTime.of(10, 0), PortalTimetable.parseRange("08:0 AM\\r\\nto\\r\\n10:0 AM"))

        val info = JSONObject(
            """{"TimetableList":[{"fri":[{"Time":"08:0\u00A0AM to 09:0\u00A0AM","Subject":"ICP LAB","Room":"E-510"}]}]}""",
        )
        val result = PortalTimetable.parse(info)
        assertEquals(1, result.slots.size)
        assertEquals(0, result.skipped)
        assertEquals(5, result.slots[0].day)
        assertEquals(LocalTime.of(8, 0), result.slots[0].start)
        assertEquals(LocalTime.of(9, 0), result.slots[0].end)
        assertEquals("ICP LAB", result.slots[0].subject)
    }

    /**
     * The real reply splits a class into single-field objects side by side
     * ({Time}, {Subject}, {Faculty}, {Room}); complete objects and empty {} placeholders still work.
     */
    @Test fun parsesSplitFieldCells() {
        val info = JSONObject(
            """
            {"TimetableList":[
              {"slno":"1","mon":[
                {"Time":"02:50 PM to 03:50 PM"},{"Subject":"CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)"},{"Faculty":"Faculty A"},{"Room":"SC-301/SC-301"},
                {"Time":"04:50 PM to 06:50 PM"},{"Subject":"GEN1140(Digital Fabrication Techniques)"},{"Faculty":"Faculty B"},{"Room":"E-460/CLASS ROOM (MEDIUM SIZE)"}
              ],"tue":[]},
              {"slno":"2","wed":[
                {},
                {"Time":"08:0 AM to 09:0 AM","Subject":"CSE1002(DISCRETE MATHEMATICS)","Faculty":"Faculty C","Room":"SC-301/SC-301"},
                {"Time":"09:0 AM to 10:0 AM"},{"Subject":"MTH1101(CALCULUS A)"},{"Room":"SC-301/SC-301"}
              ]}
            ]}
            """,
        )
        val result = PortalTimetable.parse(info)
        assertEquals(4, result.slots.size)
        assertEquals(0, result.skipped)
        assertEquals(1, result.slots[0].day)
        assertEquals(LocalTime.of(14, 50), result.slots[0].start)
        assertEquals(LocalTime.of(15, 50), result.slots[0].end)
        assertEquals("CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)", result.slots[0].subject)
        assertEquals("SC-301/SC-301", result.slots[0].room)
        assertEquals(1, result.slots[1].day)
        assertEquals(LocalTime.of(16, 50), result.slots[1].start)
        assertEquals(LocalTime.of(18, 50), result.slots[1].end)
        assertEquals("GEN1140(Digital Fabrication Techniques)", result.slots[1].subject)
        assertEquals(3, result.slots[2].day)
        assertEquals(LocalTime.of(8, 0), result.slots[2].start)
        assertEquals(LocalTime.of(9, 0), result.slots[2].end)
        assertEquals("CSE1002(DISCRETE MATHEMATICS)", result.slots[2].subject)
        assertEquals(3, result.slots[3].day)
        assertEquals(LocalTime.of(9, 0), result.slots[3].start)
        assertEquals(LocalTime.of(10, 0), result.slots[3].end)
        assertEquals("MTH1101(CALCULUS A)", result.slots[3].subject)
        assertEquals("SC-301/SC-301", result.slots[3].room)
    }

    @Test fun trimsFieldNamesAndStripsHtml() {
        val info = JSONObject(
            """
            {
              "TimetableList": [
                { "mon": [ {" Time ": "9:00-10:00", " Subject ": "<b>Data Structures</b>&nbsp;", " room ": "E-510"} ] }
              ]
            }
            """.trimIndent(),
        )
        val slot = PortalTimetable.parse(info).slots.single()
        assertEquals("Data Structures", slot.subject)
        assertEquals("E-510", slot.room)
        assertEquals(LocalTime.of(9, 0), slot.start)
    }

    @Test fun acceptsSingleObjectAndPlainStringCells() {
        val info = JSONObject(
            """
            {
              "TimetableList": [
                { "tue": {"Time": "9:00-10:00", "Subject": "Chemistry", "Room": "Lab 1"},
                  "thu": "11:00-12:00 English" }
              ]
            }
            """.trimIndent(),
        )
        val slots = PortalTimetable.parse(info).slots
        assertEquals(2, slots.size)
        assertEquals(2, slots[0].day)
        assertEquals("Chemistry", slots[0].subject)
        assertEquals("Lab 1", slots[0].room)
        assertEquals(4, slots[1].day)
        assertEquals(LocalTime.of(11, 0), slots[1].start)
        assertEquals("English", slots[1].subject)
    }

    @Test fun emptyOrMissingShapeGivesNothing() {
        assertTrue(PortalTimetable.parse(null).slots.isEmpty())
        assertTrue(PortalTimetable.parse(JSONObject("{}")).slots.isEmpty())
        assertTrue(PortalTimetable.parse(JSONObject("""{"TimetableList": []}""")).slots.isEmpty())
        val onlyJunk = PortalTimetable.parse(
            JSONObject("""{"TimetableList":[{"mon":[{"Time":"9:00-10:00","Subject":"null"},{"Time":"-","Subject":"-"}]}]}"""),
        )
        assertTrue(onlyJunk.slots.isEmpty())
        assertEquals(0, onlyJunk.skipped)
    }
}
