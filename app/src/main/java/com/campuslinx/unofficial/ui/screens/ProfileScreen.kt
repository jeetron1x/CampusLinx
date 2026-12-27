package com.campuslinx.unofficial.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.portal.PortalSync
import com.campuslinx.unofficial.portal.updatedAgoText
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.components.ScreenHeader
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.components.rememberSystemAnimationsOn
import com.campuslinx.unofficial.ui.theme.CL
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Profile tab: one dashboard for the signed-in portal account. Everything shown here is real data
 * from the saved [PortalStore] snapshot (account, attendance, results, timetable) and stays visible
 * when the portal is down. The logo hero reuses the same animated mark as the sign-in screen.
 */
@Composable
fun ProfileScreen(
    prefs: Prefs,
    onOpenPortal: () -> Unit = {},
) {
    val snap by PortalStore.snapshot.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val animationsOn = rememberSystemAnimationsOn()
    val session = snap.account
    val summary = snap.attendance
    val hasAttendance = summary.subjects.isNotEmpty()
    val overall = summary.overallPercent
    val attendancePct = if (overall % 1.0 == 0.0) {
        "${overall.toInt()}%"
    } else {
        String.format(Locale.US, "%.1f%%", overall)
    }
    val sems = remember(snap.results) {
        snap.results?.let { firstObjectArray(it, "semesterList") } ?: emptyList()
    }
    val firstSem = sems.firstOrNull()
    val firstSemTitle = firstSem?.valueAny("semesterDesc", "semesterdesc", "semdesc", "semester", "description")
        .orEmpty()
        .ifBlank { "Semester ${firstSem?.valueAny("stynumber", "semesternumber").orEmpty()}" }
    val firstSgpa = firstSem?.valueAny("sgpa", "SGPA").orEmpty()
    val slots = snap.timetable?.slots.orEmpty()
    val todayClasses = remember(slots) { slots.count { it.day == LocalDate.now().dayOfWeek.value } }
    val weekClasses = remember(slots) { slots.count { it.day in 1..6 } }
    val now = remember(snap.lastSyncAt) { System.currentTimeMillis() }
    val onRefresh: () -> Unit = { scope.launch { PortalSync.refresh(prefs) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                eyebrow = "Profile",
                title = "Your dashboard",
                subtitle = if (snap.lastSyncAt > 0L) {
                    "Live from the official portal · ${updatedAgoText(snap.lastSyncAt, now)}"
                } else {
                    "Live from the official portal"
                },
            )
        }

        // ---- Logo hero + account identity ----
        item {
            NotchedCard(
                modifier = Modifier.fillMaxWidth(),
                radius = 24.dp,
                notch = 16.dp,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AnimatedLoginLogo(animationsOn = animationsOn, dimension = 112.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = session?.name?.ifBlank { "Student" } ?: "Student",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = CL.Sand,
                        textAlign = TextAlign.Center,
                    )
                    val enrollment = session?.enrollmentNo.orEmpty()
                    if (enrollment.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = enrollment,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CL.Corona,
                            textAlign = TextAlign.Center,
                        )
                    }
                    val institute = session?.instituteName.orEmpty()
                    if (institute.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = institute,
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Saved on this phone. Works even when the portal is down.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CL.SandMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // ---- Attendance + Results summary ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NotchedCard(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 150.dp),
                    radius = 20.dp,
                    notch = 12.dp,
                ) {
                    Text("ATTENDANCE", style = MaterialTheme.typography.labelSmall, color = CL.SandMuted)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (hasAttendance) attendancePct else "—",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = CL.Sand,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (hasAttendance) {
                        Text(
                            text = "${summary.overallPresent} of ${summary.overallTotal} classes",
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.SandMuted,
                        )
                        Spacer(Modifier.height(8.dp))
                        val below = summary.subjectsBelow75
                        if (summary.isSunlit) {
                            Pill("ALL SAFE", CL.Lagoon)
                        } else {
                            Pill("$below BELOW 75%", CL.Laterite)
                        }
                    } else {
                        Text(
                            text = "No attendance saved yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.SandMuted,
                        )
                    }
                }
                NotchedCard(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 150.dp),
                    radius = 20.dp,
                    notch = 12.dp,
                ) {
                    Text("RESULTS", style = MaterialTheme.typography.labelSmall, color = CL.SandMuted)
                    Spacer(Modifier.height(8.dp))
                    if (sems.isNotEmpty()) {
                        Text(
                            text = "${sems.size}",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = CL.Sand,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (sems.size == 1) "semester published" else "semesters published",
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.SandMuted,
                        )
                        if (firstSemTitle.isNotBlank() && firstSgpa.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Pill("$firstSemTitle · $firstSgpa", CL.Marigold)
                        }
                    } else {
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = CL.Sand,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = snap.resultsNote.ifBlank { "No results are published for this account yet." },
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.SandMuted,
                        )
                    }
                }
            }
        }

        // ---- Timetable summary ----
        item {
            NotchedCard(
                modifier = Modifier.fillMaxWidth(),
                radius = 20.dp,
                notch = 12.dp,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("TIMETABLE", style = MaterialTheme.typography.labelSmall, color = CL.SandMuted)
                        Spacer(Modifier.height(6.dp))
                        if (slots.isNotEmpty()) {
                            Text(
                                text = "$weekClasses classes this week",
                                style = MaterialTheme.typography.titleMedium,
                                color = CL.Sand,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (todayClasses > 0) {
                                    "$todayClasses scheduled for today"
                                } else {
                                    "Nothing scheduled for today"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = CL.SandMuted,
                            )
                        } else {
                            Text(
                                text = "No timetable saved yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = CL.Sand,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "The portal timetable is picked up automatically on the next sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CL.SandMuted,
                            )
                        }
                    }
                    if (slots.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        Pill("$todayClasses TODAY", if (todayClasses > 0) CL.Marigold else CL.MoonMuted)
                    }
                }
            }
        }

        // ---- Sync status / last error ----
        if (snap.lastError.isNotBlank() || snap.needsSignIn) {
            item {
                NotchedCard(
                    modifier = Modifier.fillMaxWidth(),
                    radius = 20.dp,
                    notch = 12.dp,
                    containerColor = CL.Laterite.copy(alpha = 0.14f),
                    borderColor = CL.Laterite.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = if (snap.needsSignIn) {
                            "Portal session expired. Sign in again from the Portal page to keep data fresh. Saved data stays visible."
                        } else {
                            snap.lastError
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.Sand,
                    )
                }
            }
        }

        // ---- Actions ----
        item {
            Column(Modifier.fillMaxWidth()) {
                PrimaryButton(
                    text = if (snap.refreshing) "Refreshing…" else "Refresh data",
                    onClick = onRefresh,
                    enabled = !snap.refreshing,
                    icon = AppIcons.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = "Open portal account",
                    onClick = onOpenPortal,
                    icon = AppIcons.External,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
