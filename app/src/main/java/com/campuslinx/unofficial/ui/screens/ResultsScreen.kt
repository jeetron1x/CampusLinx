package com.campuslinx.unofficial.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.portal.PortalSync
import com.campuslinx.unofficial.portal.updatedAgoText
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.ScreenHeader
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.theme.CL
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Results tab: reads the semester list the sync saved from the official portal. Tapping a semester
 * opens the same subject-by-subject dialog the Portal overlay uses. Nothing is invented here: when
 * the portal has no results yet, the portal's own note is shown.
 */
@Composable
fun ResultsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by PortalStore.snapshot.collectAsStateWithLifecycle()
    var detailFor by remember { mutableStateOf<JSONObject?>(null) }

    val data = snap.results
    val sems = remember(data) { if (data != null) firstObjectArray(data, "semesterList") else emptyList() }
    val onRefresh: () -> Unit = { scope.launch { PortalSync.retryResults() } }
    val missing = data == null && snap.resultsNote.isBlank() && snap.lastSyncAt > 0L
    val failed = missing || snap.resultsError.isNotBlank() || (sems.isEmpty() && snap.lastError.isNotBlank())
    var remaining by remember(snap.resultsAttempt) { mutableStateOf(0L) }
    LaunchedEffect(snap.resultsAttempt, failed) {
        if (failed) do {
            remaining = ((snap.resultsAttempt + 30_000L - System.currentTimeMillis() + 999L) / 1000L).coerceIn(0L, 30L)
            if (remaining > 0) kotlinx.coroutines.delay(1000L)
        } while (remaining > 0)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                eyebrow = "Results",
                title = "Results",
                subtitle = if (sems.isNotEmpty()) {
                    "Saved results · ${updatedAgoText(snap.resultsAt, System.currentTimeMillis())}"
                } else {
                    "Live from the official portal"
                },
            )
        }

        if (failed && !snap.refreshing) {
            item {
                NotchedCard(radius = 20.dp, notch = 10.dp) {
                    Text(snap.resultsError.ifBlank { snap.lastError.ifBlank { "No results are saved yet. Check the portal for updates." } },
                        style = MaterialTheme.typography.bodyMedium, color = CL.Sand)
                    Spacer(Modifier.height(12.dp))
                    if (!snap.needsSignIn && !snap.needsGate) {
                        SecondaryButton(
                            text = if (remaining > 0L) "Retry in ${remaining}s" else "Retry results",
                            onClick = onRefresh, modifier = Modifier.fillMaxWidth(), enabled = remaining == 0L
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    SecondaryButton("Open official portal", { openInChrome(context, OfficialLinks.PORTAL) },
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
        when {
            sems.isNotEmpty() -> {
                item {
                    Text(
                        text = "Semesters",
                        style = MaterialTheme.typography.titleLarge,
                        color = CL.Sand,
                    )
                }
                itemsIndexed(sems, key = { i, sem -> "${i}_${sem.valueAny("stynumber", "semesternumber")}" }) { _, sem ->
                    val title = sem.valueAny("semesterDesc", "semesterdesc", "semdesc", "semester", "description")
                        .ifBlank { "Semester ${sem.valueAny("stynumber", "semesternumber")}" }
                    val sgpa = sem.valueAny("sgpa", "SGPA")
                    val cgpa = sem.valueAny("cgpa", "CGPA")
                    NotchedCard(
                        modifier = Modifier.fillMaxWidth(),
                        radius = 20.dp,
                        notch = 10.dp,
                        containerColor = CL.Dusk,
                        onClick = { detailFor = sem },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, color = CL.Sand)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (sgpa.isNotBlank()) Pill("SGPA $sgpa", CL.Lagoon)
                                    if (cgpa.isNotBlank()) Pill("CGPA $cgpa", CL.Marigold)
                                }
                            }
                            Text(
                                text = "View subjects",
                                style = MaterialTheme.typography.labelSmall,
                                color = CL.SandMuted,
                            )
                        }
                    }
                }
            }

            !failed && (data != null || snap.resultsNote.isNotBlank()) -> {
                item {
                    NotchedCard(radius = 24.dp, notch = 16.dp, contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = snap.resultsNote.ifBlank { "No results are published for this account yet." },
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                }
            }

            snap.refreshing || (snap.lastSyncAt == 0L && snap.lastError.isBlank() && !snap.needsSignIn && !snap.needsGate) -> {
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = CL.Marigold, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("Loading from the portal…", style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
                        }
                    }
                }
            }

            failed -> Unit

            else -> {
                item {
                    NotchedCard(radius = 24.dp, notch = 16.dp, contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = "No results are published for this account yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                }
            }
        }
    }

    val detail = detailFor
    val session = snap.account
    if (detail != null && session != null) {
        ResultDetailDialog(
            session = session,
            sem = detail,
            onNeedGate = { PortalStore.setNeedsGate() },
            onDismiss = { detailFor = null },
        )
    }
}
