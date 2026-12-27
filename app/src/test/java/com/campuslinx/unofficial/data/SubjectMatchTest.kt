package com.campuslinx.unofficial.data

import com.campuslinx.unofficial.data.SampleData.SubjectAttendance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubjectMatchTest {

    private fun s(name: String, present: Int = 10, total: Int = 20, code: String = "") =
        SubjectAttendance(name = name, present = present, total = total, code = code)

    @Test
    fun `sample timetable code matches sample attendance`() {
        val subjects = listOf(s("Data Structures", code = "CSE 3967"))
        assertEquals("CSE 3967", SubjectMatch.find("CSE 3967", "Data Structures", subjects)?.code)
    }

    @Test
    fun `portal code first subject matches attendance by code`() {
        val subjects = listOf(
            s("INTRO TO COMPUTER PROGRAMMING", code = "CSE1001"),
            s("CALCULUS A", code = "MATH1001"),
        )
        val hit = SubjectMatch.find("CSE1001", "CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)", subjects)
        assertEquals("CSE1001", hit?.code)
    }

    @Test
    fun `portal code first subject matches attendance by name`() {
        val subjects = listOf(s("Introduction to Computer Programming"))
        val hit = SubjectMatch.find("CSE1001", "CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)", subjects)
        assertEquals("Introduction to Computer Programming", hit?.name)
    }

    @Test
    fun `code last in brackets matches`() {
        val subjects = listOf(s("Data Structures", code = "CSE101"))
        val hit = SubjectMatch.find("CSE101", "Data Structures (CSE101)", subjects)
        assertEquals("Data Structures", hit?.name)
    }

    @Test
    fun `punctuation and case differences do not matter`() {
        val subjects = listOf(s("INTRODUCTORY PROBLEM SOLVING - 1", code = "CSE2001"))
        val hit = SubjectMatch.find("", "Introductory Problem Solving-1", subjects)
        assertEquals("INTRODUCTORY PROBLEM SOLVING - 1", hit?.name)
    }

    @Test
    fun `containment matches university physics with physics mechanics`() {
        val subjects = listOf(s("PHYSICS: MECHANICS", code = "PHY1001"))
        val hit = SubjectMatch.find("PHY1001", "PHY1001(UNIVERSITY PHYSICS: MECHANICS)", subjects)
        assertEquals("PHYSICS: MECHANICS", hit?.name)
    }

    @Test
    fun `containment without code matches physics name`() {
        val subjects = listOf(s("Physics: Mechanics", code = "PHY1001"))
        val hit = SubjectMatch.find("", "UNIVERSITY PHYSICS: MECHANICS", subjects)
        assertEquals("Physics: Mechanics", hit?.name)
    }

    @Test
    fun `unrelated subject does not match`() {
        val subjects = listOf(s("CALCULUS A", code = "MATH1001"))
        assertNull(SubjectMatch.find("CSE1001", "CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)", subjects))
    }

    @Test
    fun `different numbers on both sides never match`() {
        val subjects = listOf(s("Mathematics 1"))
        assertNull(SubjectMatch.find("", "Mathematics 2", subjects))
    }

    @Test
    fun `same name with different numbers and code is rejected in step three`() {
        val subjects = listOf(s("Mathematics 1", code = "MATH101"))
        // Code does not match; numbers in the timetable name do not match the attendance ones.
        assertNull(SubjectMatch.find("MATH102", "Mathematics 2", subjects))
    }

    @Test
    fun `empty subject list returns null`() {
        assertNull(SubjectMatch.find("CSE1001", "CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)", emptyList()))
    }

    @Test
    fun `blank timetable subject returns null`() {
        val subjects = listOf(s("Data Structures", code = "CSE101"))
        assertNull(SubjectMatch.find("", "", subjects))
        assertNull(SubjectMatch.find("", "   ", subjects))
    }

    @Test
    fun `word overlap fallback matches short forms`() {
        val subjects = listOf(s("Introduction to Computer Programming", code = "CS201"))
        val hit = SubjectMatch.find("", "COMPUTER PROGRAMMING LAB", subjects)
        assertEquals("Introduction to Computer Programming", hit?.name)
    }
}
