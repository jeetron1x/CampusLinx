package com.campuslinx.unofficial.portal

import com.campuslinx.unofficial.data.PortalTimetable
import com.campuslinx.unofficial.data.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Keeps the saved portal data fresh. One call downloads profile, attendance (header + current
 * registration's rows), results and the class timetable, saves them through [PortalStore] and
 * auto-saves a readable timetable into [Prefs] so Home's "Today's classes" updates by itself.
 *
 * Failure policy: cached data is never wiped by a failed refresh.
 *  - Cloudflare check needed -> needsGate (the caller can show the connection check WebView).
 *  - Token/session lost      -> needsSignIn (the user signs in again; cached data stays visible).
 *  - Portal down / any error -> lastError is shown, old values stay on screen.
 */
object PortalSync {
    private val mutex = Mutex()

    // Call only while the app is foregrounded. A new sign-in gets immediate data.
    suspend fun foreground(prefs: Prefs) {
        var resumed = true
        while (true) {
            val snap = PortalStore.snapshot.value
            if (snap.account == null || snap.needsSignIn || snap.needsGate) return
            val now = System.currentTimeMillis()
            val remaining = snap.nextRefreshAt - now
            if (remaining in 1..86_600_000L) {
                kotlinx.coroutines.delay(remaining.coerceAtMost(60_000L))
            } else if (resumed && snap.lastAttemptAt > 0L) {
                kotlinx.coroutines.delay(RefreshPolicy.resume())
            } else {
                refresh(prefs, automatic = true)
                kotlinx.coroutines.delay(5_000L)
            }
            resumed = false
        }
    }

    private inline fun current(session: PortalSessionData, block: () -> Unit) {
        synchronized(PortalStore) {
            if (PortalStore.snapshot.value.account !== session) throw CancellationException("Signed-in account changed")
            block()
        }
    }

    suspend fun refresh(prefs: Prefs, verified: Boolean = false, automatic: Boolean = false): Boolean {
        if (!mutex.tryLock()) return false
        return try {
            val snap = PortalStore.snapshot.value
            val s = snap.account ?: return false
            val now = System.currentTimeMillis()
            if (snap.needsSignIn || snap.needsGate) return false
            if (!verified && !RefreshPolicy.manualAllowed(now, snap.lastAttemptAt)) return false
            if (automatic && snap.nextRefreshAt - now in 1..86_600_000L) return false
            current(s) { PortalStore.setRefreshing(true) }
            try {
                val profile = PortalApi.profile(s.token, s.instituteId)
                current(s) { PortalStore.putProfile(profile) }

                val header = PortalApi.attendanceHeader(s.token, s.instituteId)
                current(s) { PortalStore.putAttendanceHeader(header) }
                val attendanceComplete = soft {
                    val h = header.optJSONArray("headerlist")?.optJSONObject(0)
                    val sem = header.optJSONArray("semlist")?.optJSONObject(0)
                    val regId = PortalStore.regIdOf(sem)
                    if (h != null && regId.isNotBlank()) {
                        val key = PortalStore.rowKey(h.opt("stynumber") ?: h.opt("semester"), regId)
                        val rows = PortalApi.attendanceRows(s.token, s.instituteId, h.opt("stynumber") ?: h.opt("semester") ?: "", regId)
                        current(s) { PortalStore.putAttendanceRows(key, rows) }
                    }
                    true
                } ?: false

                if (RefreshPolicy.manualAllowed(System.currentTimeMillis(), snap.resultsAttempt)) {
                    fetchResults(s)
                }

                val regs = soft { PortalApi.timetableRegs(s.token, s.instituteId) }
                if (regs != null) {
                    current(s) { PortalStore.putTimetableRegs(regs) }
                    val preferred = PortalStore.snapshot.value.timetableRegAuto
                    val reg = regs.firstOrNull { it.id == preferred } ?: regs.firstOrNull()
                    if (reg != null) {
                        val info = soft { PortalApi.timetable(s.token, s.instituteId, reg.id) }
                        if (info != null) {
                            val parsed = PortalTimetable.parse(info)
                            current(s) { PortalStore.putTimetable(reg.id, info, parsed) }
                            if (PortalStore.snapshot.value.timetableRegAuto == null) {
                                current(s) { PortalStore.markAutoTimetableReg(reg.id) }
                            }
                            if (parsed.slots.isNotEmpty() && prefs.timetable.value != parsed.slots) {
                                current(s) { prefs.saveTimetable(parsed.slots) }
                            }
                        }
                    }
                }
                if (attendanceComplete) {
                    current(s) { PortalStore.markSynced(System.currentTimeMillis()) }
                    true
                } else {
                    current(s) { PortalStore.deferRetry("Attendance could not be updated. Showing saved records.") }
                    false
                }
            } catch (e: CloudflareCheckNeeded) {
                current(s) { PortalStore.setNeedsGate() }
                false
            } catch (e: PortalAuthLost) {
                current(s) { PortalStore.setNeedsSignIn() }
                false
            } catch (e: PortalThrottled) {
                current(s) { PortalStore.deferRetry(e.message.orEmpty(), e.waitMs) }
                false
            } catch (e: PortalException) {
                current(s) { PortalStore.deferRetry(e.message ?: "The portal refused the request. Try again.") }
                false
            } catch (e: CancellationException) {
                current(s) { PortalStore.setRefreshing(false) }
                throw e
            } catch (e: Exception) {
                current(s) { PortalStore.deferRetry("Could not reach the portal. Check your internet and try again.") }
                false
            }
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun fetchResults(s: PortalSessionData) {
        current(s) { PortalStore.update { it.copy(resultsAttempt = System.currentTimeMillis()) } }
        try {
            val results = PortalApi.results(s.token, s.instituteId)
            current(s) { PortalStore.putResults(results) }
        } catch (e: PortalThrottled) {
            throw e
        } catch (e: PortalAuthLost) {
            throw e
        } catch (e: PortalException) {
            val m = e.message.orEmpty()
            if (m.startsWith("No results are published", ignoreCase = true)) {
                current(s) { PortalStore.putResultsNote(m) }
            } else {
                current(s) { PortalStore.putResultsError(m) }
            }
        }

    }

    /** Retry only the results service. A retry must not change attendance or its freshness. */
    suspend fun retryResults() {
        if (!mutex.tryLock()) return
        try {
            val snap = PortalStore.snapshot.value
            val session = snap.account ?: return
            if (snap.needsGate || snap.needsSignIn ||
                !RefreshPolicy.manualAllowed(System.currentTimeMillis(), snap.resultsAttempt)) return
            current(session) { PortalStore.update { it.copy(refreshing = true) } }
            try {
                fetchResults(session)
            } catch (e: PortalThrottled) {
                current(session) { PortalStore.putResultsError(e.message.orEmpty()) }
            } catch (e: CloudflareCheckNeeded) {
                current(session) { PortalStore.setNeedsGate() }
            } catch (e: PortalAuthLost) {
                current(session) { PortalStore.setNeedsSignIn() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current(session) { PortalStore.putResultsError("Results could not be updated. Please retry later.") }
            } finally {
                current(session) { PortalStore.setRefreshing(false) }
            }
        } finally {
            mutex.unlock()
        }
    }

    /** Loads attendance rows for another registration of the same student (term switcher on the Attendance tab). */
    suspend fun refreshRows(prefs: Prefs, sty: Any?, regId: String): Boolean {
        if (regId.isBlank()) return false
        return mutex.withLock {
            val snap = PortalStore.snapshot.value
            val s = snap.account ?: return@withLock false
            if (snap.needsSignIn || snap.needsGate) return@withLock false
            val key = PortalStore.rowKey(sty, regId)
            if (snap.attendanceRows.containsKey(key)) return@withLock true
            try {
                val rows = PortalApi.attendanceRows(s.token, s.instituteId, sty ?: "", regId)
                current(s) { PortalStore.putAttendanceRows(PortalStore.rowKey(sty, regId), rows) }
                true
            } catch (e: CloudflareCheckNeeded) {
                current(s) { PortalStore.setNeedsGate() }
                false
            } catch (e: PortalAuthLost) {
                current(s) { PortalStore.setNeedsSignIn() }
                false
            } catch (e: PortalException) {
                current(s) { PortalStore.putError(e.message ?: "The portal refused the attendance request. Try again.") }
                false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current(s) { PortalStore.putError("Could not reach the portal. Check your internet and try again.") }
                false
            }
        }
    }

    /**
     * Shows the timetable of another term (term picker inside the Portal timetable tab) and saves it
     * straight away when it has readable classes, so Home follows the user's chosen term.
     */
    suspend fun selectTimetableReg(prefs: Prefs, regId: String): Boolean {
        return mutex.withLock {
            val snap = PortalStore.snapshot.value
            val s = snap.account ?: return@withLock false
            if (snap.needsSignIn || snap.needsGate) return@withLock false
            try {
                val info = PortalApi.timetable(s.token, s.instituteId, regId)
                val parsed = PortalTimetable.parse(info)
                current(s) { PortalStore.putTimetable(regId, info, parsed) }
                current(s) { PortalStore.markAutoTimetableReg(regId) }
                if (parsed.slots.isNotEmpty() && prefs.timetable.value != parsed.slots) {
                    current(s) { prefs.saveTimetable(parsed.slots) }
                }
                true
            } catch (e: CloudflareCheckNeeded) {
                current(s) { PortalStore.setNeedsGate() }
                false
            } catch (e: PortalAuthLost) {
                current(s) { PortalStore.setNeedsSignIn() }
                false
            } catch (e: PortalException) {
                current(s) { PortalStore.putError(e.message ?: "The portal refused the timetable request. Try again.") }
                false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current(s) { PortalStore.putError("Could not reach the portal. Check your internet and try again.") }
                false
            }
        }
    }

    /** Result-level soft failure: returns null on ordinary portal errors, but never hides gate/auth loss. */
    private inline fun <T> soft(block: () -> T): T? = try {
        block()
    } catch (e: CloudflareCheckNeeded) {
        throw e
    } catch (e: PortalAuthLost) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: PortalThrottled) {
        throw e
    } catch (e: PortalException) {
        null
    } catch (e: Exception) {
        null
    }
}

/** JSON helpers shared by the sync layer (kept tiny and side-effect free). */
internal fun JSONObject.optTrimmed(name: String): String = optString(name).trim().takeUnless { it == "null" }.orEmpty()
