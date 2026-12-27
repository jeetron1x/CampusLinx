package com.campuslinx.unofficial.ui.companions

// The user's authored companions pack, wired into the app (the lab uses the same two sheets
// through ui/eclipse/PixelSprite.kt; this file is the HOME side):
//
//   LampBearer  - the guide on Home: tap -> talk (next class bubble) + Notice "!" reaction,
//                 drag -> drop on a class card (can-miss / must-attend tip), 10 quick taps ->
//                 hide and seek. Resting moods: Worried / Celebrate / Asleep / Balance / Talk.
//   HorseTeam   - the pull-to-refresh indicator of Home: Pull while dragging, Gallop while
//                 refreshing, tap a horse to make it rear (the "catch all seven" egg).
//
// Sheets (res/drawable-nodpi/): lamp_sheet.png 96 px cells, 8 rows x 16 frames;
// horse_sheet.png 120 px cells, 7 horses x 4 rows (Idle / Gallop / Rear / Pull).
// Nearest-neighbour scaling with whole-number factors. The art is never redrawn or smoothed.

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.campuslinx.unofficial.Haptics
import com.campuslinx.unofficial.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val LAMP = 96
private const val HORSE = 120
private const val STEP = 30
private const val TEAM_W = HORSE + 6 * STEP
private const val TEAM_H = HORSE + 4

// horse_sheet.png: 4 rows per horse, 0 = Idle, 1 = Gallop, 2 = Rear, 3 = Pull.
private const val H_IDLE = 0
private const val H_GALLOP = 1
private const val H_REAR = 2
private const val H_PULL = 3
private val HORSE_FRAMES = intArrayOf(12, 8, 10, 8)
private val HORSE_FPS = intArrayOf(10, 14, 12, 10)

/**
 * Rows of lamp_sheet.png (the pack's LampState). Idle, Talk, Dragged, Celebrate, Worried,
 * Asleep and Balance are loops; Notice (the wide-eyed "!" look) plays once and falls back.
 */
enum class LampMood(val row: Int) {
    Idle(0), Talk(1), Notice(2), Dragged(3), Celebrate(4), Worried(5), Asleep(6), Balance(7),
}

private val LAMP_FRAMES = intArrayOf(16, 8, 8, 8, 12, 12, 16, 8)
private val LAMP_FPS = intArrayOf(10, 10, 12, 12, 12, 8, 6, 8)

private fun DrawScope.cell(sheet: ImageBitmap, col: Int, row: Int, w: Int, k: Int, x: Int, y: Int) =
    drawImage(
        sheet, IntOffset(col * w, row * w), IntSize(w, w), IntOffset(x, y), IntSize(w * k, w * k),
        filterQuality = FilterQuality.None,
    )

/**
 * The lamp-bearer guide (authored lamp_sheet.png), sized by [modifier] (square via aspectRatio).
 *
 * @param mood resting state: Idle, Talk (while the bubble shows a tapped message), Worried,
 *   Celebrate, Asleep (phone face down), Balance (overall exactly 75.0%).
 * @param animationsOn false = show frame 0 only, no Notice reaction, no spring back.
 * @param onTap a tap (first 9 of a quick burst): caller shows the next class and sets mood Talk.
 * @param onDrop released after a drag: the window position where the sprite centre was let go.
 * @param onDragMove while dragging: the window position of the sprite centre (Home scrolls the
 *   list when it is near the top or bottom edge, so class cards further down can be reached).
 * @param onDragEnd a drag ended without a drop (e.g. the guide row scrolled out of the list).
 * @param onPestered the 10th quick tap (each within 600 ms of the previous): start hide and seek.
 */
@Composable
fun LampBearer(
    mood: LampMood,
    modifier: Modifier = Modifier,
    animationsOn: Boolean = true,
    haptics: Haptics? = null,
    onTap: () -> Unit = {},
    onDrop: (Offset) -> Unit = {},
    onDragMove: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onPestered: () -> Unit = {},
) {
    val sheet = ImageBitmap.imageResource(R.drawable.lamp_sheet)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val hap by rememberUpdatedState(haptics)
    val animOn by rememberUpdatedState(animationsOn)
    val tapped by rememberUpdatedState(onTap)
    val dropped by rememberUpdatedState(onDrop)
    val dragMoved by rememberUpdatedState(onDragMove)
    val dragEnded by rememberUpdatedState(onDragEnd)
    val pestered by rememberUpdatedState(onPestered)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var reacting by remember { mutableStateOf(false) }
    var reaction by remember { mutableIntStateOf(0) }

    val state = when {
        dragging -> LampMood.Dragged
        reacting -> LampMood.Notice
        else -> mood
    }
    val frame = remember { mutableIntStateOf(0) }

    // Frame loop: paused in the background; Notice plays once (pack: loops = false) and falls
    // back to the mood. reacting is cleared INSIDE repeatOnLifecycle (it only returns on the
    // next resume, so clearing outside would leave the "!" look stuck when the app is left).
    LaunchedEffect(state, reaction, animationsOn) {
        if (!animationsOn) {
            frame.intValue = 0
            if (state == LampMood.Notice) reacting = false
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val total = LAMP_FRAMES[state.row]
            val step = 1000L / LAMP_FPS[state.row]
            if (state == LampMood.Notice) {
                for (f in 0 until total) {
                    frame.intValue = f
                    delay(step)
                }
                reacting = false
                return@repeatOnLifecycle
            }
            var i = 0
            while (true) {
                frame.intValue = i % total
                delay(step)
                i++
            }
        }
    }

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = "Lamp-bearer guide" }
            .onGloballyPositioned { coords = it }
            .pointerInput(Unit) {
                var taps = 0
                var lastTap = 0L
                try { awaitEachGesture {
                    val down = awaitFirstDown()
                    var moved = Offset.Zero
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        moved += change.positionChange()
                        if (!dragging && moved.getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                            val h = hap
                            if (h != null) h.longPress() else view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        }
                        if (dragging) {
                            change.consume()
                            val target = moved
                            scope.launch { drag.snapTo(target) }
                            val c = coords
                            if (c != null) dragMoved(c.localToWindow(Offset(size.width / 2f, size.height / 2f) + target))
                        }
                    }
                    if (dragging) {
                        dragging = false
                        val c = coords
                        if (c != null) dropped(c.localToWindow(Offset(size.width / 2f, size.height / 2f) + moved))
                        scope.launch {
                            if (animOn) drag.animateTo(Offset.Zero, spring(dampingRatio = 0.5f, stiffness = 300f))
                            else drag.snapTo(Offset.Zero)
                        }
                    } else {
                        taps = if (down.uptimeMillis - lastTap < 600) taps + 1 else 1
                        lastTap = down.uptimeMillis
                        reacting = true
                        reaction++
                        val h = hap
                        if (h != null) h.click() else view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        if (taps >= 10) {
                            taps = 0
                            pestered()
                        } else {
                            tapped()
                        }
                    }
                }
                } finally {
                    // Cancelled mid-drag (the list scrolled the guide row away): tell the caller.
                    if (dragging) {
                        dragging = false
                        dragEnded()
                    }
                }
            }
    ) {
        val k = (size.minDimension / LAMP).toInt().coerceAtLeast(1)
        translate(drag.value.x, drag.value.y) {
            cell(
                sheet, frame.intValue, state.row, LAMP, k,
                ((size.width - LAMP * k) / 2).toInt(), ((size.height - LAMP * k) / 2).toInt(),
            )
        }
    }
}

/**
 * Hide-and-seek: the lamp-bearer peeks from a random spot on Home, bobbing with the authored
 * Notice row. Tap to find him (the parent positions this with an offset).
 */
@Composable
fun HideSeekLamp(
    modifier: Modifier = Modifier,
    animationsOn: Boolean = true,
    onFound: () -> Unit = {},
) {
    val sheet = ImageBitmap.imageResource(R.drawable.lamp_sheet)
    val lifecycleOwner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onFound)
    val frame = remember { mutableIntStateOf(0) }
    LaunchedEffect(animationsOn) {
        if (!animationsOn) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val total = LAMP_FRAMES[LampMood.Notice.row]
            val step = 1000L / LAMP_FPS[LampMood.Notice.row]
            var i = 0
            while (true) {
                frame.intValue = i % total
                delay(step)
                i++
            }
        }
    }
    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = "Lamp-bearer hiding" }
            .pointerInput(Unit) { detectTapGestures { found() } }
    ) {
        val k = (size.minDimension / LAMP).toInt().coerceAtLeast(1)
        cell(
            sheet, frame.intValue, LampMood.Notice.row, LAMP, k,
            ((size.width - LAMP * k) / 2).toInt(), ((size.height - LAMP * k) / 2).toInt(),
        )
    }
}

/**
 * The seven horses as the pull-to-refresh indicator (authored horse_sheet.png).
 *
 * @param pull pull-to-refresh distance (0..1, PullToRefreshState.distanceFraction).
 * @param refreshing true while loading: the team gallops; otherwise the team pulls when
 *   [pull] > 0.05 and idles at rest.
 * @param onHorseTap called with the horse index (0 = lead horse drawn on top .. 6) after that
 *   horse rears once. The caller uses it for the "catch all seven" easter egg.
 */
@Composable
fun HorseTeam(
    pull: Float,
    refreshing: Boolean,
    modifier: Modifier = Modifier,
    animationsOn: Boolean = true,
    haptics: Haptics? = null,
    onHorseTap: (Int) -> Unit = {},
) {
    val sheet = ImageBitmap.imageResource(R.drawable.horse_sheet)
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hap by rememberUpdatedState(haptics)
    val tapped by rememberUpdatedState(onHorseTap)
    val state = when {
        refreshing -> H_GALLOP
        pull > 0.05f -> H_PULL
        else -> H_IDLE
    }
    var tick by remember { mutableIntStateOf(0) }
    var rearing by remember { mutableIntStateOf(-1) }
    var rearFrame by remember { mutableIntStateOf(0) }
    var rearId by remember { mutableIntStateOf(0) }

    LaunchedEffect(state, animationsOn) {
        if (!animationsOn) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(1000L / HORSE_FPS[state])
                tick++
            }
        }
    }
    // The tapped horse rears once (all 10 Rear frames), then settles back into the team state.
    LaunchedEffect(rearId, animationsOn) {
        val i = rearing
        if (i < 0) return@LaunchedEffect
        if (animationsOn) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                for (f in 0 until HORSE_FRAMES[H_REAR]) {
                    rearFrame = f
                    delay(1000L / HORSE_FPS[H_REAR])
                }
            }
        } else {
            rearFrame = 0
            delay(900L)
        }
        if (rearing == i) rearing = -1
    }
    // One tick each time another horse is "hitched" as the pull grows.
    val step = (pull.coerceIn(0f, 1f) * 7).toInt()
    LaunchedEffect(step, refreshing) {
        val h = hap
        if (step > 0 && !refreshing && h != null) h.tick()
    }

    Canvas(
        modifier
            .aspectRatio(TEAM_W.toFloat() / TEAM_H)
            .semantics { contentDescription = "Seven horses refresh team" }
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val k = minOf(size.width / TEAM_W, size.height / TEAM_H).coerceAtLeast(1)
                    val x = (p.x - (size.width - TEAM_W * k) / 2f) / k
                    // Horse 0 is drawn on top, so each horse behind it shows mainly its head.
                    val i = ((x - 82f) / STEP).toInt().coerceIn(0, 6)
                    rearFrame = 0
                    rearing = i
                    rearId++
                    val h = hap
                    if (h != null) h.click() else view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    tapped(i)
                }
            }
    ) {
        val k = minOf(size.width.toInt() / TEAM_W, size.height.toInt() / TEAM_H).coerceAtLeast(1)
        val left = ((size.width - TEAM_W * k) / 2).toInt()
        val top = ((size.height - TEAM_H * k) / 2).toInt()
        for (h in 6 downTo 0) {
            val s = if (h == rearing) H_REAR else state
            val f = if (h == rearing) rearFrame else (tick + h * 3) % HORSE_FRAMES[s]
            cell(sheet, f, h * 4 + s, HORSE, k, left + h * STEP * k, top + (h % 2) * 4 * k)
        }
    }
}

/**
 * True while the phone is lying flat, face down (accelerometer z about -9.8 m/s^2 and the
 * phone nearly level). The sensor is only registered while the screen is resumed, and the
 * value goes back to false when the app is paused. No permission is needed.
 */
@Composable
fun rememberFaceDown(): State<Boolean> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val faceDown = remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < 3) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                // Face down and almost level: gravity pushes into the screen (z ~ -9.8),
                // the in-plane tilt stays small so a phone held upright in the hand is not "asleep".
                val down = z < -8.5f && abs(x) < 3.5f && abs(y) < 3.5f
                if (down != faceDown.value) faceDown.value = down
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                if (manager != null && accelerometer != null) {
                    runCatching { manager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI) }
                }
            }

            override fun onPause(owner: LifecycleOwner) {
                runCatching { manager?.unregisterListener(listener) }
                faceDown.value = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { manager?.unregisterListener(listener) }
        }
    }
    return faceDown
}
