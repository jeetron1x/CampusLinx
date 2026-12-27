package com.campuslinx.unofficial.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/**
 * Small SharedPreferences wrapper: the Settings toggles, the user's own calendar
 * reminders and which hidden "secrets" (easter eggs) were found. No credentials are
 * ever written here.
 */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("campuslinx", Context.MODE_PRIVATE)

    private val _haptics = MutableStateFlow(sp.getBoolean(KEY_HAPTICS, true))
    val haptics: StateFlow<Boolean> = _haptics

    private val _wheelBreak = MutableStateFlow(sp.getBoolean(KEY_WHEEL_BREAK, true))
    val wheelBreak: StateFlow<Boolean> = _wheelBreak

    private val _reminders = MutableStateFlow(readReminders())
    val reminders: StateFlow<Map<LocalDate, List<String>>> = _reminders

    private val _secrets = MutableStateFlow(readSecrets())
    val secrets: StateFlow<Set<String>> = _secrets

    /** Classes imported from a timetable photo (empty = Home keeps showing the sample timetable). */
    private val _timetable = MutableStateFlow(readTimetable())
    val timetable: StateFlow<List<TimetableSlot>> = _timetable

    /** Horses caught in the pull-to-refresh team (0 = lead horse .. 6). */
    private val _horsesCaught = MutableStateFlow(readHorsesCaught())
    val horsesCaught: StateFlow<Set<Int>> = _horsesCaught

    /**
     * Remembers a horse tapped in the refresh team. Returns true only on the tap that
     * completes the set of all seven (and never again after that), so the "catch all seven"
     * easter egg fires once.
     */
    fun catchHorse(index: Int): Boolean {
        val before = _horsesCaught.value
        if (before.size >= 7) return false
        val next = before + index.coerceIn(0, 6)
        if (next == before) return false
        sp.edit().putStringSet(KEY_HORSES_CAUGHT, next.map { it.toString() }.toSet()).apply()
        _horsesCaught.value = next
        return next.size == 7
    }

    /** True if the night owl already visited on [epochDay] (it comes at most once per night). */
    fun nightOwlShownOn(epochDay: Long): Boolean = sp.getLong(KEY_NIGHT_OWL_DAY, Long.MIN_VALUE) == epochDay

    /** Remembers that the night owl visited on [epochDay]. */
    fun markNightOwlShown(epochDay: Long) {
        sp.edit().putLong(KEY_NIGHT_OWL_DAY, epochDay).apply()
    }

    fun setHaptics(on: Boolean) {
        sp.edit().putBoolean(KEY_HAPTICS, on).apply()
        _haptics.value = on
    }

    fun setWheelBreak(on: Boolean) {
        sp.edit().putBoolean(KEY_WHEEL_BREAK, on).apply()
        _wheelBreak.value = on
    }

    /**
     * Marks an easter egg as found. Returns true only the first time it is found, so the
     * caller can celebrate once and Settings can count it.
     */
    fun discover(secret: String): Boolean {
        val current = _secrets.value
        if (secret in current) return false
        val next = current + secret
        sp.edit().putStringSet(KEY_SECRETS, next).apply()
        _secrets.value = next
        return true
    }

    fun addReminder(date: LocalDate, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val all = readReminders().toMutableMap()
        all[date] = (all[date] ?: emptyList()) + clean
        writeReminders(all)
        _reminders.value = all
    }

    /** Replaces the imported timetable with [slots] (empty list removes it and restores the sample). */
    fun saveTimetable(slots: List<TimetableSlot>) {
        sp.edit().putString(KEY_TIMETABLE, TimetableCodec.encode(slots)).apply()
        _timetable.value = slots.sortedWith(compareBy({ it.day }, { it.start }))
    }

    fun clearTimetable() = saveTimetable(emptyList())

    private fun readTimetable(): List<TimetableSlot> = TimetableCodec.decode(sp.getString(KEY_TIMETABLE, "") ?: "")

    fun removeReminder(date: LocalDate, text: String) {
        val all = readReminders().toMutableMap()
        val list = all[date]?.toMutableList() ?: return
        list.remove(text)
        if (list.isEmpty()) all.remove(date) else all[date] = list
        writeReminders(all)
        _reminders.value = all
    }

    private fun readSecrets(): Set<String> =
        sp.getStringSet(KEY_SECRETS, emptySet())?.toSet() ?: emptySet()

    private fun readHorsesCaught(): Set<Int> =
        sp.getStringSet(KEY_HORSES_CAUGHT, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    private fun readReminders(): Map<LocalDate, List<String>> {
        val out = LinkedHashMap<LocalDate, MutableList<String>>()
        val raw = sp.getString(KEY_REMINDERS, "") ?: ""
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val sep = line.indexOf('|')
            if (sep <= 0) continue
            val date = runCatching { LocalDate.parse(line.substring(0, sep)) }.getOrNull() ?: continue
            val text = line.substring(sep + 1).replace('\u0001', ' ').trim()
            if (text.isNotEmpty()) out.getOrPut(date) { mutableListOf() }.add(text)
        }
        return out
    }

    private fun writeReminders(all: Map<LocalDate, List<String>>) {
        val raw = buildString {
            for ((date, list) in all) {
                for (text in list) {
                    append(date.toString()).append('|')
                    append(text.replace('\n', ' ').replace('|', '/')).append('\n')
                }
            }
        }
        sp.edit().putString(KEY_REMINDERS, raw).apply()
    }

    private companion object {
        const val KEY_HAPTICS = "settings_haptics_enabled"
        const val KEY_WHEEL_BREAK = "settings_wheel_break_enabled"
        const val KEY_REMINDERS = "calendar_reminders"
        const val KEY_SECRETS = "secrets_found"
        const val KEY_HORSES_CAUGHT = "companions_horses_caught"
        const val KEY_TIMETABLE = "imported_timetable"
        const val KEY_NIGHT_OWL_DAY = "night_owl_last_day"
    }
}

/** The nine hidden secrets, in the order Settings counts them. */
object Secrets {
    const val HORSES = "seven_horses"        // tap the app name 7 times
    const val FULL_ECLIPSE = "full_eclipse"  // hold the sun for 3 seconds
    const val FORTUNE = "fortune"            // shake on Results
    const val SUNRISE = "sunrise"            // every subject reaches 75%
    const val TIGHTROPE = "tightrope"        // overall attendance exactly 75.0%
    const val OWL = "owl"                    // open the app between midnight and 4 am
    const val FESTIVAL = "festival"          // 25 December or 1 January
    const val CREDITS = "credits"            // draw a circle around the sun
    const val HORSES_CAUGHT = "seven_caught" // catch all seven horses while refreshing Home

    const val TOTAL = 9
}
