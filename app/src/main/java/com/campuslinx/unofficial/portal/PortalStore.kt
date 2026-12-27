package com.campuslinx.unofficial.portal

import android.content.Context
import android.content.SharedPreferences
import com.campuslinx.unofficial.data.PortalAttendance
import com.campuslinx.unofficial.data.PortalTimetable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything saved from the official portal for the signed-in account: the session token (so the
 * user does not have to sign in again every time) plus the last downloaded profile, attendance,
 * results and timetable. The password and captcha are never written here.
 *
 * Encrypted with an Android Keystore key in a private SharedPreferences file ("campuslinx_portal"). The same snapshot is
 * exposed as a StateFlow so every screen shows the cached data at once, even while the portal is
 * down or slow.
 */
data class PortalSnapshot(
    val account: PortalSessionData? = null,
    val profile: JSONObject? = null,
    val attendanceHeader: JSONObject? = null,
    /** Rows keyed by "stynumber|registrationid". */
    val attendanceRows: Map<String, JSONArray> = emptyMap(),
    val results: JSONObject? = null,
    /** "No results are published for this account yet." when the portal has nothing yet. */
    val resultsNote: String = "",
    val resultsError: String = "",
    val resultsAt: Long = 0L,
    val resultsAttempt: Long = 0L,
    val timetableRegs: List<TimetableReg> = emptyList(),
    /** When the term list was last received from the portal (0 = never); tells "no terms" from "not loaded". */
    val timetableRegsAt: Long = 0L,
    val timetableRegAuto: String? = null,
    val timetableRegId: String? = null,
    val timetableInfo: JSONObject? = null,
    val timetable: PortalTimetable.Result? = null,
    val lastSyncAt: Long = 0L,
    val nextRefreshAt: Long = 0L,
    val failures: Int = 0,
    val lastAttemptAt: Long = 0L,
    val lastError: String = "",
    val refreshing: Boolean = false,
    val needsSignIn: Boolean = false,
    val needsGate: Boolean = false,
) {
    /** Attendance rows of the current term (falls back to whatever rows are cached). */
    val currentAttendanceKey: String?
        get() {
            currentKey(attendanceHeader, attendanceRows)?.let { return it }
            return attendanceRows.keys.firstOrNull()
        }

    /** Real attendance for the main Attendance tab and Home. Empty until the first sync. */
    val attendance: PortalAttendance.Summary by lazy {
        PortalAttendance.summary(currentAttendanceKey?.let { attendanceRows[it] })
    }

    companion object {
        fun currentKey(header: JSONObject?, rows: Map<String, JSONArray>): String? {
            if (header == null || rows.isEmpty()) return null
            val h = header.optJSONArray("headerlist")?.optJSONObject(0) ?: return null
            val sem = header.optJSONArray("semlist")?.optJSONObject(0) ?: return null
            val regId = PortalStore.regIdOf(sem)
            if (regId.isBlank()) return null
            val key = PortalStore.rowKey(h.opt("stynumber") ?: h.opt("semester"), regId)
            return key.takeIf { it in rows }
        }
    }
}

object PortalStore {
    private const val FILE = "campuslinx_portal"

    private const val VAULT = "encrypted_portal_v1"
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var sp: SharedPreferences? = null

    private val _snapshot = MutableStateFlow(PortalSnapshot())
    val snapshot: StateFlow<PortalSnapshot> = _snapshot

    /** Call once from MainActivity before any screen reads [snapshot]. */
    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        sp = prefs
        val loaded = runCatching { load(prefs) }.getOrElse {
            // A missing device key or unreadable cache requires signing in again.
            prefs.edit().clear().apply()
            PortalSnapshot()
        }
        _snapshot.value = loaded
        if (!prefs.contains(VAULT) && prefs.all.isNotEmpty()) write(loaded)
        seedMemory(loaded)
    }

    @Synchronized
    fun signIn(session: PortalSessionData) {
        val fresh = PortalSnapshot(
            account = session,
            timetableRegs = emptyList(),
            timetableRegId = null,
            timetableRegAuto = null,
        )
        sp?.edit()?.clear()?.apply()
        commit(fresh)
        PortalSession.clear()
        PortalSession.data = session
    }

    @Synchronized
    fun signOut() {
        sp?.edit()?.clear()?.apply()
        _snapshot.value = PortalSnapshot()
        PortalSession.clear()
    }

    /** Thread-safe read-modify-write of the snapshot, persisted straight away. */
    @Synchronized
    fun update(transform: (PortalSnapshot) -> PortalSnapshot) {
        commit(transform(_snapshot.value))
    }

    fun putProfile(profile: JSONObject) = update { it.copy(profile = profile) }

    fun putAttendanceHeader(header: JSONObject) = update { it.copy(attendanceHeader = header) }

    fun putAttendanceRows(key: String, rows: JSONArray) = update { snap ->
        snap.copy(attendanceRows = snap.attendanceRows + (key to rows))
    }

    fun putResults(results: JSONObject) = update { it.copy(resultsAt = System.currentTimeMillis(), results = results, resultsNote = "", resultsError = "") }

    fun putResultsNote(note: String) = update { it.copy(resultsAt = System.currentTimeMillis(), results = null, resultsNote = note, resultsError = "") }

    fun putResultsError(message: String) = update { it.copy(resultsError = message) }

    fun putTimetableRegs(regs: List<TimetableReg>) = update {
        it.copy(timetableRegs = regs, timetableRegsAt = System.currentTimeMillis())
    }

    fun putTimetable(regId: String, info: JSONObject, parsed: PortalTimetable.Result) = update {
        it.copy(timetableRegId = regId, timetableInfo = info, timetable = parsed)
    }

    fun markAutoTimetableReg(regId: String) = update { it.copy(timetableRegAuto = regId) }

    fun setRefreshing(on: Boolean) = update { it.copy(refreshing = on, lastAttemptAt = if (on) System.currentTimeMillis() else it.lastAttemptAt) }

    fun markSynced(now: Long) = update {
        it.copy(
            nextRefreshAt = now + RefreshPolicy.normal(),
            failures = 0,
            lastSyncAt = now,
            lastError = "",
            refreshing = false,
            needsSignIn = false,
            needsGate = false,
        )
    }

    fun deferRetry(message: String, retryMs: Long = 0L) = update {
        val n = (it.failures + 1).coerceIn(1, 6)
        val delay = maxOf(RefreshPolicy.failure(n), retryMs + RefreshPolicy.resume())
        it.copy(lastError = message, refreshing = false, failures = n,
            nextRefreshAt = System.currentTimeMillis() + delay)
    }

    fun putError(message: String) = update { it.copy(lastError = message, refreshing = false) }

    fun putError(message: String, needsGate: Boolean) = update {
        it.copy(lastError = message, refreshing = false, needsGate = needsGate || it.needsGate)
    }

    fun setNeedsSignIn() = update {
        it.copy(needsSignIn = true, refreshing = false, lastError = "Session expired. Sign in again to continue updates.")
    }

    fun setNeedsGate() = update {
        it.copy(needsGate = true, refreshing = false, lastError = "The portal asked for a connection check.")
    }

    fun clearNeedsGate() = update { it.copy(needsGate = false) }

    // ------------------------------------------------------------------ helpers

    /** Key used for one registration's attendance rows inside [PortalSnapshot.attendanceRows]. */
    fun rowKey(sty: Any?, regId: String): String = scalar(sty) + "|" + regId.trim()

    fun regIdOf(sem: JSONObject?): String {
        if (sem == null) return ""
        val keys = sem.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!k.equals("registrationid", ignoreCase = true) && !k.equals("registrationId", ignoreCase = true)) continue
            val v = scalar(sem.opt(k))
            if (v.isNotEmpty()) return v
        }
        return ""
    }

    fun scalar(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is String -> v.trim().let { if (it == "null") "" else it }
        is Number -> if (v.toDouble() == v.toLong().toDouble()) v.toLong().toString() else v.toString()
        is Boolean -> v.toString()
        else -> ""
    }

    // ------------------------------------------------------------------ persistence

    private fun commit(next: PortalSnapshot) {
        _snapshot.value = next
        write(next)
        seedMemory(next)
    }

    private fun load(p: SharedPreferences): PortalSnapshot {
        val saved = p.getString(VAULT, null)?.let {
            JSONObject(PortalVault.open(it))
        } ?: JSONObject(p.all)
        fun string(key: String) = saved.opt(key) as? String
        val account = string(K_ACCOUNT)?.let { runCatching { accountFrom(JSONObject(it)) }.getOrNull() }
            ?: return PortalSnapshot()
        fun obj(key: String): JSONObject? =
            string(key)?.takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() }

        val rows = LinkedHashMap<String, JSONArray>()
        obj(K_ROWS)?.let { all ->
            val keys = all.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                all.optJSONArray(k)?.let { rows[k] = it }
            }
        }
        val regs = ArrayList<TimetableReg>()
        obj(K_REGS)?.let { arrObj ->
            // stored as {"list":[{id,code}]}
            val list = arrObj.optJSONArray("list") ?: JSONArray()
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) regs.add(TimetableReg(id, o.optString("code")))
            }
        }
        val info = obj(K_TABLE_INFO)
        val parsed = if (info != null) PortalTimetable.parse(info) else null
        return PortalSnapshot(
            account = account,
            profile = obj(K_PROFILE),
            attendanceHeader = obj(K_HEADER),
            attendanceRows = rows,
            results = obj(K_RESULTS),
            resultsNote = string(K_RESULTS_NOTE) ?: "",
            resultsAt = saved.optLong("resultsAt"),
            resultsAttempt = saved.optLong("resultsAttempt"),
            resultsError = string("resultsError").orEmpty(),
            timetableRegs = regs,
            timetableRegsAt = saved.optLong(K_REGS_AT, 0L),
            timetableRegAuto = string(K_REG_AUTO),
            timetableRegId = string(K_REG_ID),
            timetableInfo = info,
            timetable = parsed,
            lastSyncAt = saved.optLong(K_LAST_SYNC, 0L),
            nextRefreshAt = saved.optLong("nextRefreshAt"),
            failures = saved.optInt("failures"),
            lastAttemptAt = saved.optLong(K_LAST_ATTEMPT, 0L),
            lastError = "",
            refreshing = false,
            needsSignIn = saved.optBoolean(K_NEEDS_SIGN_IN, false),
            needsGate = saved.optBoolean("verification"),
        )
    }

    private fun write(snap: PortalSnapshot) {
        val p = sp ?: return
        if (snap.account == null) {
            p.edit().clear().apply()
            return
        }
        writer.execute {
            if (snapshot.value !== snap) return@execute
            val encrypted = runCatching { PortalVault.seal(serialize(snap)) }.getOrNull() ?: return@execute
            synchronized(this) {
                // A queued write must never restore a signed-out or switched account.
                if (snapshot.value === snap) {
                    p.edit().clear().putString(VAULT, encrypted).apply()
                }
            }
        }
    }

    private fun serialize(snap: PortalSnapshot): String {
        val account = requireNotNull(snap.account)
        val e = JSONObject()
        e.put(K_ACCOUNT, accountTo(account).toString())
        e.put(K_PROFILE, snap.profile?.toString())
        e.put(K_HEADER, snap.attendanceHeader?.toString())
        val rows = JSONObject()
        for ((k, v) in snap.attendanceRows) rows.put(k, v)
        e.put(K_ROWS, rows.toString())
        e.put(K_RESULTS, snap.results?.toString())
        e.put(K_RESULTS_NOTE, snap.resultsNote)
        e.put("resultsAt", snap.resultsAt)
        e.put("resultsAttempt", snap.resultsAttempt)
        e.put("resultsError", snap.resultsError)
        val regs = JSONArray()
        for (r in snap.timetableRegs) regs.put(JSONObject().put("id", r.id).put("code", r.code))
        e.put(K_REGS, JSONObject().put("list", regs).toString())
        e.put(K_REGS_AT, snap.timetableRegsAt)
        e.put(K_REG_AUTO, snap.timetableRegAuto)
        e.put(K_REG_ID, snap.timetableRegId)
        e.put(K_TABLE_INFO, snap.timetableInfo?.toString())
        e.put(K_LAST_SYNC, snap.lastSyncAt)
        e.put(K_LAST_ATTEMPT, snap.lastAttemptAt)
        e.put(K_NEEDS_SIGN_IN, snap.needsSignIn)
        e.put("nextRefreshAt", snap.nextRefreshAt)
        e.put("failures", snap.failures)
        e.put("verification", snap.needsGate)
        return e.toString()
    }

    private fun accountTo(a: PortalSessionData): JSONObject {
        val inst = JSONArray()
        for (i in a.institutes) inst.put(JSONObject().put("value", i.value).put("label", i.label))
        return JSONObject()
            .put("token", a.token)
            .put("instituteId", a.instituteId)
            .put("instituteName", a.instituteName)
            .put("name", a.name)
            .put("enrollmentNo", a.enrollmentNo)
            .put("expiredPassword", a.expiredPassword)
            .put("userId", a.userId)
            .put("institutes", inst)
    }

    private fun accountFrom(o: JSONObject): PortalSessionData {
        val list = ArrayList<Institute>()
        val arr = o.optJSONArray("institutes") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val x = arr.optJSONObject(i) ?: continue
            val v = x.optString("value")
            if (v.isNotBlank()) list.add(Institute(v, x.optString("label")))
        }
        return PortalSessionData(
            token = o.optString("token"),
            instituteId = o.optString("instituteId"),
            instituteName = o.optString("instituteName"),
            name = o.optString("name"),
            enrollmentNo = o.optString("enrollmentNo"),
            institutes = list,
            expiredPassword = o.optBoolean("expiredPassword", false),
            userId = o.optString("userId"),
        )
    }

    /** Keeps the legacy in-memory [PortalSession] caches aligned with the saved snapshot. */
    private fun seedMemory(snap: PortalSnapshot) {
        val account = snap.account
        if (account == null) {
            PortalSession.clear()
            return
        }
        PortalSession.data = account
        PortalSession.profile = snap.profile
        PortalSession.attendanceHeader = snap.attendanceHeader
        PortalSession.attendanceRows = snap.currentAttendanceKey?.let { snap.attendanceRows[it] }
        PortalSession.results = snap.results
        PortalSession.timetableRegs = snap.timetableRegs.takeIf { it.isNotEmpty() }
        PortalSession.timetableRegId = snap.timetableRegId
        PortalSession.timetableInfo = snap.timetableInfo
    }

    private const val K_ACCOUNT = "account"
    private const val K_PROFILE = "profile"
    private const val K_HEADER = "attendance_header"
    private const val K_ROWS = "attendance_rows"
    private const val K_RESULTS = "results"
    private const val K_RESULTS_NOTE = "results_note"
    private const val K_REGS = "timetable_regs"
    private const val K_REGS_AT = "timetable_regs_at"
    private const val K_REG_AUTO = "timetable_reg_auto"
    private const val K_REG_ID = "timetable_reg_id"
    private const val K_TABLE_INFO = "timetable_info"
    private const val K_LAST_SYNC = "last_sync"
    private const val K_LAST_ATTEMPT = "last_attempt"
    private const val K_NEEDS_SIGN_IN = "needs_sign_in"
}

/** "Updated just now" / "Updated 3 min ago" / "Updated 2 h ago" / "Not updated yet". Pure helper. */
fun updatedAgoText(lastSyncAt: Long, now: Long): String {
    if (lastSyncAt <= 0L) return "Not updated yet"
    val sec = ((now - lastSyncAt) / 1000L).coerceAtLeast(0L)
    return when {
        sec < 45L -> "Updated just now"
        sec < 3600L -> "Updated ${(sec / 60L).coerceAtLeast(1L)} min ago"
        sec < 86_400L -> "Updated ${sec / 3600L} h ago"
        else -> "Updated ${sec / 86_400L} d ago"
    }
}
