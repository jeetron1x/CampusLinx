package com.campuslinx.unofficial.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class TimetableParserTest {

    private fun at(text: String, left: Int, top: Int, right: Int, bottom: Int) =
        OcrLine(text, left, top, right, bottom)

    @Test fun linesFormatAndRoundTrip() {
        val text = "Mon 09:00-10:00 Data Structures | Room 204\nWed 11:00-12:00 Mathematics (MATH101)"
        val slots = TimetableParser.parseText(text)
        assertEquals(2, slots.size)
        val a = slots[0]
        assertEquals(1, a.day)
        assertEquals(LocalTime.of(9, 0), a.start)
        assertEquals(LocalTime.of(10, 0), a.end)
        assertEquals("Data Structures", a.subject)
        assertEquals("Room 204", a.room)
        assertEquals("", a.code)
        val b = slots[1]
        assertEquals(3, b.day)
        assertEquals("Mathematics", b.subject)
        assertEquals("MATH101", b.code)
        assertEquals(text, TimetableParser.formatLines(slots))
        // Formatting the parsed slots and parsing again must give the same classes.
        assertEquals(slots, TimetableParser.parseText(TimetableParser.formatLines(slots)))
    }

    @Test fun twelveHourAndRoomKeyword() {
        val slots = TimetableParser.parseText("Mon 2:00-3:00 PM Physics Lab 3\nTue 9-10 Maths Room 101")
        assertEquals(2, slots.size)
        assertEquals(LocalTime.of(14, 0), slots[0].start)
        assertEquals(LocalTime.of(15, 0), slots[0].end)
        assertEquals("Physics", slots[0].subject)
        assertEquals("Lab 3", slots[0].room)
        assertEquals(LocalTime.of(9, 0), slots[1].start)
        assertEquals("Maths", slots[1].subject)
        assertEquals("Room 101", slots[1].room)
    }

    @Test fun labSubjectWithLabRoom() {
        // The sample timetable's "Web Technologies Lab" / "Lab 4" cell, joined by the grid parser.
        val slots = TimetableParser.parseText("Tue 2:00-3:00 Web Technologies Lab Lab 4\nMon 12:00-1:00 AI Lab Lab 2")
        assertEquals(2, slots.size)
        // Sorted by day: Monday's AI Lab first, Tuesday's Web Technologies Lab second.
        assertEquals(1, slots[0].day)
        assertEquals(LocalTime.of(12, 0), slots[0].start)
        assertEquals(LocalTime.of(13, 0), slots[0].end)
        assertEquals("AI Lab", slots[0].subject)
        assertEquals("Lab 2", slots[0].room)
        assertEquals(2, slots[1].day)
        assertEquals("Web Technologies Lab", slots[1].subject)
        assertEquals("Lab 4", slots[1].room)
    }

    @Test fun multipleDaysOneLineAndSkipsJunk() {
        val slots = TimetableParser.parseText("Mon, Wed 10:00-11:00 Chemistry | Lab 1\nLUNCH 12:00-13:00\nNo time here")
        assertEquals(listOf(1, 3), slots.map { it.day })
        assertTrue(slots.all { it.subject == "Chemistry" && it.room == "Lab 1" })
    }

    @Test fun gridDaysAcrossTop() {
        val lines = listOf(
            at("Mon", 200, 100, 260, 120),
            at("Tue", 380, 100, 430, 120),
            at("Wed", 560, 100, 620, 120),
            at("9:00-10:00", 20, 200, 150, 220),
            at("10:00-11:00", 20, 300, 150, 320),
            at("11:00-12:00", 20, 400, 150, 420),
            at("Maths", 210, 205, 280, 225),
            at("Physics", 390, 305, 460, 325),
            at("Room 204", 390, 332, 470, 348),
            at("BREAK", 570, 305, 630, 325),
        )
        val slots = TimetableParser.parse(lines)
        assertEquals(2, slots.size)
        assertEquals(1, slots[0].day)
        assertEquals(LocalTime.of(9, 0), slots[0].start)
        assertEquals("Maths", slots[0].subject)
        assertEquals(2, slots[1].day)
        assertEquals(LocalTime.of(10, 0), slots[1].start)
        assertEquals(LocalTime.of(11, 0), slots[1].end)
        assertEquals("Physics", slots[1].subject)
        assertEquals("Room 204", slots[1].room)
    }

    @Test fun gridDaysDownLeft() {
        val lines = listOf(
            at("Mon", 20, 150, 80, 170),
            at("Tue", 20, 250, 70, 270),
            at("Wed", 20, 350, 80, 370),
            at("9-10", 200, 60, 260, 80),
            at("10-11", 400, 60, 470, 80),
            at("11-12", 600, 60, 670, 80),
            at("Chemistry", 410, 255, 520, 275),
            at("English", 210, 155, 290, 175),
            at("Lab 2", 610, 355, 660, 375),
            at("Workshop", 610, 352, 700, 370),
        )
        val slots = TimetableParser.parse(lines).sortedWith(compareBy({ it.day }, { it.start }))
        assertEquals(3, slots.size)
        assertEquals(1 to LocalTime.of(9, 0), slots[0].day to slots[0].start)
        assertEquals("English", slots[0].subject)
        assertEquals(2 to LocalTime.of(10, 0), slots[1].day to slots[1].start)
        assertEquals("Chemistry", slots[1].subject)
        assertEquals(3 to LocalTime.of(11, 0), slots[2].day to slots[2].start)
        assertEquals("Workshop", slots[2].subject)
        assertEquals("Lab 2", slots[2].room)
    }

    @Test fun codecRoundTrip() {
        val slots = listOf(
            TimetableSlot(1, LocalTime.of(9, 0), LocalTime.of(10, 0), "Data Structures", "Room 204", "CSE101"),
            TimetableSlot(5, LocalTime.of(14, 0), LocalTime.of(16, 0), "AI Lab", "", ""),
        )
        assertEquals(slots, TimetableCodec.decode(TimetableCodec.encode(slots)))
        assertTrue(TimetableCodec.decode("").isEmpty())
        assertTrue(TimetableCodec.decode("garbage").isEmpty())
    }
}
