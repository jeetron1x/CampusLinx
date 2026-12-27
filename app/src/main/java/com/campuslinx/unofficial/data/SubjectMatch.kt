package com.campuslinx.unofficial.data

import com.campuslinx.unofficial.data.SampleData.SubjectAttendance

/**
 * Finds the attendance subject for a timetable class, used when the lamp-bearer is dropped on a class card.
 *
 * The portal writes the same subject in different ways in the two places: the timetable often uses
 * "CSE1001(INTRODUCTION TO COMPUTER PROGRAMMING)" (code first, name in brackets) or "Data Structures (CSE101)"
 * (code last), while the attendance list has its own paper name and subject code. So the code and the name are
 * compared separately, ignoring case, spaces and punctuation, with a cautious word-overlap fallback.
 */
object SubjectMatch {

    private val BRACKETS = Regex("\\(([^()]*)\\)")
    private val NUMBER = Regex("\\d+")
    private val SEPARATORS = Regex("[^a-z0-9]+")
    private val STOP = setOf("the", "and", "for", "with", "from", "into", "its", "of", "to", "in", "on")

    private fun key(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    /** Significant words (letters only, 3+ letters, no stop words); codes and digits are left out. */
    private fun words(text: String): List<String> =
        text.lowercase().split(SEPARATORS).filter { w ->
            w.length >= 3 && w.all { it.isLetter() } && w !in STOP
        }

    private fun numbers(text: String): Set<Int> =
        NUMBER.findAll(text).mapNotNull { it.value.toIntOrNull() }.toSet()

    fun find(code: String, subject: String, subjects: List<SubjectAttendance>): SubjectAttendance? {
        if (subjects.isEmpty()) return null
        val inside = BRACKETS.find(subject)?.groupValues?.get(1).orEmpty()
        val outside = subject.replace(BRACKETS, " ").trim()
        val parts = listOf(outside, inside).filter { it.isNotBlank() }
        if (parts.isEmpty()) return null

        val nameKeys = (parts + subject).map(::key).filter { it.length >= 3 }.distinct()
        val codeKeys = (listOf(code) + parts).map(::key)
            .filter { it.length in 3..16 && it.any { c -> c.isDigit() } }
            .toSet()

        // 1) Same subject code (the attendance code, or an attendance name that starts with the code).
        if (codeKeys.isNotEmpty()) {
            subjects.firstOrNull { s -> key(s.code).let { it.isNotEmpty() && it in codeKeys } }?.let { return it }
            subjects.firstOrNull { s ->
                val sn = key(s.name)
                codeKeys.any { k -> sn.length > k.length && sn.startsWith(k) && sn[k.length].isLetter() }
            }?.let { return it }
        }

        // 2) Same name once case, spaces and punctuation are ignored.
        subjects.firstOrNull { key(it.name) in nameKeys }?.let { return it }

        // 3) One name contains the other (e.g. timetable "UNIVERSITY PHYSICS: MECHANICS", attendance
        //    "Physics: Mechanics"). Numbers must agree so "Mathematics 1" never matches "Mathematics 2".
        val longParts = parts.filter { key(it).length >= 6 }
        if (longParts.isNotEmpty()) {
            subjects.filter { s ->
                val sn = key(s.name)
                sn.length >= 6 && longParts.any { p ->
                    val n = key(p)
                    numbers(p) == numbers(s.name) && (sn.contains(n) || n.contains(sn))
                }
            }.maxByOrNull { key(it.name).length }?.let { return it }
        }

        // 4) Word overlap: at least two shared words (or one shared word when one side is a single word),
        //    and any numbers on both sides must be the same.
        val mine = parts.flatMap(::words).toSet()
        if (mine.isEmpty()) return null
        val myNumbers = numbers(subject)
        var best: SubjectAttendance? = null
        var bestShared = 0
        for (s in subjects) {
            if (key(s.code).let { it.isNotEmpty() && it in codeKeys }) return s
            val theirNumbers = numbers(s.name) + numbers(s.code)
            if (myNumbers.isNotEmpty() && theirNumbers.isNotEmpty() && myNumbers != theirNumbers) continue
            val theirs = words(s.name).toSet()
            if (theirs.isEmpty()) continue
            val shared = mine.count { w ->
                theirs.any { t -> t == w || (w.length >= 5 && t.length >= 5 && (t.startsWith(w) || w.startsWith(t))) }
            }
            val smaller = minOf(mine.size, theirs.size)
            val ok = (shared >= 2 && shared * 10 >= smaller * 6) || (shared == 1 && smaller == 1)
            if (ok && shared > bestShared) {
                best = s
                bestShared = shared
            }
        }
        return best
    }
}
