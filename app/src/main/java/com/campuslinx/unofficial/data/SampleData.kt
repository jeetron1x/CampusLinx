package com.campuslinx.unofficial.data

import java.time.LocalDate
import java.time.LocalTime

/**
 * Data shown before the SOA portal is connected.
 *
 * - Subject names, codes and credits come from the official ITER B.Tech CSE curriculum
 *   handbook for the 2024 admission batch (ITER/SOA curriculum, 2024 + 2025 catalogue).
 * - Notices are real titles and dates from the official ITER notice board (soa.ac.in/iter),
 *   as published on 24 December 2026.
 * - Attendance numbers, marks, rooms and class timings are SAMPLE values.
 *
 * Every screen that shows the sample numbers carries one visible "Sample" badge in its
 * header until real portal data is wired.
 */
object SampleData {

    data class Profile(
        val name: String,
        val initials: String,
        val roll: String,
        val programme: String,
        val institute: String,
    )

    data class Notice(
        val title: String,
        val date: String,
        val category: String,
        val source: String = "soa.ac.in/iter",
    )

    data class ClassSlot(
        val start: LocalTime,
        val end: LocalTime,
        val subject: String,
        val room: String,
        val code: String = "",
    )

    data class SubjectAttendance(
        val name: String,
        val present: Int,
        val total: Int,
        val code: String = "",
    ) {
        val absent: Int get() = total - present
        val percent: Double get() = if (total == 0) 0.0 else present * 100.0 / total
        val isSafe: Boolean get() = total > 0 && percent >= 75.0

        /** How many more classes can be missed and still stay at or above 75%. */
        val canMiss: Int get() = if (total == 0 || !isSafe) 0 else (present * 4) / 3 - total

        /** How many classes in a row must be attended to reach 75%. */
        val mustAttend: Int get() = if (total == 0 || isSafe) 0 else maxOf(0, 3 * total - 4 * present)
    }

    data class ResultSubject(
        val name: String,
        val marks: Int,
        val grade: String,
        val gradePoint: Int,
        val credits: Int,
    )

    data class SemesterResult(
        val label: String,
        val subjects: List<ResultSubject>,
    ) {
        val totalCredits: Int get() = subjects.sumOf { it.credits }
        val earnedPoints: Int get() = subjects.sumOf { it.gradePoint * it.credits }
        val sgpa: Double get() = if (totalCredits == 0) 0.0 else earnedPoints.toDouble() / totalCredits
    }

    /** 2024 admission batch => 5th semester in December 2026. */
    val profile = Profile(
        name = "Aarav Mohanty",
        initials = "AM",
        roll = "CSE/24/0412",
        programme = "B.Tech CSE · 5th Semester · Section B",
        institute = "ITER, SOA University",
    )

    /** Real notices from the official ITER notice board; category is our own label. */
    val notices: List<Notice> = listOf(
        Notice("Notice and Schedule for the Mid-Semester Examination of Non-Promotional and Late Promoted Students", "24 Nov 2026", "Exams"),
        Notice("Notice regarding resumption of regular classes", "20 Nov 2026", "Classes"),
        Notice("Notice regarding shifting of affected portion of Mid-Semester Examination", "28 Oct 2026", "Exams"),
        Notice("Notice regarding suspension of Academic Activity due to cyclonic storm Arnab", "27 Oct 2026", "Campus"),
        Notice("Programme for 5th Semester Mid-Semester Examination, October 2026", "17 Oct 2026", "Exams"),
        Notice("Notice regarding ID-card for 2026 Admission Batch", "15 Oct 2026", "Notices"),
        Notice("Notice regarding commencement of Classes for Non-Promotional and Late Promoted Students", "30 Sep 2026", "Classes"),
        Notice("Programme for 5th Semester End-Semester Examination, Summer Quarter 2026", "31 Aug 2026", "Exams"),
        Notice("Notice regarding Commencement of Regular Classes for 5th Semester Students", "27 Jul 2026", "Classes"),
    )

    /** Sample timetable mapped onto the real 5th semester subjects (weekdays only). */
    val todayClasses: List<ClassSlot> = listOf(
        ClassSlot(LocalTime.of(9, 0), LocalTime.of(10, 0), "Practical Programming with C", "Lab 2 · C block", "CSE 3544"),
        ClassSlot(LocalTime.of(10, 0), LocalTime.of(11, 0), "Design Principles of Operating Systems", "Room C-204", "CSE 3249"),
        ClassSlot(LocalTime.of(11, 15), LocalTime.of(12, 15), "Computer Networking – Concepts", "Room C-206", "CSE 3751"),
        ClassSlot(LocalTime.of(13, 0), LocalTime.of(13, 50), "Machine Learning Concepts 1", "Room C-210", "CSE 3967"),
        ClassSlot(LocalTime.of(14, 0), LocalTime.of(15, 0), "Introduction to the Theory of Computation", "Room C-212", "CSE 3731"),
        ClassSlot(LocalTime.of(15, 10), LocalTime.of(16, 10), "Fundamentals of Machine Intelligence 1", "Room C-301", "MTH 3647"),
    )

    /**
     * Sample attendance for the six real 5th semester subjects (2024 batch, B.Tech CSE).
     * One subject sits below 75% on purpose so the Eclipse mood can be reviewed.
     */
    val subjects: List<SubjectAttendance> = listOf(
        SubjectAttendance("Practical Programming with C", present = 34, total = 38, code = "CSE 3544"),
        SubjectAttendance("Design Principles of Operating Systems", present = 28, total = 32, code = "CSE 3249"),
        SubjectAttendance("Computer Networking – Concepts", present = 26, total = 30, code = "CSE 3751"),
        SubjectAttendance("Machine Learning Concepts 1", present = 22, total = 26, code = "CSE 3967"),
        SubjectAttendance("Introduction to the Theory of Computation", present = 24, total = 30, code = "CSE 3731"),
        SubjectAttendance("Fundamentals of Machine Intelligence 1", present = 18, total = 26, code = "MTH 3647"),
    )

    /** Overall attendance across all subjects. */
    val overallPresent: Int get() = subjects.sumOf { it.present }
    val overallTotal: Int get() = subjects.sumOf { it.total }
    val overallPercent: Double get() = if (overallTotal == 0) 0.0 else overallPresent * 100.0 / overallTotal
    val subjectsBelow75: Int get() = subjects.count { !it.isSafe }
    val overallCanMiss: Int get() =
        if (overallTotal == 0 || overallPercent < 75.0) 0 else (overallPresent * 4) / 3 - overallTotal
    val overallMustAttend: Int get() =
        if (overallTotal == 0 || overallPercent >= 75.0) 0 else maxOf(0, 3 * overallTotal - 4 * overallPresent)

    /**
     * Sunlit when every subject is at or above 75%, Eclipse when any subject is below.
     * The whole Home screen (background, particles, accent) crossfades between the two.
     */
    val isSunlit: Boolean get() = subjectsBelow75 == 0

    /** Sem 3 and Sem 4 results for the 2024 batch. Marks and grades are SAMPLE values. */
    val semesters: List<SemesterResult> = listOf(
        SemesterResult(
            label = "Sem 3",
            subjects = listOf(
                ResultSubject("Computer Science Workshop 1", 88, "A+", 9, 4),
                ResultSubject("Digital Logic Design", 75, "B+", 7, 4),
                ResultSubject("Algorithms Design and Analysis", 82, "A", 8, 4),
                ResultSubject("Probability and Statistics", 79, "A", 8, 4),
                ResultSubject("Introduction to Microeconomics", 84, "A", 8, 3),
                ResultSubject("Introduction to Environmental Studies", 90, "A+", 9, 2),
            ),
        ),
        SemesterResult(
            label = "Sem 4",
            subjects = listOf(
                ResultSubject("Computer Science Workshop 2", 91, "A+", 9, 4),
                ResultSubject("Computer Organization and Architecture", 74, "B+", 7, 4),
                ResultSubject("Algorithm Design and Analysis 2", 85, "A", 8, 4),
                ResultSubject("Applied Linear Algebra", 78, "A", 8, 4),
                ResultSubject("Introduction to Macroeconomics", 81, "A", 8, 3),
                ResultSubject("Introduction to Disaster Management", 86, "A", 8, 2),
            ),
        ),
    )

    /** CGPA over the displayed sample semesters. */
    val cgpa: Double get() {
        val credits = semesters.sumOf { it.totalCredits }
        return if (credits == 0) 0.0 else semesters.sumOf { it.earnedPoints }.toDouble() / credits
    }
    val totalCredits: Int get() = semesters.sumOf { it.totalCredits }

    /** A few sample academic notes shown on the calendar (always labelled Sample). */
    fun sampleNotes(date: LocalDate): List<String> = when {
        date.dayOfMonth == 22 && date.monthValue == 12 -> listOf("Mid-semester exams begin")
        date.dayOfMonth == 28 && date.monthValue == 12 -> listOf("Last working day before winter break")
        date.dayOfMonth == 1 -> listOf("Monthly attendance report")
        else -> emptyList()
    }
}
