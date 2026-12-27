package com.campuslinx.unofficial.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.campuslinx.unofficial.Haptics
import com.campuslinx.unofficial.Motion
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.data.PortalAttendance
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.data.SampleData
import com.campuslinx.unofficial.data.SampleData.ClassSlot
import com.campuslinx.unofficial.data.SubjectMatch
import com.campuslinx.unofficial.data.Secrets
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.KonarkWheel
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.companions.HideSeekLamp
import com.campuslinx.unofficial.ui.companions.HorseTeam
import com.campuslinx.unofficial.ui.companions.LampBearer
import com.campuslinx.unofficial.ui.companions.LampMood
import com.campuslinx.unofficial.ui.companions.rememberFaceDown
import com.campuslinx.unofficial.ui.components.PixelSpriteView
import com.campuslinx.unofficial.ui.components.RiseIn
import com.campuslinx.unofficial.ui.components.SampleChip
import com.campuslinx.unofficial.ui.components.SectionHeader
import com.campuslinx.unofficial.ui.components.Sprites
import com.campuslinx.unofficial.ui.components.drawKonarkWheel
import com.campuslinx.unofficial.ui.components.drawPixelSprite
import com.campuslinx.unofficial.ui.eclipse.EclipseState
import com.campuslinx.unofficial.ui.eclipse.LabHero
import com.campuslinx.unofficial.ui.eclipse.rowOf
import com.campuslinx.unofficial.ui.eclipse.specFor
import com.campuslinx.unofficial.ui.theme.CL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Everything that can pop up on top of Home (easter eggs and the full eclipse). */
private sealed interface HomeOverlay {
    data object None : HomeOverlay
    data object Horses : HomeOverlay
    data object FullEclipse : HomeOverlay
    data object Sunrise : HomeOverlay
    data object Tightrope : HomeOverlay
    data object Festival : HomeOverlay
    data object Credits : HomeOverlay
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenAttendance: () -> Unit,
    onOpenNotices: () -> Unit,
    onOpenPortal: () -> Unit,
    onOpenTimetable: () -> Unit,
    prefs: Prefs,
    hapticsOn: Boolean,
    animationsOn: Boolean,
) {
    val haptics = rememberHaptics(hapticsOn)
    val reminders by prefs.reminders.collectAsStateWithLifecycle()
    val secrets by prefs.secrets.collectAsStateWithLifecycle()
    val timetable by prefs.timetable.collectAsStateWithLifecycle()

    val today = remember { LocalDate.now() }
    val isWeekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
    val timetableImported = timetable.isNotEmpty()
    // Real portal attendance (from the saved snapshot; empty until the first sync succeeds).
    val portal by PortalStore.snapshot.collectAsStateWithLifecycle()
    val attendance = portal.attendance
    val sunlit = attendance.isSunlit

    // Today's classes come from the saved timetable: the portal timetable filled in automatically
    // by the sync, or a timetable imported from a photo. No sample classes are shown.
    val todayClasses = remember(timetable, today) {
        timetable.filter { it.day == today.dayOfWeek.value }.map { it.toClassSlot() }
    }

    // Current time, refreshed once a minute (and once a second while a class is live).
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val liveClass = rememberTodayClass(now, isWeekend, todayClasses)
    val todayHighlight = rememberTodayHighlight(now, todayClasses)
    LaunchedEffect(liveClass != null) {
        while (true) {
            delay(if (liveClass != null) 1000L else 30_000L)
            now = LocalDateTime.now()
        }
    }

    // Taps on the app name (7 taps wake the seven horses).
    var nameTaps by remember { mutableIntStateOf(0) }
    var nameTapReset by remember { mutableStateOf<Job?>(null) }

    // Overlay + toast state
    var overlay by remember { mutableStateOf<HomeOverlay>(HomeOverlay.None) }
    // Back closes a Home overlay first (full eclipse, credits, horses, festival) instead of
    // leaving the app. Only active while an overlay is showing, so normal Back still works.
    BackHandler(enabled = overlay != HomeOverlay.None) { overlay = HomeOverlay.None }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2400L)
            toast = null
        }
    }
    val scope = rememberCoroutineScope()

    fun discover(secret: String): Boolean = prefs.discover(secret)
    fun celebrate(secret: String) {
        if (discover(secret)) {
            haptics.riseClick()
            val n = (secrets + secret).size
            toast = "Secret found · $n of ${Secrets.TOTAL}"
        }
    }
    fun show(egg: HomeOverlay, durationMs: Long) {
        overlay = egg
        scope.launch {
            delay(durationMs)
            if (overlay == egg) overlay = HomeOverlay.None
        }
    }

    // Guide tip line (the lamp-bearer reacts to what you do).
    val defaultTip = remember(sunlit, attendance.subjects.size) {
        when {
            attendance.subjects.isEmpty() -> "Your real attendance will appear here after the first portal update."
            sunlit -> "All ${attendance.subjects.size} subjects are safe. The sun is whole today."
            else -> "A subject is under 75%. The sun is partly hidden."
        }
    }
    var tip by remember(sunlit) { mutableStateOf(defaultTip) }
    fun say(message: String) {
        tip = message
    }

    // ---- Companions pack on Home: the lamp-bearer guide + the horse-team pull-to-refresh ----
    // Mood (pack rules): Asleep = phone lying face down; Balance = overall exactly 75.0%;
    // Worried = a subject under 75%; Celebrate = every subject 75% or more; Talk while the
    // tapped next-class bubble is up.
    val faceDown by rememberFaceDown()
    var refreshing by remember { mutableStateOf(false) }
    var catchNote by remember { mutableStateOf(false) }
    var talkId by remember { mutableIntStateOf(0) }
    var talking by remember { mutableStateOf(false) }
    LaunchedEffect(talkId) {
        if (talkId == 0) return@LaunchedEffect
        val message = nextClassMessage(todayClasses, isWeekend, now.toLocalTime())
        tip = message
        talking = true
        delay(Motion.LAMP_TALK_MS)
        talking = false
        if (tip == message) tip = defaultTip
    }
    // 10 quick taps -> hide and seek: he leaves the guide row and peeks from a random spot.
    var hiding by remember { mutableStateOf(false) }
    var seekAt by remember { mutableStateOf(Offset(0.5f, 0.4f)) }
    var celebrateId by remember { mutableIntStateOf(0) }
    var celebrating by remember { mutableStateOf(false) }
    LaunchedEffect(celebrateId) {
        if (celebrateId == 0) return@LaunchedEffect
        celebrating = true
        delay(Motion.LAMP_FOUND_MS)
        celebrating = false
    }
    LaunchedEffect(hiding) {
        if (!hiding) return@LaunchedEffect
        delay(Motion.HIDE_SEEK_MS)
        if (hiding) {
            hiding = false
            say("I got bored hiding. You win this round!")
        }
    }
    val lampMood = when {
        faceDown -> LampMood.Asleep
        celebrating -> LampMood.Celebrate
        talking -> LampMood.Talk
        attendance.overallTotal == 0 -> LampMood.Idle
        attendance.overallPercent == 75.0 -> LampMood.Balance
        attendance.subjectsBelow75 > 0 -> LampMood.Worried
        else -> LampMood.Celebrate
    }
    // Class-card positions in window coordinates: the drop targets for the lamp-bearer.
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    // Drag-and-drop: while the lamp-bearer is held near the bottom edge of the class list, the
    // list scrolls down by itself so class cards further below can still be reached. (No
    // top-edge scroll: the guide row sits right above the list, so dragging onto the top card
    // would otherwise scroll it away.)
    val density = LocalDensity.current
    var dragPoint by remember { mutableStateOf<Offset?>(null) }
    var listBounds by remember { mutableStateOf(Rect.Zero) }
    fun lampDropped(windowPoint: Offset) {
        val key = cardBounds.entries.firstOrNull { it.value.contains(windowPoint) }?.key
        val slot = key?.let { k -> todayClasses.firstOrNull { cardKey(it) == k } }
        val subject = slot?.let { s -> SubjectMatch.find(s.code, s.subject, attendance.subjects) }
        tip = when {
            slot == null -> "Drop me on a class card and I'll tell you if you can miss it."
            subject == null -> "${slot.subject}: I couldn't find this subject in your attendance list yet."
            subject.total == 0 -> "${subject.name}: no attendance marked yet."
            !subject.isSafe -> "${subject.name}: ${formatPercent(subject.percent)} — attend the next " +
                "${subject.mustAttend} ${if (subject.mustAttend == 1) "class" else "classes"} to reach 75%."
            subject.canMiss == 0 ->
                "${subject.name}: ${formatPercent(subject.percent)} — you can't miss any right now. Attend the next one."
            else -> "${subject.name}: ${formatPercent(subject.percent)} — you can miss ${subject.canMiss} more " +
                "${if (subject.canMiss == 1) "class" else "classes"}."
        }
    }
    fun foundLamp() {
        hiding = false
        haptics.confirm()
        celebrateId++
        say("You found me! Tap me for the next class, or drag me onto a class card.")
    }
    fun horseTapped(index: Int) {
        catchNote = true
        if (prefs.catchHorse(index)) {
            say("You caught all seven horses!")
            celebrate(Secrets.HORSES_CAUGHT)
            show(HomeOverlay.Horses, Motion.EGG_HORSES_MS)
        } else {
            val n = prefs.horsesCaught.value.size
            if (n >= 7) say("You already caught all seven horses. Nothing gets past you!")
            else say("Caught horse ${index + 1} · $n of 7. Pull down again to catch the rest.")
        }
    }

    // ---- One-time contextual easter egg: 25 Dec / 1 Jan festival ----
    // (The night owl is no longer a Home overlay: it is drawn from the app root, see App.kt.)
    LaunchedEffect(Unit) {
        val clock = LocalDateTime.now()
        val festival = (clock.monthValue == 12 && clock.dayOfMonth == 25) || (clock.monthValue == 1 && clock.dayOfMonth == 1)
        if (festival) {
            overlay = HomeOverlay.Festival
            celebrate(Secrets.FESTIVAL)
            delay(4200L)
            if (overlay == HomeOverlay.Festival) overlay = HomeOverlay.None
        }
    }

    // ---- Derived state: is everything safe and exactly 75.0% overall? ----
    // (The sample data is 83.5% overall with one subject below 75%, so the sunrise /
    //  tightrope eggs stay ready for when real data or edited records reach those values.)
    val listState = rememberLazyListState()
    LaunchedEffect(dragPoint != null) {
        if (dragPoint == null) return@LaunchedEffect
        val edge = with(density) { 110.dp.toPx() }
        val step = with(density) { 4.dp.toPx() }
        while (isActive) {
            val p = dragPoint ?: break
            val b = listBounds
            if (b.height > 0f) {
                val down = ((p.y - (b.bottom - edge)) / edge).coerceIn(0f, 1f)
                if (down > 0f) listState.dispatchRawDelta(step * down)
            }
            delay(16L)
        }
    }
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 180f).coerceIn(0f, 1f)
        }
    }

    val pullState = rememberPullToRefreshState()
    Box(Modifier.fillMaxSize()) {
        // Pull-to-refresh: the seven horses (companions pack) are the indicator instead of a spinner.
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    catchNote = false
                    refreshing = true
                    haptics.click()
                    scope.launch {
                        // Local refresh: there is no server call for sample data, so the
                        // team gallops for a moment and the clock is re-read.
                        delay(Motion.REFRESH_MS)
                        now = LocalDateTime.now()
                        refreshing = false
                        haptics.confirm()
                        if (!catchNote) say(defaultTip)
                    }
                }
            },
            state = pullState,
            modifier = Modifier.fillMaxSize(),
            indicator = {
                // Our own slide-in: the team box is taller than the default spinner threshold, so the
                // stock pullToRefreshIndicator transform would leave half of it cut off above the top.
                val shown = if (refreshing) 1f else pullState.distanceFraction.coerceIn(0f, 1f)
                if (shown > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .graphicsLayer {
                                translationY = -(1f - shown) * size.height
                                alpha = (shown * 2f).coerceIn(0f, 1f)
                            }
                            .clip(RoundedCornerShape(20.dp))
                            .background(CL.Dusk.copy(alpha = 0.94f))
                            .border(1.dp, CL.Stroke.copy(alpha = 0.75f), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        HorseTeam(
                            pull = pullState.distanceFraction,
                            refreshing = refreshing,
                            animationsOn = animationsOn,
                            haptics = haptics,
                            onHorseTap = { index -> horseTapped(index) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
        ) {
            Column(Modifier.fillMaxSize()) {
                CollapsingHeader(
                    collapse = collapse,
                    onNameTap = {
                        haptics.tick()
                        val next = nameTaps + 1
                        nameTaps = next
                        nameTapReset?.cancel()
                        nameTapReset = scope.launch {
                            delay(1400L)
                            nameTaps = 0
                        }
                        if (next >= Motion.EGG_NAME_TAPS) {
                            nameTaps = 0
                            say("The seven horses are loose!")
                            show(HomeOverlay.Horses, Motion.EGG_HORSES_MS)
                            celebrate(Secrets.HORSES)
                        }
                    },
                )

            // 0 - lamp-bearer guide (authored companions sheet). Fixed above the class list so
            // he can be dragged onto any visible class card; zIndex keeps him drawn above the list.
            RiseIn(0, animationsOn, modifier = Modifier.zIndex(1f)) {
                GuideRow(
                    tip = tip,
                    animationsOn = animationsOn,
                    mood = lampMood,
                    hiding = hiding,
                    haptics = haptics,
                    onTap = { talkId++ },
                    onDrop = { point ->
                        dragPoint = null
                        lampDropped(point)
                    },
                    onDragMove = { point -> dragPoint = point },
                    onDragEnd = { dragPoint = null },
                    onPestered = {
                        haptics.tick()
                        // x anywhere; y below the guide bubble (0.40..0.90 of the free space) so he never covers his own message.
                                    seekAt = Offset(Random.nextFloat(), 0.40f + Random.nextFloat() * 0.50f)
                        hiding = true
                        say("Hide and seek! I'm hiding somewhere on this screen. Can you find me?")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 6.dp, bottom = 4.dp),
                )
            }
                // The class list scrolls under the fixed guide row; its first item is the sun.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { listBounds = it.boundsInWindow() },
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // 1 — hero: the sun
                    item(key = "hero") {
                        RiseIn(1, animationsOn) {
                            SunHeroCard(
                                haptics = haptics,
                                animationsOn = animationsOn,
                                sunlit = sunlit,
                                attendance = attendance,
                                onOpenAttendance = onOpenAttendance,
                                onFirstFlare = { say("The corona flares when you touch it.") },
                                onHold = {
                                    overlay = HomeOverlay.FullEclipse
                                    celebrate(Secrets.FULL_ECLIPSE)
                                    say("You held the dark. It noticed you.")
                                    scope.launch {
                                        delay(Motion.FULL_ECLIPSE_MS + Motion.FULL_ECLIPSE_STAY_MS)
                                        if (overlay == HomeOverlay.FullEclipse) overlay = HomeOverlay.None
                                    }
                                },
                                onCircle = {
                                    overlay = HomeOverlay.Credits
                                    celebrate(Secrets.CREDITS)
                                    say("You drew a circle around the sun. Here is who made this.")
                                    scope.launch {
                                        delay(5200L)
                                        if (overlay == HomeOverlay.Credits) overlay = HomeOverlay.None
                                    }
                                },
                            )
                        }
                    }

                    // 2 — today's classes heading
                    item(key = "classes-head") {
                        RiseIn(2, animationsOn) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Today's classes",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = CL.Moon,
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { heading() },
                                )
                                // Opens the timetable screen (portal timetable or photo import).
                                Text(
                                    text = if (timetableImported) "Timetable" else "Add timetable",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CL.Corona,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(CL.Dusk.copy(alpha = 0.85f))
                                        .border(1.dp, CL.Stroke.copy(alpha = 0.7f), RoundedCornerShape(50))
                                        .clickable(role = Role.Button, onClick = onOpenTimetable)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = today.format(DAY_FMT),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CL.MoonFaint,
                                )
                            }
                        }
                    }

                    if (todayClasses.isEmpty()) {
                        item(key = "classes-empty") {
                            RiseIn(3, animationsOn) {
                                SampleBlock {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "No classes today",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = CL.Moon,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (timetableImported) {
                                            Pill("SAVED", CL.Aurora)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = if (timetableImported) {
                                            if (isWeekend) "It's the weekend — nothing on your timetable for ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}."
                                            else "Nothing on your saved timetable for ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}. Tap Timetable to update it."
                                        } else {
                                            "No class timetable saved yet. Open Portal → Timetable (or tap Timetable) to load it from the portal or a photo."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CL.MoonMuted,
                                    )
                                }
                            }
                        }
                    } else {
                        val highlight = todayHighlight
                        val dayReminders = reminders[today].orEmpty()
                        itemsIndexed(
                            items = todayClasses,
                            key = { _, slot -> cardKey(slot) },
                        ) { index, slot ->
                            val state = classState(slot, now)
                            val isHighlight = index == highlight
                            val reminderText = reminderLine(slot)
                            val reminded = reminderText in dayReminders
                            RiseIn(3 + index.coerceAtMost(4), animationsOn) {
                                // Registered as a drop target for the lamp-bearer guide.
                                DropCard(key = cardKey(slot), bounds = cardBounds) {
                                if (isHighlight) {
                                    CurrentClassCard(
                                        slot = slot,
                                        state = state,
                                        now = now,
                                        animationsOn = animationsOn,
                                        reminded = reminded,
                                        onToggleReminder = {
                                            if (reminded) prefs.removeReminder(today, reminderText)
                                            else prefs.addReminder(today, reminderText)
                                            say(
                                                if (!reminded) "Reminder set for ${slot.start.format(CLOCK_FMT)}."
                                                else "Reminder removed.",
                                            )
                                        },
                                        onBell = { haptics.confirm() },
                                        onTick = { haptics.tick() },
                                    )
                                } else {
                                    CompactClassRow(
                                        slot = slot,
                                        state = state,
                                        animationsOn = animationsOn,
                                        reminded = reminded,
                                        onToggleReminder = {
                                            if (reminded) prefs.removeReminder(today, reminderText)
                                            else prefs.addReminder(today, reminderText)
                                            say(
                                                if (!reminded) "Reminder set for ${slot.start.format(CLOCK_FMT)}."
                                                else "Reminder removed.",
                                            )
                                        },
                                        onBell = { haptics.confirm() },
                                        onTick = { haptics.tick() },
                                    )
                                }
                                }
                            }
                        }
                    }

                    // notices heading
                    item(key = "notices-head") {
                        val base = 3 + todayClasses.size.coerceAtMost(5)
                        RiseIn(base, animationsOn) {
                            SectionHeader(
                                title = "Saved notices",
                                actionLabel = "Notice board",
                                onAction = onOpenNotices,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                    }
                    item(key = "notices") {
                        val base = 4 + todayClasses.size.coerceAtMost(5)
                        RiseIn(base, animationsOn) {
                            NoticesGroup(notices = SampleData.notices.take(3), onClick = onOpenNotices)
                        }
                    }
                    item(key = "notices-source") {
                        val base = 5 + todayClasses.size.coerceAtMost(5)
                        RiseIn(base, animationsOn) {
                            Text(
                                text = "Offline copy · Open the ITER board for the latest notices",
                                style = MaterialTheme.typography.labelSmall,
                                color = CL.MoonFaint,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    item(key = "footer") {
                        val base = 6 + todayClasses.size.coerceAtMost(5)
                        RiseIn(base, animationsOn) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Button, onClick = onOpenPortal)
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                            ) {
                                Text(
                                    text = if (timetableImported) {
                                        "Today's classes come from the timetable saved on this phone (from the portal or a photo). " +
                                            "Check the official calendar for holidays and schedule changes."
                                    } else {
                                        "No class timetable saved yet — load it from the portal or a photo. " +
                                            "Attendance and results come from the official portal once you sign in. Tap to open Portal."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CL.MoonFaint,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(AppIcons.External, contentDescription = "Open official portal", tint = CL.Corona, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

        }

        // ---- Overlays ----
        when (overlay) {
            HomeOverlay.Horses -> HorsesRunOverlay(haptics = haptics, animationsOn = animationsOn)
            HomeOverlay.FullEclipse -> FullEclipseOverlay(haptics = haptics, animationsOn = animationsOn)
            HomeOverlay.Sunrise -> SunriseOverlay(animationsOn = animationsOn)
            HomeOverlay.Tightrope -> TightropeOverlay(animationsOn = animationsOn)
            HomeOverlay.Festival -> FestivalOverlay(animationsOn = animationsOn)
            HomeOverlay.Credits -> CreditsOverlay(onDismiss = { overlay = HomeOverlay.None }, animationsOn = animationsOn)
            HomeOverlay.None -> Unit
        }

        // Hide and seek: after 10 quick pokes the lamp-bearer leaves his row and peeks from a
        // random spot on Home (authored Notice row, bobbing). Tap him to find him; he gives up
        // by himself after Motion.HIDE_SEEK_MS. Only the sprite itself takes touches.
        if (hiding && overlay == HomeOverlay.None) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val side = 132.dp
                val x = (maxWidth - side).coerceAtLeast(0.dp) * seekAt.x
                val y = (maxHeight - side).coerceAtLeast(0.dp) * seekAt.y
                HideSeekLamp(
                    modifier = Modifier
                        .size(side)
                        .offset(x, y),
                    animationsOn = animationsOn,
                    onFound = { foundLamp() },
                )
            }
        }

        // Secret found toast
        val message = toast
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = CL.Void,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CL.Corona)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
}

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)

internal fun formatPercent(value: Double): String = String.format(Locale.US, "%.1f%%", value)

private fun reminderLine(slot: ClassSlot): String =
    "${slot.start.format(TIME_FMT)} ${slot.subject} — ${slot.room}"

// ---------------------------------------------------------------------------------------
// Header (collapses smoothly on scroll; logo mark + name, 7 taps wake the seven horses)
// ---------------------------------------------------------------------------------------

@Composable
private fun CollapsingHeader(collapse: Float, onNameTap: () -> Unit) {
    val density = LocalDensity.current
    val height = lerpDp(70.dp, 48.dp, collapse)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(height + 10.dp)
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.cl_logo_mark),
                contentDescription = "CampusLinx logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "CAMPUSLINX",
                    style = MaterialTheme.typography.titleMedium,
                    color = CL.Moon,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onNameTap)
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                )
                val subAlpha = (1f - collapse * 1.8f).coerceIn(0f, 1f)
                if (subAlpha > 0.01f) {
                    Text(
                        text = "ITER · SOA University · unofficial",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.MoonMuted,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            alpha = subAlpha
                            translationY = -(1f - subAlpha) * 6.dp.toPx()
                        },
                    )
                }
            }
        }
    }
}

private fun lerpDp(start: Dp, end: Dp, fraction: Float): Dp =
    start + (end - start) * fraction.coerceIn(0f, 1f)

// ---------------------------------------------------------------------------------------
// Lamp-bearer guide row
// ---------------------------------------------------------------------------------------

/** Lamp-bearer guide: the authored companions sprite (square, as wide as the row allows, min 180 dp
 *  on a phone) next to a speech bubble that never sits over his face. */
@Composable
private fun GuideRow(
    tip: String,
    mood: LampMood,
    hiding: Boolean,
    animationsOn: Boolean,
    haptics: Haptics,
    onTap: () -> Unit,
    onDrop: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onPestered: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            if (hiding) {
                // He is out hiding somewhere on the screen; his spot shows a question mark.
                Text(
                    text = "?",
                    style = MaterialTheme.typography.displayMedium,
                    color = CL.MoonFaint,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { contentDescription = "Lamp-bearer is hiding" },
                )
            } else {
                LampBearer(
                    mood = mood,
                    modifier = Modifier.size(180.dp),
                    animationsOn = animationsOn,
                    haptics = haptics,
                    onTap = onTap,
                    onDrop = onDrop,
                    onDragMove = onDragMove,
                    onDragEnd = onDragEnd,
                    onPestered = onPestered,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp))
                .background(CL.Dusk.copy(alpha = 0.72f))
                .border(1.dp, CL.Stroke.copy(alpha = 0.7f), RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text("LAMP-BEARER", style = MaterialTheme.typography.labelSmall, color = CL.Corona)
            Text(tip, style = MaterialTheme.typography.bodySmall, color = CL.Moon, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Wraps a class card and reports the card's window rectangle to [bounds], so the lamp-bearer
 * knows which class was under the drop point when he is let go.
 */
@Composable
private fun DropCard(
    key: String,
    bounds: MutableMap<String, Rect>,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> bounds[key] = coords.boundsInWindow() },
    ) {
        content()
    }
    DisposableEffect(key) {
        onDispose { bounds.remove(key) }
    }
}

/** Stable identity of a class card, shared by the list item key and the lamp-bearer drop targets. */
private fun cardKey(slot: ClassSlot): String = "${slot.start}|${slot.end}|${slot.subject}|${slot.code}"

/** What the lamp-bearer says when tapped: the class happening now, or the next one today. */
private fun nextClassMessage(classes: List<ClassSlot>, isWeekend: Boolean, now: LocalTime): String {
    if (isWeekend && classes.isEmpty()) return "No classes today — it's the weekend. Rest up!"
    if (classes.isEmpty()) return "No classes on the timetable today."
    val current = classes.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
    if (current != null) {
        val room = if (current.room.isBlank()) "" else " · ${current.room}"
        return "In class now: ${current.subject}$room · till ${current.end.format(TIME_FMT)}."
    }
    val next = classes.firstOrNull { it.start.isAfter(now) }
    if (next != null) {
        val room = if (next.room.isBlank()) "" else " · ${next.room}"
        return "Next class: ${next.subject} · ${next.start.format(TIME_FMT)}$room."
    }
    return "That's all your classes for today. Nothing more on the timetable."
}

// ---------------------------------------------------------------------------------------
// Hero: the sun (Sunlit vs Eclipse, drag-spin with momentum, tap flare, hold eclipse,
// circle credits, tap opens attendance details)
// ---------------------------------------------------------------------------------------

@Composable
private fun SunHeroCard(
    haptics: Haptics,
    animationsOn: Boolean,
    sunlit: Boolean,
    attendance: PortalAttendance.Summary,
    onOpenAttendance: () -> Unit,
    onFirstFlare: () -> Unit,
    onHold: () -> Unit,
    onCircle: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    // ---- The hero is the user's authored Eclipse pixel sprite (eclipse_sheet.png, 144 px cells) ----
    // It is drawn exactly as authored at a whole-number scale (FilterQuality.None): never redrawn,
    // never smoothed. Rows come from the lab's spec (LabHero.Eclipse.specFor):
    //   Eclipse (a subject below 75%): Idle row - the flame sun in his sunglasses, the mascot look.
    //   Sunlit (every subject >= 75%): Laugh row - grinning with his little hands out.
    //   (The Hurt row - hot, sweating, fainting - is left to the lab; as a permanent Home face the
    //   X_X-eyed frames looked like a dead sun on the phone.)
    //   Tap -> React row once (the white burst is the flare). Drag -> Dragged row while the finger
    //     holds the sun; he leans after it (clamped) and springs back on release.
    //   Hold 3 s -> full eclipse overlay (onHold). Draw a circle around him -> credits (onCircle).
    val resting: EclipseState = if (sunlit) EclipseState.Laugh else EclipseState.Idle
    var oneShot by remember { mutableStateOf<EclipseState?>(null) }
    var plays by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheet = ImageBitmap.imageResource(R.drawable.eclipse_sheet)
    var flaredOnce by remember { mutableStateOf(false) }

    val state = if (dragging) EclipseState.Dragged else oneShot ?: resting
    val spec = LabHero.Eclipse.specFor(state)
    val row = LabHero.Eclipse.rowOf(state)
    val frame = remember { mutableIntStateOf(0) }
    val isCue = oneShot != null && !dragging

    // Frame loop, paused while the app is in the background (repeatOnLifecycle) and frozen on a
    // calm frame when the phone asks for no animations. A cue plays its whole row once and then
    // clears itself INSIDE repeatOnLifecycle; the resting state plays only the loop tail.
    LaunchedEffect(state, plays, isCue, animationsOn) {
        if (!animationsOn) {
            frame.intValue = eclipseStaticFrame(state)
            if (isCue) oneShot = null
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (isCue) {
                for (f in 0 until spec.frames) {
                    frame.intValue = f
                    delay(1000L / spec.fps)
                }
                if (oneShot == state) oneShot = null
                return@repeatOnLifecycle
            }
            val a = spec.loopStart.coerceIn(0, spec.frames - 1)
            val b = spec.loopEnd.coerceIn(a, spec.frames - 1)
            val count = b - a + 1
            val bounce = spec.pingPong && count > 2
            val period = if (bounce) 2 * count - 2 else count
            val step = 1000L / spec.loopFps
            var i = 0
            while (true) {
                frame.intValue = if (bounce) a + if (i < count) i else period - i else a + i
                delay(step)
                i = (i + 1) % period
            }
        }
    }

    fun launchFlare() {
        haptics.click()
        oneShot = EclipseState.React
        plays++
        if (!flaredOnce) {
            flaredOnce = true
            onFirstFlare()
        } else {
            haptics.tick()
        }
    }

    fun settleBack() {
        scope.launch { drag.animateTo(Offset.Zero, spring(dampingRatio = 0.42f, stiffness = 380f)) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(CL.DuskRaised, CL.Dusk, CL.DuskDeep),
                ),
            )
            .border(
                width = 1.dp,
                color = CL.Stroke,
                shape = RoundedCornerShape(28.dp),
            ),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
            Text(
                text = "OVERALL ATTENDANCE",
                style = MaterialTheme.typography.labelSmall,
                color = CL.MoonMuted,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (attendance.overallTotal == 0) "—" else formatPercent(attendance.overallPercent),
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp, lineHeight = 50.sp),
                color = CL.Moon,
            )
            Text(
                text = if (attendance.overallTotal == 0) "Waiting for the first portal update"
                else "${attendance.overallPresent} of ${attendance.overallTotal} classes attended",
                style = MaterialTheme.typography.bodySmall,
                color = CL.MoonMuted,
            )

            // ---- The sun itself: pixel stage. 188 dp keeps the whole card on screen with the guide
            // row above it (at 240 dp the "Attend ..." line and hint fell behind the bottom bar). ----
            val sunDesc = if (sunlit) "Sunlit: every subject is at or above 75 percent" else "Eclipse: a subject is below 75 percent"
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .semantics { contentDescription = "$sunDesc. Drag the sun, tap for a flare, hold for three seconds." }
                    .pointerInput(animationsOn, attendance.overallPercent) {
                        val leanPx = 10.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val downTime = System.currentTimeMillis()
                            var lastPos = down.position
                            var isDrag = false
                            var holdFired = false
                            var circleAccum = 0f
                            var circlePath = 0f
                            val hitSun = hypot(down.position.x - center.x, down.position.y - center.y) <= minOf(size.width, size.height) * 0.48f
                            if (!hitSun) return@awaitEachGesture
                            try {
                                while (true) {
                                    val event = withTimeoutOrNull(40L) { awaitPointerEvent() }
                                    val clock = System.currentTimeMillis()
                                    if (event == null) {
                                        if (!isDrag && !holdFired && clock - downTime >= Motion.SUN_HOLD_MS) {
                                            holdFired = true
                                            haptics.longPress()
                                            onHold()
                                        }
                                        continue
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (isDrag) {
                                            dragging = false
                                            if (abs(circleAccum) >= 300f && circlePath > 0f) onCircle()
                                            settleBack()
                                        } else if (!holdFired) {
                                            launchFlare()
                                        }
                                        break
                                    }
                                    val pos = change.position
                                    val dx = pos.x - lastPos.x
                                    val dy = pos.y - lastPos.y
                                    if (!isDrag && !holdFired && hypot(pos.x - down.position.x, pos.y - down.position.y) > viewConfiguration.touchSlop) {
                                        isDrag = true
                                        dragging = true
                                        circleAccum = 0f
                                        circlePath = 0f
                                        haptics.tick()
                                    }
                                    if (isDrag) {
                                        // Circle check only (credits egg): how far the finger went around the sun.
                                        val a0 = atan2(lastPos.y - center.y, lastPos.x - center.x).toDouble() * 180.0 / PI
                                        val a1 = atan2(pos.y - center.y, pos.x - center.x).toDouble() * 180.0 / PI
                                        var delta = (a1 - a0).toFloat()
                                        if (delta > 180f) delta -= 360f
                                        if (delta < -180f) delta += 360f
                                        circleAccum += delta
                                        circlePath += hypot(dx, dy)
                                        // He leans after the finger (limited to a nudge; the draw clamps it
                                        // further to the free space around the sprite).
                                        val target = Offset(
                                            (drag.value.x + dx).coerceIn(-leanPx, leanPx),
                                            (drag.value.y + dy).coerceIn(-leanPx, leanPx),
                                        )
                                        scope.launch { drag.snapTo(target) }
                                        change.consume()
                                    }
                                    lastPos = pos
                                }
                            } finally {
                                // Cancelled mid-drag (list scroll takes over, app backgrounded, ...): settle back.
                                if (dragging) {
                                    dragging = false
                                    settleBack()
                                }
                            }
                        }
                    },
            ) {
                val cell = 144
                val k = (size.minDimension / cell).toInt().coerceAtLeast(1)
                val side = (cell * k).toFloat()
                val left = (size.width - side) / 2f
                val top = (size.height - side) / 2f
                // Free space around the sprite cell: the lean is clamped to it so the pixels never clip.
                val slack = ((size.width - side) / 2f).coerceAtMost((size.height - side) / 2f).coerceAtLeast(0f)
                val d = drag.value
                val f = frame.intValue.coerceIn(0, spec.frames - 1)
                translate(left + d.x.coerceIn(-slack, slack), top + d.y.coerceIn(-slack, slack)) {
                    drawImage(
                        image = sheet,
                        srcOffset = IntOffset(f * cell, row * cell),
                        srcSize = IntSize(cell, cell),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(cell * k, cell * k),
                        filterQuality = FilterQuality.None,
                    )
                }
            }

            // Hint + attendance details link.
            // "Attend N classes to reach 75%" is only for an overall figure below 75%. When the
            // overall figure is safe but a subject is not, name the weakest subject instead.
            val lowSubject = attendance.subjects
                .filter { it.total > 0 && !it.isSafe }
                .minByOrNull { it.percent }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = when {
                        attendance.overallTotal == 0 -> "No attendance saved yet"
                        attendance.overallPercent < 75.0 -> "Attend ${attendance.overallMustAttend} classes to reach 75%"
                        lowSubject != null -> "${lowSubject.name}: attend ${lowSubject.mustAttend} " +
                            "${if (lowSubject.mustAttend == 1) "class" else "classes"} to reach 75%"
                        else -> "You can miss ${attendance.overallCanMiss} more classes"
                    },
                    // A named subject makes the hint longer: one step smaller so it stays on two
                    // lines and the gesture cue below still sits above the bottom bar.
                    style = if (lowSubject != null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = CL.Moon,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onOpenAttendance)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text("Details", style = MaterialTheme.typography.labelLarge, color = CL.Moon)
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = CL.Moon, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Drag the sun · tap for a flare · hold it for three seconds",
                style = MaterialTheme.typography.labelSmall,
                color = CL.MoonFaint,
            )
        }
    }
}

/** One calm frame per Eclipse row, shown when the phone asks for no animations. */
private fun eclipseStaticFrame(state: EclipseState): Int = when (state) {
    EclipseState.Dragged -> 2
    else -> 0
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f,
    )
}

// ---------------------------------------------------------------------------------------
// Today's classes: time helpers
// ---------------------------------------------------------------------------------------

private enum class SlotState { Done, Live, Next, Upcoming }

@Composable
private fun rememberTodayClass(now: LocalDateTime, isWeekend: Boolean, classes: List<ClassSlot>): ClassSlot? {
    if (classes.isEmpty()) return null
    val t = now.toLocalTime()
    return remember(t.minute / 1, isWeekend, classes) {
        classes.firstOrNull { slot -> !t.isBefore(slot.start) && t.isBefore(slot.end) }
    }
}

/** Index of the class to highlight: the live one, else the next upcoming one, else -1. */
@Composable
private fun rememberTodayHighlight(now: LocalDateTime, classes: List<ClassSlot>): Int {
    val minuteKey = now.hour * 60 + now.minute
    return remember(minuteKey, classes) {
        val t = now.toLocalTime()
        val live = classes.indexOfFirst { slot -> !t.isBefore(slot.start) && t.isBefore(slot.end) }
        if (live >= 0) live
        else classes.indexOfFirst { slot -> t.isBefore(slot.start) }
    }
}

private fun classState(slot: ClassSlot, now: LocalDateTime): SlotState {
    val nowM = now.hour * 60 + now.minute + now.second / 60f
    val startM = slot.start.hour * 60 + slot.start.minute + slot.start.second / 60f
    val endM = slot.end.hour * 60 + slot.end.minute + slot.end.second / 60f
    return when {
        nowM >= endM -> SlotState.Done
        nowM >= startM -> SlotState.Live
        else -> SlotState.Next
    }
}

@Composable
private fun SampleBlock(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CL.Dusk.copy(alpha = 0.85f))
            .border(1.dp, CL.Stroke.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------
// Class cards
// ---------------------------------------------------------------------------------------

@Composable
private fun CurrentClassCard(
    slot: ClassSlot,
    state: SlotState,
    now: LocalDateTime,
    animationsOn: Boolean,
    reminded: Boolean,
    onToggleReminder: () -> Unit,
    onBell: () -> Unit,
    onTick: () -> Unit,
) {
    val accent = if (state == SlotState.Live) CL.Corona else CL.Aurora
    val pulse = rememberInfiniteTransition(label = "current-glow")
    val glow by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    val g = if (animationsOn) glow else 0.4f

    // Live progress (0..1) from the caller's clock state, which ticks every second while a class is live.
    val total = slot.end.toSecondOfDay() - slot.start.toSecondOfDay()
    val progress = when (state) {
        SlotState.Live -> ((now.toLocalTime().toSecondOfDay() - slot.start.toSecondOfDay()).toFloat() / total).coerceIn(0f, 1f)
        else -> 0f
    }
    val minutesLeft = ((slot.end.toSecondOfDay() - now.toLocalTime().toSecondOfDay()) / 60).coerceAtLeast(0)

    TiltSwipeRow(
        animationsOn = animationsOn,
        shape = RoundedCornerShape(22.dp),
        onSwipeReminder = onToggleReminder,
        onTiltStart = onTick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(CL.DuskRaised, CL.Dusk)))
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.55f + 0.45f * g), accent.copy(alpha = 0.25f), CL.Stroke.copy(alpha = 0.6f)),
                    ),
                    shape = RoundedCornerShape(22.dp),
                ),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(56.dp)) {
                        Text(slot.start.format(TIME_FMT), style = MaterialTheme.typography.labelLarge, color = accent)
                        Text(slot.end.format(TIME_FMT), style = MaterialTheme.typography.labelSmall, color = CL.MoonFaint)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(
                                text = if (state == SlotState.Live) "NOW" else "NEXT UP",
                                color = CL.Void,
                                background = accent,
                            )
                            if (slot.code.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text(slot.code, style = MaterialTheme.typography.labelSmall, color = CL.MoonMuted)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = slot.subject,
                            style = MaterialTheme.typography.titleMedium,
                            color = CL.Moon,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOf(slot.room, if (state == SlotState.Live) "$minutesLeft min left" else "starts in ${startsIn(slot, now)}")
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.MoonMuted,
                        )
                    }
                    ReminderBell(reminded = reminded, animationsOn = animationsOn, accent = accent, onClick = { onBell(); onToggleReminder() })
                }
                Spacer(Modifier.height(10.dp))
                // Live progress line with a glowing head.
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .padding(horizontal = 2.dp)
                        .semantics {
                            contentDescription = if (state == SlotState.Live) "Class in progress, ${(progress * 100).toInt()} percent done" else "Class yet to start"
                        },
                ) {
                    val cy = size.height / 2f
                    val trackH = 5.dp.toPx()
                    drawRoundRect(
                        color = CL.Track,
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = androidx.compose.ui.geometry.Size(size.width, trackH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f, trackH / 2f),
                    )
                    if (progress > 0f) {
                        val w = size.width * progress
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(accent, CL.Flare)),
                            topLeft = Offset(0f, cy - trackH / 2f),
                            size = androidx.compose.ui.geometry.Size(w, trackH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f, trackH / 2f),
                        )
                        // Glowing head
                        drawCircle(color = accent.copy(alpha = 0.35f + 0.3f * g), radius = 8.dp.toPx(), center = Offset(w, cy))
                        drawCircle(color = CL.Moon, radius = 3.5.dp.toPx(), center = Offset(w, cy))
                    }
                }
            }
        }
    }
}

private fun startsIn(slot: ClassSlot, now: LocalDateTime): String {
    val mins = ((slot.start.toSecondOfDay() - now.toLocalTime().toSecondOfDay()) / 60).coerceAtLeast(0)
    return if (mins >= 60) "${mins / 60} h ${mins % 60} min" else "$mins min"
}

@Composable
private fun CompactClassRow(
    slot: ClassSlot,
    state: SlotState,
    animationsOn: Boolean,
    reminded: Boolean,
    onToggleReminder: () -> Unit,
    onBell: () -> Unit,
    onTick: () -> Unit,
) {
    val dim = state == SlotState.Done
    val accent = if (state == SlotState.Done) CL.MoonFaint else CL.Corona
    TiltSwipeRow(
        animationsOn = animationsOn,
        shape = RoundedCornerShape(16.dp),
        onSwipeReminder = onToggleReminder,
        onTiltStart = onTick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CL.Dusk.copy(alpha = if (dim) 0.50f else 0.80f))
                .border(1.dp, CL.Stroke.copy(alpha = if (dim) 0.35f else 0.65f), RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 9.dp)
                .alpha(if (dim) 0.62f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(50.dp)) {
                Text(slot.start.format(TIME_FMT), style = MaterialTheme.typography.labelLarge, color = accent)
                Text(slot.end.format(TIME_FMT), style = MaterialTheme.typography.labelSmall, color = CL.MoonFaint)
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = slot.subject,
                    style = MaterialTheme.typography.titleSmall,
                    color = CL.Moon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(slot.code, slot.room).filter { it.isNotBlank() }.joinToString(" · ") +
                        if (dim) (if (slot.code.isBlank() && slot.room.isBlank()) "done" else " · done") else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.MoonMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ReminderBell(reminded = reminded, animationsOn = animationsOn, accent = accent, onClick = { onBell(); onToggleReminder() }, compact = true)
        }
    }
}

/**
 * Reminder bell: tapping toggles a calendar reminder for this class and wiggles the bell
 * (ring pulse + swing + icon swap) so the action is felt and seen.
 */
@Composable
private fun ReminderBell(
    reminded: Boolean,
    animationsOn: Boolean,
    accent: Color,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    val wiggle = remember { Animatable(0f) }
    val ring = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .size(if (compact) 44.dp else 48.dp)
            .clip(CircleShape)
            .background(if (reminded) accent.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(role = Role.Button) {
                onClick()
                if (animationsOn) {
                    scope.launch {
                        wiggle.snapTo(0f)
                        wiggle.animateTo(
                            0f,
                            keyframes {
                                durationMillis = 460
                                0f at 0
                                1f at 70
                                -0.8f at 150
                                0.6f at 230
                                -0.3f at 310
                                0f at 390
                            },
                        )
                    }
                    scope.launch {
                        ring.snapTo(0f)
                        ring.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                    }
                }
            }
            .semantics { contentDescription = if (reminded) "Remove reminder" else "Set reminder" },
        contentAlignment = Alignment.Center,
    ) {
        // Ring pulse on tap.
        Canvas(Modifier.size(if (compact) 44.dp else 48.dp)) {
            val p = ring.value
            if (p < 1f) {
                drawCircle(
                    color = accent.copy(alpha = 0.55f * (1f - p)),
                    radius = size.minDimension * (0.30f + 0.20f * p),
                    style = Stroke(width = 2.5f),
                )
            }
        }
        Icon(
            imageVector = if (reminded) AppIcons.Check else AppIcons.Bell,
            contentDescription = null,
            tint = if (reminded) accent else CL.MoonMuted,
            modifier = Modifier
                .size(if (compact) 20.dp else 22.dp)
                .graphicsLayer { rotationZ = wiggle.value * 22f },
        )
    }
}

// ---------------------------------------------------------------------------------------
// Tilt + sink + swipe-to-remind wrapper for the class rows
// ---------------------------------------------------------------------------------------

@Composable
private fun TiltSwipeRow(
    animationsOn: Boolean,
    shape: RoundedCornerShape,
    onSwipeReminder: () -> Unit,
    onTiltStart: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val rotX = remember { Animatable(0f) }
    val rotY = remember { Animatable(0f) }
    val sink = remember { Animatable(0f) }
    val swipeX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val swipeLimitPx = with(density) { 104.dp.toPx() }
    val swipeThresholdPx = with(density) { 64.dp.toPx() }
    val settleSpec = remember { spring<Float>(dampingRatio = Motion.SPRING_DAMPING, stiffness = Motion.SPRING_STIFFNESS) }
    val tiltSpec = remember { SpringSpec<Float>(dampingRatio = 0.9f, stiffness = 900f) }
    var tickedOnce by remember { mutableStateOf(false) }
    var tiltJob: Job? = null

    fun resetTilt() {
        if (!animationsOn) return
        tiltJob?.cancel()
        tiltJob = scope.launch {
            launch { rotX.animateTo(0f, settleSpec) }
            launch { rotY.animateTo(0f, settleSpec) }
            launch { sink.animateTo(0f, settleSpec) }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            rotationX = rotX.value
            rotationY = rotY.value + (swipeX.value / swipeLimitPx) * 7f
            val s = 1f - 0.035f * sink.value
            scaleX = s
            scaleY = s
            translationY = 5.dp.toPx() * sink.value
            translationX = swipeX.value
            cameraDistance = 14f * density.density
        },
    ) {
        // Reveal behind the card while it is dragged sideways.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .background(CL.Corona.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "REMINDER",
                style = MaterialTheme.typography.labelSmall,
                color = CL.Corona,
                fontWeight = FontWeight.Bold,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(animationsOn) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        var mode = 0 // 0 undecided, 1 tilt, 2 swipe, 3 vertical scroll
                        if (animationsOn) {
                            scope.launch { sink.animateTo(1f, tiltSpec) }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            val dx = c.position.x - down.position.x
                            val dy = c.position.y - down.position.y
                            if (!c.pressed) {
                                if (mode == 2) {
                                    if (abs(swipeX.value) >= swipeThresholdPx) onSwipeReminder()
                                    scope.launch { swipeX.animateTo(0f, settleSpec) }
                                }
                                resetTilt()
                                break
                            }
                            if (mode == 0) {
                                if (abs(dx) > viewConfiguration.touchSlop && abs(dx) > abs(dy)) {
                                    mode = 2
                                    onTiltStart()
                                    tickedOnce = true
                                } else if (abs(dy) > viewConfiguration.touchSlop) {
                                    mode = 3
                                    resetTilt()
                                }
                            }
                            if (mode == 0 || mode == 1) {
                                if (animationsOn && (abs(dx) > 2f || abs(dy) > 2f)) {
                                    val nx = (dx / (w / 2f)).coerceIn(-1f, 1f)
                                    val ny = (dy / (h / 2f)).coerceIn(-1f, 1f)
                                    tiltJob?.cancel()
                                    tiltJob = scope.launch {
                                        launch { rotY.animateTo(nx * 7f, tiltSpec) }
                                        launch { rotX.animateTo(-ny * 6f, tiltSpec) }
                                    }
                                    if (!tickedOnce) {
                                        tickedOnce = true
                                        onTiltStart()
                                    }
                                }
                            } else if (mode == 2) {
                                val target = dx.coerceIn(-swipeLimitPx, swipeLimitPx)
                                scope.launch { swipeX.snapTo(target) }
                                c.consume()
                            } else {
                                // vertical scroll: hands off to the list
                                break
                            }
                        }
                    }
                },
            content = content,
        )
    }
}

// ---------------------------------------------------------------------------------------
// Notices: compact rows inside one group card
// ---------------------------------------------------------------------------------------

@Composable
private fun NoticesGroup(notices: List<SampleData.Notice>, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CL.Dusk.copy(alpha = 0.85f))
            .border(1.dp, CL.Stroke.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
    ) {
        notices.forEachIndexed { index, notice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(62.dp)) {
                    Text(
                        text = notice.date.substringBeforeLast(' '),
                        style = MaterialTheme.typography.labelLarge,
                        color = CL.Corona,
                    )
                    Text(
                        text = notice.date.substringAfterLast(' ') + " · " + notice.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = CL.MoonFaint,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = notice.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CL.Moon,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(AppIcons.ChevronRight, contentDescription = null, tint = CL.MoonFaint, modifier = Modifier.size(18.dp))
            }
            if (index < notices.lastIndex) {
                Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp).background(CL.Stroke.copy(alpha = 0.45f)))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Easter egg overlays
// ---------------------------------------------------------------------------------------

/** Seven chariot horses in seven colours gallop across the screen, left to right. */
@Composable
private fun HorsesRunOverlay(haptics: Haptics, animationsOn: Boolean) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animationsOn) progress.animateTo(1f, tween(Motion.EGG_HORSES_MS.toInt(), easing = LinearEasing))
        else progress.snapTo(0.5f)
    }
    LaunchedEffect(Unit) {
        // hoof beats
        repeat(14) {
            haptics.tick()
            delay(230L)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = progress.value
        val sprite = size.minDimension * 0.24f          // 32 px sprite size
        val pixel = sprite / 32f
        val laneGap = sprite * 0.72f
        val startY = size.height * 0.26f
        for (h in 0 until 7) {
            val stagger = h * 0.055f
            val t = ((p - stagger) / (1f - 6 * 0.055f + 0.06f)).coerceIn(0f, 1.05f)
            val x = -sprite + (size.width + sprite * 2f) * t
            val y = startY + h * laneGap + sin(t * 18f + h) * 6f
            val frame = ((p * 60f).toInt() + h) % Sprites.HORSE_FRAMES
            drawPixelSprite(Sprites.horses[h], frame = frame, left = x, top = y, pixel = pixel)
        }
    }
}

/** Hold-sun egg: the sky goes dark, the Eclipse looms in, and a heartbeat vibrates. */
@Composable
private fun FullEclipseOverlay(haptics: Haptics, animationsOn: Boolean) {
    val dim = remember { Animatable(0f) }
    val scale = remember { Animatable(0.55f) }
    LaunchedEffect(Unit) {
        haptics.heartbeat()
        if (animationsOn) {
            launch { dim.animateTo(1f, tween(Motion.FULL_ECLIPSE_MS.toInt(), easing = FastOutSlowInEasing)) }
            launch {
                scale.animateTo(
                    1f,
                    spring(dampingRatio = Motion.SPRING_DAMPING, stiffness = 140f),
                )
            }
        } else {
            dim.snapTo(1f)
            scale.snapTo(1f)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = dim.value }
            .background(CL.VoidDeep.copy(alpha = 0.93f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PixelSpriteView(
                sprite = Sprites.eclipse,
                animated = animationsOn,
                frameMs = 120L,
                modifier = Modifier
                    .size(300.dp)
                    .graphicsLayer {
                        val s = scale.value
                        scaleX = s
                        scaleY = s
                    },
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "The sun goes dark.",
                style = MaterialTheme.typography.headlineSmall,
                color = CL.Corona,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Full eclipse · hold again any time",
                style = MaterialTheme.typography.bodySmall,
                color = CL.MoonMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Sunrise egg: every subject >= 75% — the sun rises with gold confetti. */
@Composable
private fun SunriseOverlay(animationsOn: Boolean) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animationsOn) rise.animateTo(1f, tween(Motion.EGG_SUNRISE_MS.toInt(), easing = FastOutSlowInEasing))
        else rise.snapTo(1f)
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = rise.value
        val w = size.width
        val h = size.height
        val horizon = h * 0.62f
        // Dawn wash
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0x00FF9D3A), Color(0x66FF7A3A).copy(alpha = 0.45f * p), Color(0x00FFB627)),
                startY = horizon - h * 0.45f,
                endY = horizon,
            ),
            topLeft = Offset(0f, horizon - h * 0.45f),
            size = androidx.compose.ui.geometry.Size(w, h * 0.45f),
        )
        // Rising sun
        val sunY = horizon + 120.dp.toPx() - (horizon + 120.dp.toPx()) * p
        val c = Offset(w / 2f, sunY)
        val r = 62.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(listOf(CL.Moon, CL.Corona, Color(0x00FFB627)), center = c, radius = r * 2.6f),
            radius = r * 2.6f,
            center = c,
        )
        drawCircle(color = CL.Corona, radius = r, center = c)
        // Gold confetti
        for (i in 0 until 70) {
            val seed = i * 9301 + 49297
            val x0 = (seed % 1000) / 1000f * w
            val speed = 0.55f + ((seed / 7) % 100) / 160f
            val t = (p * speed + ((seed / 13) % 100) / 100f) % 1f
            val y = h * t
            val x = x0 + sin(t * 9f + i) * 28.dp.toPx()
            val col = when (i % 3) { 0 -> CL.Corona; 1 -> CL.Moon; else -> CL.Flare }
            drawRect(color = col.copy(alpha = 0.9f), topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(7.dp.toPx(), 11.dp.toPx()))
        }
    }
    Box(Modifier.fillMaxSize()) {
        Text(
            text = "Sunrise · every subject is 75% or above",
            style = MaterialTheme.typography.titleMedium,
            color = CL.Moon,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(CL.VoidDeep.copy(alpha = 0.7f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Tightrope egg: overall attendance exactly 75.0% — the lamp-bearer walks a tightrope. */
@Composable
private fun TightropeOverlay(animationsOn: Boolean) {
    val walk = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animationsOn) walk.animateTo(1f, tween(3000, easing = FastOutSlowInEasing))
        else walk.snapTo(0.5f)
    }
    Box(Modifier.fillMaxSize().background(CL.VoidDeep.copy(alpha = 0.72f))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val y = h * 0.42f
            val p = walk.value
            // rope
            val rope = Path().apply {
                moveTo(w * 0.05f, y)
                quadraticTo(w * 0.5f, y + 26.dp.toPx() * sin(p * PI.toFloat()), w * 0.95f, y)
            }
            drawPath(rope, CL.Corona.copy(alpha = 0.9f), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            // walker
            val x = w * (0.08f + 0.84f * p)
            val bob = sin(p * 40f) * 3.dp.toPx()
            val sprite = 96.dp.toPx()
            drawPixelSprite(
                Sprites.lampBearer,
                frame = (p * 30f).toInt(),
                left = x - sprite / 2f,
                top = y - sprite * 0.82f + bob,
                pixel = sprite / 32f,
            )
            // balancing pole
            drawLine(
                color = CL.Moon,
                start = Offset(x - sprite * 0.9f, y - sprite * 0.35f + bob),
                end = Offset(x + sprite * 0.9f, y - sprite * 0.35f + bob),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
        }
        Text(
            text = "75.0% on the dot · steady steps",
            style = MaterialTheme.typography.titleMedium,
            color = CL.Moon,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(CL.VoidDeep.copy(alpha = 0.7f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** 25 December / 1 January egg: snow or fireworks. */
@Composable
private fun FestivalOverlay(animationsOn: Boolean) {
    val snow = LocalDate.now().monthValue == 12
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animationsOn) t.animateTo(1f, tween(4200, easing = LinearEasing))
        else t.snapTo(0.6f)
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = t.value
        val w = size.width
        val h = size.height
        if (snow) {
            for (i in 0 until 110) {
                val seed = i * 7349 + 9127
                val x0 = (seed % 1000) / 1000f
                val speed = 0.35f + ((seed / 11) % 100) / 130f
                val yFrac = (p * speed + ((seed / 7) % 100) / 100f) % 1f
                val x = (x0 * w + sin(p * 12f + i) * 24f + w) % w
                val r = (1.5f + (seed % 5) * 0.7f).dp.toPx()
                drawCircle(CL.Moon.copy(alpha = 0.85f), radius = r, center = Offset(x, yFrac * h))
            }
        } else {
            val bursts = listOf(0.15f to 0.22f, 0.78f to 0.18f, 0.42f to 0.38f, 0.88f to 0.46f, 0.2f to 0.55f)
            bursts.forEachIndexed { bi, (fx, fy) ->
                val start = bi * 0.15f
                val local = ((p - start) / 0.35f).coerceIn(0f, 1f)
                if (local <= 0f) return@forEachIndexed
                val c = Offset(w * fx, h * fy)
                val col = listOf(CL.Corona, CL.Aurora, CL.Flare, CL.Moon, CL.Corona)[bi]
                val radius = local * 95.dp.toPx()
                drawCircle(col.copy(alpha = (1f - local) * 0.9f), radius = 3.dp.toPx(), center = c)
                for (i in 0 until 18) {
                    val ang = i * (360f / 18f) * PI.toFloat() / 180f
                    val len = radius * (0.75f + 0.25f * sin(i * 2.1f))
                    drawLine(
                        color = col.copy(alpha = (1f - local)),
                        start = Offset(c.x + cos(ang) * len * 0.55f, c.y + sin(ang) * len * 0.55f),
                        end = Offset(c.x + cos(ang) * len, c.y + sin(ang) * len),
                        strokeWidth = 3.5f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Text(
            text = if (snow) "25 December · snow over the campus" else "1 January · fireworks for the new year",
            style = MaterialTheme.typography.titleMedium,
            color = CL.Moon,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(CL.VoidDeep.copy(alpha = 0.7f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Circle-around-the-sun egg: hidden credits. */
@Composable
private fun CreditsOverlay(onDismiss: () -> Unit, animationsOn: Boolean) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animationsOn) appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        else appear.snapTo(1f)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.VoidDeep.copy(alpha = 0.86f * appear.value))
            .clickable(role = Role.Button, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 30f },
        ) {
            PixelSpriteView(Sprites.lampBearer, animated = animationsOn, modifier = Modifier.size(84.dp))
            Spacer(Modifier.height(12.dp))
            Text("You drew a circle around the sun.", style = MaterialTheme.typography.titleLarge, color = CL.Corona, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "CampusLinx . built with love by jeetron1x\n" +
                    "made for ITER students.\n" +
                    "not affiliated with SOA University.",
                style = MaterialTheme.typography.bodyMedium,
                color = CL.Moon,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Text("Tap anywhere to go back", style = MaterialTheme.typography.labelSmall, color = CL.MoonFaint)
        }
    }
}
