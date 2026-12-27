package com.campuslinx.unofficial.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ExperimentalGraphicsApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.campuslinx.unofficial.Motion
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.data.Secrets
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.portal.PortalSync
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.companions.NightOwlOverlay
import com.campuslinx.unofficial.ui.components.AmbientBackground
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.screens.AttendanceTab
import com.campuslinx.unofficial.ui.screens.CalendarScreen
import com.campuslinx.unofficial.ui.screens.EclipseLabScreen
import com.campuslinx.unofficial.ui.screens.HomeScreen
import com.campuslinx.unofficial.ui.screens.MoreItem
import com.campuslinx.unofficial.ui.screens.MoreSheet
import com.campuslinx.unofficial.ui.screens.NoticesScreen
import com.campuslinx.unofficial.ui.screens.OfficialLinks
import com.campuslinx.unofficial.ui.screens.PortalScreen
import com.campuslinx.unofficial.ui.screens.ProfileScreen
import com.campuslinx.unofficial.ui.screens.ResultsScreen
import com.campuslinx.unofficial.ui.screens.SettingsScreen
import com.campuslinx.unofficial.ui.screens.TimetableScreen
import com.campuslinx.unofficial.ui.screens.WebScreen
import com.campuslinx.unofficial.ui.screens.openInChrome
import com.campuslinx.unofficial.ui.theme.CL
import com.campuslinx.unofficial.ui.theme.CampusLinxTheme
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Bottom bar destinations, in prompt order. More opens the sheet, not a page. */
enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", AppIcons.Home),
    Attendance("Attendance", AppIcons.Attendance),
    More("More", AppIcons.More),
    Calendar("Calendar", AppIcons.Calendar),
    Results("Results", AppIcons.Results),
    Profile("Profile", AppIcons.Person),
}

/** Full-screen pages drawn on top of the tabs. */
sealed interface Overlay {
    data object Notices : Overlay
    data object Settings : Overlay
    data object EclipseLab : Overlay
    data object Adventure : Overlay
    /** real portal login + real data (profile, attendance, results). */
    data object Portal : Overlay
    /** timetable photo -> classes imported into Today's classes. */
    data object TimetableImport : Overlay
    data class Web(val title: String, val url: String) : Overlay
}

/** Snapshot of the old screen while the wheel-break transition plays. */
private class WheelBreak(
    val id: Int,
    val bitmap: ImageBitmap,
    val tapFractionX: Float, // horizontal position of the tapped tab (0..1 of the screen width)
)

@OptIn(ExperimentalGraphicsApi::class)
@Composable
fun CampusLinxApp(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tabName by rememberSaveable { mutableStateOf(Tab.Home.name) }
    val tab = Tab.valueOf(tabName)
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var overlay by rememberSaveable(stateSaver = OverlaySaver) { mutableStateOf<Overlay?>(null) }

    val hapticsOn by prefs.haptics.collectAsStateWithLifecycle()
    val wheelBreakOn by prefs.wheelBreak.collectAsStateWithLifecycle()
    val reminders by prefs.reminders.collectAsStateWithLifecycle()
    val secrets by prefs.secrets.collectAsStateWithLifecycle()
    val haptics = rememberHaptics(hapticsOn)

    // Ambient sky/specks + looping sprites only run while the app is on screen and animations are on.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val systemAnimationsOn = remember { systemAnimationsEnabled(context) }
    val ambientActive = lifecycleState == Lifecycle.State.RESUMED && systemAnimationsOn

    // Saved portal account (token + cached records). Null until the user signs in once.
    val portal by PortalStore.snapshot.collectAsStateWithLifecycle()
    val account = portal.account
    var relogin by rememberSaveable { mutableStateOf(false) }
    val attendance = portal.attendance

    // Night owl: a full-screen visit drawn at the root, above the bottom bar and every overlay.
    var nightOwl by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(lifecycleState, account?.token, portal.needsGate, portal.needsSignIn) {
        if (account != null && lifecycleState == Lifecycle.State.RESUMED) PortalSync.foreground(prefs)
    }

    // Night owl visits by itself between midnight and 4 am, at most once per night, the first
    // time the signed-in app comes to the front. (Settings has a debug trigger to preview it.)
    LaunchedEffect(lifecycleState, account != null, relogin) {
        if (lifecycleState != Lifecycle.State.RESUMED || account == null || relogin || nightOwl) return@LaunchedEffect
        val now = LocalDateTime.now()
        val day = now.toLocalDate().toEpochDay()
        if (now.hour in 0..3 && !prefs.nightOwlShownOn(day)) {
            prefs.markNightOwlShown(day)
            if (prefs.discover(Secrets.OWL)) haptics.riseClick()
            nightOwl = true
        }
    }

    // First run / signed out / "Sign in again": the sign-in screen is the whole app (no tabs, no bottom bar).
    if (account == null || relogin) {
        PortalScreen(
            prefs = prefs,
            onOpenTimetable = {},
            onBack = if (account != null) ({ relogin = false }) else null,
            rootLogin = true,
            onSignedIn = { relogin = false },
        )
        return
    }

    // ---- Wheel break (tab switches only; the bottom bar never moves) ----
    val contentLayer = rememberGraphicsLayer()
    var wheelBreak by remember { mutableStateOf<WheelBreak?>(null) }
    var wbRequest by remember { mutableIntStateOf(0) }

    fun selectTab(target: Tab, index: Int) {
        if (target == Tab.More) {
            haptics.click()
            wheelBreak = null
            sheetOpen = true
            return
        }
        if (target == tab && wheelBreak == null) return
        val req = ++wbRequest
        wheelBreak = null // a new tap ends a running break at once
        haptics.click()
        if (!wheelBreakOn || !systemAnimationsOn) {
            tabName = target.name
            haptics.thud()
            return
        }
        val tapFractionX = (index + 0.5f) / Tab.entries.size
        scope.launch {
            // Capture the old screen before switching.
            val shot = runCatching { contentLayer.toImageBitmap() }.getOrNull()
            if (req != wbRequest) return@launch // superseded by a newer tap
            tabName = target.name
            if (shot != null) {
                wheelBreak = WheelBreak(req, shot, tapFractionX)
                delay(110L)
                haptics.thud()
            } else {
                haptics.thud()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.Void),
    ) {
        AmbientBackground(
            active = ambientActive,
            modifier = Modifier.matchParentSize(),
            sunlit = attendance.isSunlit,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            if (portal.needsSignIn) {
                SessionExpiredBanner(onSignIn = { relogin = true })
            } else if (portal.needsGate) {
                // Automatic refresh pauses until the user completes the connection check.
                PortalCheckBanner(onVerify = { overlay = Overlay.Portal })
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .drawWithContent {
                        contentLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(contentLayer)
                    },
            ) {
                when (tab) {
                    Tab.Home -> HomeScreen(
                        onOpenAttendance = { tabName = Tab.Attendance.name },
                        onOpenNotices = { overlay = Overlay.Notices },
                        onOpenPortal = { openInChrome(context, OfficialLinks.PORTAL) },
                        onOpenTimetable = { overlay = Overlay.TimetableImport },
                        prefs = prefs,
                        hapticsOn = hapticsOn,
                        animationsOn = systemAnimationsOn,
                    )
                    Tab.Attendance -> AttendanceTab(animationsOn = systemAnimationsOn)
                    Tab.Calendar -> CalendarScreen(
                        schedule = prefs.timetable.collectAsStateWithLifecycle().value,
                        reminders = reminders,
                        onAddReminder = prefs::addReminder,
                        onRemoveReminder = prefs::removeReminder,
                        onOpenOfficialCalendar = { overlay = Overlay.Web("Academic calendar", OfficialLinks.CALENDAR) },
                    )
                    Tab.Results -> ResultsScreen()
                    Tab.Profile -> ProfileScreen(
                        prefs = prefs,
                        onOpenPortal = { overlay = Overlay.Portal },
                    )
                    Tab.More -> Unit // More is a sheet; the sheet below keeps this branch empty.
                }

                // Wheel-break overlay: spokes -> hold -> 8 wedges fly apart (recomposed nowhere).
                val wb = wheelBreak
                if (wb != null) {
                    WheelBreakOverlay(
                        state = wb,
                        animationsOn = systemAnimationsOn,
                        onDone = { if (wheelBreak?.id == wb.id) wheelBreak = null },
                    )
                }
            }
            BottomBar(
                selected = if (sheetOpen) Tab.More else tab,
                onSelect = { target -> selectTab(target, target.ordinal) },
            )
        }

        if (sheetOpen) {
            MoreSheet(
                onDismiss = { sheetOpen = false },
                onOpen = { item ->
                    sheetOpen = false
                    when (item) {
                        MoreItem.Notices -> overlay = Overlay.Notices
                        MoreItem.Settings -> overlay = Overlay.Settings
                        MoreItem.Adventure -> overlay = Overlay.Adventure
                        MoreItem.Portal -> overlay = Overlay.Portal
                        else -> OfficialLinks.forItem(item)?.let { url -> overlay = Overlay.Web(item.label, url) }
                    }
                },
            )
        }

        when (val ov = overlay) {
            is Overlay.Notices -> NoticesScreen(
                onBack = { overlay = null },
                onOpenOfficial = { overlay = Overlay.Web("ITER notices", OfficialLinks.NOTICES) },
            )
            is Overlay.Settings -> SettingsScreen(
                hapticsOn = hapticsOn,
                wheelBreakOn = wheelBreakOn,
                secretsFound = secrets.size,
                onHapticsChange = prefs::setHaptics,
                onWheelBreakChange = prefs::setWheelBreak,
                onBack = { overlay = null },
                onOpenPortal = { openInChrome(context, OfficialLinks.PORTAL) },
                onOpenEclipseLab = { overlay = Overlay.EclipseLab },
                onOpenNightOwl = {
                    overlay = null
                    nightOwl = true
                },
            )
            is Overlay.EclipseLab -> EclipseLabScreen(
                hapticsOn = hapticsOn,
                animationsOn = systemAnimationsOn,
                onBack = { overlay = null },
            )
            is Overlay.Adventure -> com.campuslinx.unofficial.adventure.AdventureScreen(
                onBack = { overlay = null }, hapticsOn = hapticsOn, animations = systemAnimationsOn
            )
            is Overlay.Portal -> PortalScreen(
                prefs = prefs,
                onOpenTimetable = { overlay = Overlay.TimetableImport },
                onBack = { overlay = null },
                onSignedIn = { overlay = null },
            )
            is Overlay.TimetableImport -> TimetableScreen(
                prefs = prefs,
                onBack = { overlay = null },
            )
            is Overlay.Web -> WebScreen(
                title = ov.title,
                url = ov.url,
                onBack = { overlay = null },
            )
            null -> Unit
        }

        // Night visit: full-screen, above the bottom bar, side sheets and overlays.
        if (nightOwl) {
            NightOwlOverlay(onDismiss = { nightOwl = false }, hapticsOn = hapticsOn)
        }
    }
}

/**
 * The wheel-break transition: the old screen (captured with rememberGraphicsLayer) is shown
 * while 8 spoke lines shoot out of the tapped point (0-150 ms), hold (150-250 ms), then the
 * old screen splits into 8 wedges that fly apart (250-600 ms) and fade to the new screen.
 */
@Composable
private fun WheelBreakOverlay(
    state: WheelBreak,
    animationsOn: Boolean,
    onDone: () -> Unit,
) {
    val time = remember(state.id) { Animatable(0f) }
    LaunchedEffect(state.id) {
        if (animationsOn) {
            time.animateTo(Motion.WHEEL_BREAK_TOTAL.toFloat(), tween(Motion.WHEEL_BREAK_TOTAL.toInt(), easing = LinearEasing))
        } else {
            time.snapTo(Motion.WHEEL_BREAK_TOTAL.toFloat())
        }
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        val w = size.width
        val h = size.height
        val origin = Offset(w * state.tapFractionX, h * 0.42f)
        val bitmap = state.bitmap
        val dstW = w.toInt().coerceAtLeast(1)
        val dstH = h.toInt().coerceAtLeast(1)
        val maxR = hypot(w, h) + 48.dp.toPx()

        if (t < Motion.WHEEL_BREAK_HOLD_END) {
            // Old screen still whole.
            drawImage(
                image = bitmap,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(dstW, dstH),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
            // 0..150: 8 spoke lines shoot out from the tapped point; 150..250: hold.
            val grow = (t / Motion.WHEEL_BREAK_SHOOT_END.toFloat()).coerceIn(0f, 1f)
            val eased = 1f - (1f - grow) * (1f - grow) // fast out
            for (i in 0 until 8) {
                val ang = (i * 45f - 90f) * PI.toFloat() / 180f
                val len = maxR * eased
                val end = Offset(origin.x + cos(ang) * len, origin.y + sin(ang) * len)
                drawLine(
                    color = if (i % 2 == 0) CL.Corona else CL.Moon,
                    start = origin,
                    end = end,
                    strokeWidth = (5f - 2f * grow) * density,
                    cap = StrokeCap.Round,
                )
            }
            // Bright hub at the tap point.
            drawCircle(color = CL.Moon, radius = 7.dp.toPx() * (1f - 0.4f * grow), center = origin)
            drawCircle(color = CL.Corona.copy(alpha = 0.5f), radius = 16.dp.toPx(), center = origin, style = Stroke(2.dp.toPx()))
        } else {
            // 250..600: 8 wedges fly apart around the tap point, rotating a little, fading out.
            val p = ((t - Motion.WHEEL_BREAK_HOLD_END) / Motion.WHEEL_BREAK_WEDGE_MS).coerceIn(0f, 1f)
            val e = p * p
            val push = maxR * 0.55f * e
            val gap = (1.6f + 5f * p)
            for (i in 0 until 8) {
                val a0 = (i * 45f + gap) * PI.toFloat() / 180f
                val a1 = ((i + 1) * 45f - gap) * PI.toFloat() / 180f
                val mid = (i * 45f + 22.5f) * PI.toFloat() / 180f
                val wedge = Path().apply {
                    moveTo(origin.x, origin.y)
                    lineTo(origin.x + cos(a0) * maxR, origin.y + sin(a0) * maxR)
                    lineTo(origin.x + cos(mid) * maxR * 1.15f, origin.y + sin(mid) * maxR * 1.15f)
                    lineTo(origin.x + cos(a1) * maxR, origin.y + sin(a1) * maxR)
                    close()
                }
                clipPath(wedge) {
                    drawImage(
                        image = bitmap,
                        dstOffset = IntOffset((cos(mid) * push).toInt(), (sin(mid) * push - 40.dp.toPx() * e).toInt()),
                        dstSize = IntSize(dstW, dstH),
                        alpha = (1f - 0.9f * p).coerceIn(0f, 1f),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                    )
                }
            }
        }
    }
}

/** Thin bar above the tabs when the portal session expired: saved data is still visible. */
@Composable
private fun SessionExpiredBanner(onSignIn: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CL.Flare.copy(alpha = 0.14f))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Portal session expired — showing saved data",
            style = MaterialTheme.typography.bodySmall,
            color = CL.Moon,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Sign in",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = CL.Corona,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .selectable(selected = false, role = Role.Button, onClick = onSignIn)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/**
 * Thin bar when the portal asked for a Cloudflare connection check: the app keeps retrying quietly
 * in the background and shows saved data; "Verify" opens the portal screen's check on demand.
 */
@Composable
private fun PortalCheckBanner(onVerify: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CL.Corona.copy(alpha = 0.14f))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Portal couldn't be refreshed — showing saved data",
            style = MaterialTheme.typography.bodySmall,
            color = CL.Moon,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Verify",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = CL.Corona,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .selectable(selected = false, role = Role.Button, onClick = onVerify)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

// rememberSaveable saver for the small Overlay hierarchy (survives rotation / process death).
private val OverlaySaver = androidx.compose.runtime.saveable.Saver<Overlay?, List<String>>(
    save = { ov ->
        when (ov) {
            null -> listOf("none")
            is Overlay.Notices -> listOf("notices")
            is Overlay.Settings -> listOf("settings")
            is Overlay.EclipseLab -> listOf("eclipselab")
            is Overlay.Adventure -> listOf("adventure")
            is Overlay.Portal -> listOf("portal")
            is Overlay.TimetableImport -> listOf("timetable")
            is Overlay.Web -> listOf("web", ov.title, ov.url)
        }
    },
    restore = { list ->
        when (list.firstOrNull()) {
            "notices" -> Overlay.Notices
            "settings" -> Overlay.Settings
            "eclipselab" -> Overlay.EclipseLab
            "adventure" -> Overlay.Adventure
            "portal" -> Overlay.Portal
            "timetable" -> Overlay.TimetableImport
            "web" -> if (list.size >= 3 && list[2].startsWith("https://", ignoreCase = true)) Overlay.Web(list[1], list[2]) else null
            else -> null
        }
    },
)

@Composable
private fun BottomBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        color = CL.DuskDeep,
        contentColor = CL.Moon,
        border = BorderStroke(1.dp, CL.Stroke),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            val tabs = Tab.entries
            val itemWidth = maxWidth / tabs.size
            val selectedIndex = tabs.indexOf(selected)
            val underlineWidth = 22.dp
            val slide = remember { spring<androidx.compose.ui.unit.Dp>(dampingRatio = Motion.SPRING_DAMPING, stiffness = Motion.SPRING_STIFFNESS) }
            val underlineX by animateDpAsState(
                targetValue = itemWidth * selectedIndex + (itemWidth - underlineWidth) / 2,
                animationSpec = slide,
                label = "tab-underline",
            )
            val targetX = itemWidth * selectedIndex + (itemWidth - underlineWidth) / 2
            val moving = kotlin.math.abs((underlineX - targetX).value) > 0.75f
            // The indicator stretches while it slides and settles to its resting width.
            val stretch by animateDpAsState(
                targetValue = if (moving) underlineWidth * 1.9f else underlineWidth,
                animationSpec = slide,
                label = "tab-stretch",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { item ->
                    BarItem(
                        tab = item,
                        selected = item == selected,
                        onClick = { onSelect(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // Corona underline attached right under the selected label.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset((underlineX - maxWidth / 2 + (stretch - underlineWidth) / 2).roundToPx(), 0) }
                    .padding(bottom = 5.dp)
                    .width(stretch)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CL.Corona),
            )
        }
    }
}

@Composable
private fun BarItem(
    tab: Tab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Motion.SPRING_DAMPING, stiffness = Motion.SPRING_STIFFNESS),
        label = "tab-icon-scale",
    )
    val tint = if (selected) CL.Corona else CL.MoonMuted
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(top = 6.dp, bottom = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

private fun systemAnimationsEnabled(context: Context): Boolean {
    val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return scale > 0f
}

/** Root composable used by MainActivity. */
@Composable
fun CampusLinxRoot(prefs: Prefs) {
    CampusLinxTheme {
        CampusLinxApp(prefs = prefs)
    }
}
