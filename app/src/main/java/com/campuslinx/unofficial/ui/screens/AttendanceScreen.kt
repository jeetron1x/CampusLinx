package com.campuslinx.unofficial.ui.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.portal.updatedAgoText
import com.campuslinx.unofficial.ui.theme.CL
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

data class Subject(val name: String, val present: Int, val total: Int) {
    val percent get() = if (total == 0) 0f else present * 100f / total
    val low get() = total > 0 && 4 * present < 3 * total
    val canMiss get() = if (low) 0 else (4 * present - 3 * total) / 3
    val mustAttend get() = if (low) 3 * total - 4 * present else 0
}

/** sun_sheet.png: one frame per column (96 px), one eclipse level per row (row 0 = clear sun). */
private const val SUN_FRAMES = 12
private const val SUN_ROWS = 4
private const val SUN_FRAME_MS = 100

private fun pct(value: Float): String = String.format(Locale.US, "%.1f%%", value)

private fun classes(n: Int) = if (n == 1) "1 class" else "$n classes"

/**
 * The Attendance tab: compact title, updated time and error note, with the live portal figures
 * passed into the question-first page below. Only subjects that actually had classes are shown
 * (a 0/0 row says nothing about skipping).
 */
@Composable
fun AttendanceTab(animationsOn: Boolean = true) {
    val snap by PortalStore.snapshot.collectAsStateWithLifecycle()
    val subjects = remember(snap.attendance) {
        snap.attendance.subjects.filter { it.total > 0 }.map { Subject(it.name, it.present, it.total) }
    }

    // Keeps "Updated X min ago" fresh without touching the portal.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snap.lastSyncAt) {
        now = System.currentTimeMillis()
        while (true) {
            delay(10_000)
            now = System.currentTimeMillis()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // No small "ATTENDANCE" label above the title; tight gaps so the header and the first
        // subject cards show without scrolling.
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
            Text("Your attendance", style = MaterialTheme.typography.headlineLarge, color = CL.Sand)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (snap.lastSyncAt > 0L) {
                    "Live from the official portal · ${updatedAgoText(snap.lastSyncAt, now)}"
                } else {
                    "Live from the official portal"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = CL.SandMuted,
            )
        }
        if (snap.lastError.isNotBlank() && !snap.refreshing) {
            Text(
                text = "${snap.lastError} Showing saved figures.",
                style = MaterialTheme.typography.labelSmall,
                color = CL.SandMuted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AttendanceScreen(
                subjects = subjects,
                // Bottom padding so the nav bar hides nothing.
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
                animationsOn = animationsOn,
            )
        }
    }
}

/**
 * Answers one question: "can I skip, and what must I attend?"
 * [subjects] are the live portal figures; the planner below never changes them.
 * [animationsOn] = false (system animations off) stops looping motion and makes changes instant.
 */
@Composable
fun AttendanceScreen(
    subjects: List<Subject>,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    animationsOn: Boolean = true,
) {
    val sorted = subjects.sortedBy { it.percent }
    val low = sorted.filter { it.low }
    val present = subjects.sumOf { it.present }
    val total = subjects.sumOf { it.total }
    val overall = Subject("Overall", present, total)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Hero(overall, low, animationsOn) }
        if (subjects.isEmpty()) {
            item {
                Text(
                    "No attendance yet. Open More \u2192 Portal and tap Refresh.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CL.MoonMuted,
                )
            }
        }
        itemsIndexed(sorted) { index, subject -> SubjectCard(subject, animationsOn, index) }
    }
}

/** A looping value that rests at [offValue] when animations are off (no motion, no loop running). */
@Composable
private fun rememberLoop(
    animationsOn: Boolean,
    offValue: Float,
    initial: Float,
    target: Float,
    spec: InfiniteRepeatableSpec<Float>,
    label: String,
): Float {
    if (!animationsOn) return offValue
    val value by rememberInfiniteTransition(label = label).animateFloat(initial, target, spec, label = label)
    return value
}

@Composable
private fun Hero(overall: Subject, low: List<Subject>, animationsOn: Boolean) {
    val sheet = ImageBitmap.imageResource(R.drawable.sun_sheet)
    // 12 frames per eclipse level, 100 ms each. The eclipse grows as more subjects fall below 75%:
    // row 0 = clear sun, then one row per low subject (capped at the last row).
    val tick = rememberLoop(
        animationsOn, 0f, 0f, SUN_FRAMES.toFloat(),
        infiniteRepeatable(tween(SUN_FRAMES * SUN_FRAME_MS, easing = LinearEasing)), "sun",
    )
    val frame = if (animationsOn) tick.toInt() % SUN_FRAMES else 0
    val row = minOf(low.size, SUN_ROWS - 1)

    Surface(color = CL.Dusk, shape = RoundedCornerShape(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The sun art is drawn straight from the sheet: no filters, whole-number scale, whole pixels.
            Canvas(Modifier.size(104.dp)) {
                val framePx = sheet.width / SUN_FRAMES
                val scale = (size.minDimension / framePx).toInt().coerceAtLeast(1)
                val side = framePx * scale
                drawImage(
                    image = sheet,
                    srcOffset = IntOffset(frame * framePx, row * framePx),
                    srcSize = IntSize(framePx, framePx),
                    dstOffset = IntOffset(
                        ((size.width - side) / 2f).roundToInt(),
                        ((size.height - side) / 2f).roundToInt(),
                    ),
                    dstSize = IntSize(side, side),
                    filterQuality = FilterQuality.None,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(pct(overall.percent), style = MaterialTheme.typography.displayMedium, color = CL.Moon)
                Text(
                    "${overall.present} of ${overall.total} classes",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CL.MoonMuted,
                )
                Spacer(Modifier.height(4.dp))
                val verdict = when {
                    overall.total == 0 -> "Waiting for your data"
                    low.isNotEmpty() -> "${low.size} ${if (low.size == 1) "subject" else "subjects"} below 75%"
                    else -> "All subjects safe"
                }
                Text(
                    verdict,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        overall.total == 0 -> CL.MoonMuted
                        low.isEmpty() -> CL.Aurora
                        else -> CL.Flare
                    },
                )
            }
        }
    }
}

@Composable
private fun SubjectCard(s: Subject, animationsOn: Boolean, slot: Int) {
    val view = LocalView.current
    // Planner state only: remembered per card layout slot, never written back to the portal data.
    var open by rememberSaveable(key = "att-$slot-open") { mutableStateOf(false) }
    var attend by rememberSaveable(key = "att-$slot-attend") { mutableStateOf(0) }
    var miss by rememberSaveable(key = "att-$slot-miss") { mutableStateOf(0) }
    val plan = Subject(s.name, s.present + attend, s.total + attend + miss)
    val colour = if (plan.low) CL.Flare else CL.Aurora
    val fillTarget = plan.percent / 100f
    val fill = if (animationsOn) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val animated by animateFloatAsState(if (shown) fillTarget else 0f, spring(0.7f, 120f), label = "bar")
        animated
    } else {
        fillTarget
    }
    val pulse = rememberLoop(
        animationsOn, 0.8f, 0.25f, 1f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse), "pulse",
    )

    fun change(newAttend: Int, newMiss: Int) {
        val next = Subject(s.name, s.present + newAttend, s.total + newAttend + newMiss)
        val feel = when {
            next.low == plan.low -> HapticFeedbackConstants.CLOCK_TICK
            Build.VERSION.SDK_INT < 30 -> HapticFeedbackConstants.LONG_PRESS
            next.low -> HapticFeedbackConstants.REJECT
            else -> HapticFeedbackConstants.CONFIRM
        }
        attend = newAttend
        miss = newMiss
        view.performHapticFeedback(feel)
    }

    Surface(
        onClick = {
            open = !open
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        },
        color = CL.Dusk,
        shape = RoundedCornerShape(22.dp),
        border = if (s.low) BorderStroke(2.dp, CL.Flare.copy(alpha = pulse)) else null,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .then(if (animationsOn) Modifier.animateContentSize(spring(0.75f, 400f)) else Modifier)
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CL.Moon,
                )
                Text(
                    pct(plan.percent),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                    fontWeight = FontWeight.Bold,
                    color = colour,
                )
            }
            Canvas(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(10.dp)) {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(CL.Track, cornerRadius = round)
                drawRoundRect(colour, size = Size(size.width * fill.coerceIn(0f, 1f), size.height), cornerRadius = round)
                drawRect(CL.Moon, Offset(size.width * 0.75f, -3.dp.toPx()), Size(2.dp.toPx(), size.height + 6.dp.toPx()))
            }
            Text(
                when {
                    plan.low -> "Attend the next ${classes(plan.mustAttend)} to reach 75%"
                    plan.canMiss == 0 -> "Safe, but don't miss the next one"
                    else -> "You can miss ${classes(plan.canMiss)}"
                },
                style = MaterialTheme.typography.labelLarge,
                color = colour,
            )
            if (open) {
                Text(
                    "Present ${s.present}, absent ${s.total - s.present}, total ${s.total}",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.MoonMuted,
                )
                Stepper("If I attend", attend) { change(it, miss) }
                Stepper("If I miss", miss) { change(attend, it) }
                TextButton(onClick = { change(0, 0) }) {
                    Text("Reset", style = MaterialTheme.typography.labelLarge, color = CL.Corona)
                }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = CL.Moon)
        FilledTonalButton(onClick = { onChange(value - 1) }, enabled = value > 0) { Text("\u2212") }
        Text(
            "$value",
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = CL.Moon,
        )
        FilledTonalButton(onClick = { onChange(value + 1) }, enabled = value < 30) { Text("+") }
    }
}
