package com.campuslinx.unofficial.coop

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A 25-minute focus session started on this phone (mirrors the Firestore sessions/{hitId} doc). */
data class FocusSession(
    val hitId: String,
    val startedAtMillis: Long,
    val partyId: String,
    val day: String,
    val n: Int,
)

/**
 * Local co-op settings (TEST-APP ONLY). Separate SharedPreferences file so the rest of the app
 * is untouched. Only co-op data lives here: nickname, colour slot, friend code, party id,
 * which raid hits were already played and the running focus session. Nothing from the portal
 * (password, session, marks, attendance, portal user id) is stored or read here.
 */
class CoopPrefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("campuslinx_coop", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(sp.getBoolean(K_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled

    /** Co-op is off until the user turns it on. */
    fun setEnabled(on: Boolean) {
        sp.edit().putBoolean(K_ENABLED, on).apply()
        _enabled.value = on
    }

    /** Display nickname (1..20 chars). Only this + colour + friend code ever go to Firebase. */
    var nickname: String
        get() = sp.getString(K_NICK, "") ?: ""
        set(value) = sp.edit().putString(K_NICK, sanitizeNick(value)).apply()

    /** Colour slot 0..4, or -1 when not chosen yet. */
    var colour: Int
        get() = sp.getInt(K_COLOUR, -1)
        set(value) = sp.edit().putInt(K_COLOUR, value.coerceIn(0, 4)).apply()

    var code: String
        get() = sp.getString(K_CODE, "") ?: ""
        set(value) = sp.edit().putString(K_CODE, value).apply()

    var partyId: String
        get() = sp.getString(K_PARTY, "") ?: ""
        set(value) = sp.edit().putString(K_PARTY, value).apply()

    /** "partyId|weekStart" of the last party skin unlocked by a win (purely local). */
    var skinUnlocked: String
        get() = sp.getString(K_SKIN, "") ?: ""
        set(value) = sp.edit().putString(K_SKIN, value).apply()

    /** Saved week of the party I am in, used to notice a week rollover while offline. */
    var partyWeek: String
        get() = sp.getString(K_PARTY_WEEK, "") ?: ""
        set(value) = sp.edit().putString(K_PARTY_WEEK, value).apply()

    // ---- seen hits (kept as an ordered, capped list) ----
    private fun seenList(): MutableList<String> =
        (sp.getString(K_SEEN, "") ?: "").split('\n').filter { it.isNotBlank() }.toMutableList()

    fun seenHits(): Set<String> = seenList().toSet()

    fun markHitSeen(hitId: String) {
        val list = seenList()
        if (hitId in list) return
        list.add(hitId)
        while (list.size > 400) list.removeAt(0)
        sp.edit().putString(K_SEEN, list.joinToString("\n")).apply()
    }

    // ---- running focus session ----
    fun activeSession(): FocusSession? {
        val raw = sp.getString(K_SESSION, "") ?: ""
        val p = raw.split('|')
        if (p.size != 5) return null
        val started = p[1].toLongOrNull() ?: return null
        val n = p[4].toIntOrNull() ?: return null
        return FocusSession(hitId = p[0], startedAtMillis = started, partyId = p[2], day = p[3], n = n)
    }

    fun setActiveSession(s: FocusSession?) {
        if (s == null) sp.edit().remove(K_SESSION).apply()
        else sp.edit().putString(K_SESSION, "${s.hitId}|${s.startedAtMillis}|${s.partyId}|${s.day}|${s.n}").apply()
    }

    /** "Delete my data" / turn co-op off: forget everything co-op kept on this phone. */
    fun clearAll() {
        sp.edit().clear().apply()
        _enabled.value = false
    }

    companion object {
        /** Co-op name: no line breaks / control characters, trimmed, at most 20 characters (same as the rules). */
        fun sanitizeNick(value: String): String = value.filter { !it.isISOControl() }.trim().take(20)

        const val K_ENABLED = "enabled"
        const val K_NICK = "nickname"
        const val K_COLOUR = "colour"
        const val K_CODE = "code"
        const val K_PARTY = "party_id"
        const val K_SKIN = "skin_unlocked"
        const val K_PARTY_WEEK = "party_week"
        const val K_SEEN = "seen_hits"
        const val K_SESSION = "session"
    }
}
