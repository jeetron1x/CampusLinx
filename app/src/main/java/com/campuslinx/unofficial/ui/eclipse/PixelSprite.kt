package com.campuslinx.unofficial.ui.eclipse

// Shared pixel-sprite player for the lab's hero characters (Eclipse, Sun, Lamp-bearer, Chariot
// wheel, Seven horses). Nearest-neighbour scaling with whole-number scale factors. Do not redraw
// or smooth the art.
//
// Sheets:
//   eclipse_sheet.png      144 px cells, 8 rows x 16 frames  (user's pack)
//   lamp_sheet.png          96 px cells, 8 rows x 16 frames  (user's companions pack, authored)
//   horse_sheet.png        120 px cells, 7 horses x 4 rows   (user's companions pack, authored)
//   sun_sheet.png, chariotwheel_sheet.png   144 px cells, 7 rows (generated in inspect/scripts/gen_cast.py)
//
// Loop model (fixes "the loop looks bad / repeats itself"):
//   A row is split into an optional INTRO (frames 0..intro-1: the pop, flare, flinch or flash
//   frames) and a LOOP TAIL (loopStart..loopEnd). A cue plays the whole row once and returns to
//   the resting state; the resting state plays the intro once and then only the tail, so the
//   action never re-triggers every cycle. Tail frames are the calm, seamless part of the row.

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.campuslinx.unofficial.Haptics
import com.campuslinx.unofficial.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val CELL = 144
private const val LAMP_CELL = 96
private const val HORSE_CELL = 120

// Authored horse_sheet.png team layout (from the pack): 7 horses, each drawn at x = h * 30 and
// y = (h % 2) * 4, back horse first so horse 0 (lead) overlaps the others.
private const val HORSE_STEP = 30
private const val TEAM_W = HORSE_CELL + 6 * HORSE_STEP
private const val TEAM_H = HORSE_CELL + 4

// Row inside one horse's 4-row block of horse_sheet.png.
private const val H_IDLE = 0
private const val H_GALLOP = 1
private const val H_REAR = 2
private const val H_PULL = 3
private val HORSE_FRAMES = intArrayOf(12, 8, 10, 8)

// Rows of the authored lamp_sheet.png.
private const val LAMP_IDLE = 0
private const val LAMP_TALK = 1
private const val LAMP_NOTICE = 2
private const val LAMP_DRAGGED = 3
private const val LAMP_CELEBRATE = 4
private const val LAMP_WORRIED = 5
private const val LAMP_ASLEEP = 6

/**
 * How one sheet row is played.
 * @param frames how many frames the row has (also the length of a cue)
 * @param fps speed of the intro / cue frames
 * @param intro frames 0..intro-1 are played once when the row becomes the resting state
 * @param loopStart first frame of the resting loop (inclusive)
 * @param loopEnd last frame of the resting loop (inclusive)
 * @param loopFps speed of the resting loop
 * @param pingPong the tail bounces back and forth (used for the Eclipse pack, whose tail frames
 *   settle rather than form a cycle); false wraps loopEnd -> loopStart (all other sheets, whose
 *   rows are loops).
 */
data class SpriteRow(
    val frames: Int,
    val fps: Int,
    val intro: Int = 0,
    val loopStart: Int = 0,
    val loopEnd: Int = frames - 1,
    val loopFps: Int = fps,
    val pingPong: Boolean = false,
)

/** The lab's hero characters and the sheet each one is drawn from. */
enum class LabHero(val label: String, val sheet: Int, val cell: Int) {
    Eclipse("ECLIPSE", R.drawable.eclipse_sheet, CELL),
    Sun("SUN", R.drawable.sun_sheet, CELL),
    LampBearer("LAMP-BEARER", R.drawable.lamp_sheet, LAMP_CELL),
    ChariotWheel("CHARIOT WHEEL", R.drawable.chariotwheel_sheet, CELL),
    SevenHorses("SEVEN HORSES", R.drawable.horse_sheet, HORSE_CELL),
}

/**
 * Row index in the sheet for a state, for the single-sprite heroes.
 * Sun / Chariot wheel sheets have 7 rows (Laugh = row 4); their Defeated state reuses the
 * battered Hurt row with a slower loop. The lamp-bearer uses the authored rows of lamp_sheet.png
 * (Talk = React, Celebrate = Laugh, Worried = Hurt and Defeated, Balance row is unused in the lab).
 * Seven horses is a team of 7 x 4 rows and picks rows per horse in [horseRow].
 */
fun LabHero.rowOf(state: EclipseState): Int = when (this) {
    LabHero.Eclipse -> state.row
    LabHero.Sun, LabHero.ChariotWheel -> minOf(state.row, 6)
    LabHero.LampBearer -> when (state) {
        EclipseState.Idle -> LAMP_IDLE
        EclipseState.Notice -> LAMP_NOTICE
        EclipseState.React -> LAMP_TALK
        EclipseState.Dragged -> LAMP_DRAGGED
        EclipseState.Laugh -> LAMP_CELEBRATE
        EclipseState.Hurt, EclipseState.Defeated -> LAMP_WORRIED
        EclipseState.Asleep -> LAMP_ASLEEP
    }
    LabHero.SevenHorses -> H_IDLE
}

/** Sheet row of one horse (0 = lead horse, drawn on top) in horse_sheet.png. */
private fun horseRow(horse: Int, state: EclipseState, rearHorse: Int): Int = horse * 4 + when (state) {
    EclipseState.Idle -> H_IDLE
    EclipseState.Notice -> H_REAR                                  // all seven rear up together
    EclipseState.React -> if (horse == rearHorse) H_REAR else H_IDLE // only the tapped horse rears
    EclipseState.Dragged -> H_PULL
    EclipseState.Laugh -> H_GALLOP
    EclipseState.Hurt, EclipseState.Defeated -> H_PULL
    EclipseState.Asleep -> H_IDLE
}

/** Playback spec for one hero + state. */
fun LabHero.specFor(state: EclipseState): SpriteRow = when (this) {
    LabHero.Eclipse -> when (state) {
        // The user's Eclipse pack is authored as cue animations (pop / flare / bursts), so the
        // resting loop skips the intro frames and gently ping-pongs the settled tail.
        EclipseState.Idle -> SpriteRow(16, 12)
        EclipseState.Notice -> SpriteRow(8, 12, intro = 3, loopStart = 3, loopEnd = 7, loopFps = 10, pingPong = true)
        EclipseState.React -> SpriteRow(10, 14, intro = 3, loopStart = 3, loopEnd = 9, loopFps = 12, pingPong = true)
        EclipseState.Dragged -> SpriteRow(8, 12)
        EclipseState.Laugh -> SpriteRow(12, 10)
        EclipseState.Hurt -> SpriteRow(12, 12, intro = 3, loopStart = 3, loopEnd = 11, loopFps = 10, pingPong = true)
        EclipseState.Asleep -> SpriteRow(16, 7)
        EclipseState.Defeated -> SpriteRow(16, 10, intro = 10, loopStart = 10, loopEnd = 15, loopFps = 8, pingPong = true)
    }
    LabHero.Sun, LabHero.ChariotWheel -> when (state) {
        // Generated hero sheets: intro + periodic tail, so the tail simply wraps.
        EclipseState.Idle -> SpriteRow(16, 12)
        EclipseState.Notice -> SpriteRow(8, 12, intro = 2, loopStart = 2, loopEnd = 7, loopFps = 10)
        EclipseState.React -> SpriteRow(10, 14, intro = 3, loopStart = 3, loopEnd = 9, loopFps = 12)
        EclipseState.Dragged -> SpriteRow(8, 12)
        EclipseState.Laugh -> SpriteRow(12, 10)
        EclipseState.Hurt -> SpriteRow(12, 12, intro = 3, loopStart = 3, loopEnd = 11, loopFps = 10)
        EclipseState.Asleep -> SpriteRow(16, 7)
        EclipseState.Defeated -> SpriteRow(12, 12, intro = 3, loopStart = 3, loopEnd = 11, loopFps = 7)
    }
    LabHero.LampBearer -> when (state) {
        // Authored lamp_sheet.png. Idle/Talk/Dragged/Celebrate/Worried/Asleep are loops as
        // authored. Notice (frames 0..7) starts with a plain frame and then holds the wide-eyed
        // "!" look while bobbing, so the resting loop skips frame 0 and wraps 1..7. Defeated
        // reuses Worried, slowed down.
        EclipseState.Idle -> SpriteRow(16, 10)
        EclipseState.Notice -> SpriteRow(8, 12, intro = 1, loopStart = 1, loopEnd = 7, loopFps = 10)
        EclipseState.React -> SpriteRow(8, 10)
        EclipseState.Dragged -> SpriteRow(8, 12)
        EclipseState.Laugh -> SpriteRow(12, 12)
        EclipseState.Hurt -> SpriteRow(12, 8)
        EclipseState.Asleep -> SpriteRow(16, 6)
        EclipseState.Defeated -> SpriteRow(12, 8, loopFps = 5)
    }
    LabHero.SevenHorses -> when (state) {
        // Authored horse_sheet.png has only Idle (12f), Gallop (8f), Rear (10f) and Pull (8f)
        // rows, so the extra lab states reuse those rows:
        EclipseState.Idle -> SpriteRow(12, 10)                        // all seven idle
        EclipseState.Notice -> SpriteRow(10, 12)                      // all seven rear up
        EclipseState.React -> SpriteRow(10, 12, loopFps = 10)         // tapped horse rears, rest idle
        EclipseState.Dragged -> SpriteRow(8, 10)                      // pulling
        EclipseState.Laugh -> SpriteRow(8, 14)                        // gallop
        EclipseState.Hurt -> SpriteRow(8, 10, loopFps = 6)            // pulling, slowed
        EclipseState.Asleep -> SpriteRow(12, 10, loopFps = 4)         // idle, slowed right down
        EclipseState.Defeated -> SpriteRow(8, 10, loopFps = 4)        // pulling, slowed right down
    }
}

/**
 * mood: the resting state (Idle, Laugh, Asleep, Dragged...).
 * cue + cueId: play a state on demand; increase cueId each time.
 * haptics: optional; drag/poke feedback goes through the app's Haptics helper so the Settings
 * toggle and the system haptic setting are respected.
 */
@Composable
fun HeroSprite(
    hero: LabHero,
    mood: EclipseState,
    modifier: Modifier = Modifier,
    cue: EclipseState? = null,
    cueId: Int = 0,
    haptics: Haptics? = null,
) {
    val sheet = ImageBitmap.imageResource(hero.sheet)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val currentMood by rememberUpdatedState(mood)
    var oneShot by remember { mutableStateOf(if (mood == EclipseState.Idle) EclipseState.Notice else null) }
    var plays by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var rearHorse by remember { mutableIntStateOf(0) }

    val state = when {
        mood == EclipseState.Defeated -> mood
        dragging -> EclipseState.Dragged
        else -> oneShot ?: mood
    }
    val spec = hero.specFor(state)
    val row = hero.rowOf(state)
    val frame = remember(state, plays) { mutableIntStateOf(0) }
    val isCue = oneShot != null && mood != EclipseState.Defeated

    // Frame loop, paused while the app is in the background and resumed when it comes back.
    // NOTE: oneShot must be cleared INSIDE repeatOnLifecycle - repeatOnLifecycle only returns
    // from its block on the next resume, so clearing outside left one-shot cues frozen forever.
    LaunchedEffect(state, plays, isCue, hero) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val once = if (isCue) spec.frames else spec.intro
            for (f in 0 until once) {
                frame.intValue = f
                delay(1000L / spec.fps)
            }
            if (isCue) {
                oneShot = null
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
    val firstCue = remember { cueId }
    LaunchedEffect(cueId) { if (cueId != firstCue && cue != null) { oneShot = cue; plays++ } }

    Canvas(
        modifier.aspectRatio(1f).pointerInput(hero) {
            awaitEachGesture {
                val down = awaitFirstDown()
                finger = down.position
                // Seven horses: the tap picks the horse whose head is under the finger, as in the
                // companions pack (horse 0 is drawn on top, each horse behind shows its head).
                if (hero == LabHero.SevenHorses) {
                    val k = minOf(size.width / TEAM_W, size.height / TEAM_H).coerceAtLeast(1)
                    val left = (size.width - TEAM_W * k) / 2
                    val x = (down.position.x - left) / k
                    rearHorse = ((x - 82f) / HORSE_STEP).roundToInt().coerceIn(0, 6)
                }
                var moved = Offset.Zero
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    moved += change.positionChange()
                    finger = change.position
                    if (!dragging && moved.getDistance() > viewConfiguration.touchSlop) {
                        dragging = true
                        if (haptics != null) haptics.longPress() else view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    }
                    if (dragging) {
                        change.consume()
                        val target = moved
                        scope.launch { drag.snapTo(target) }
                    }
                }
                if (dragging) {
                    dragging = false
                    scope.launch { drag.animateTo(Offset.Zero, spring(dampingRatio = 0.4f, stiffness = 300f)) }
                } else {
                    oneShot = if (oneShot == EclipseState.Asleep || (oneShot == null && currentMood == EclipseState.Asleep))
                        EclipseState.Notice else EclipseState.React
                    plays++
                }
                if (haptics != null) haptics.click() else view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                finger = null
            }
        }
    ) {
        val f = frame.intValue.coerceIn(0, spec.frames - 1)
        if (hero == LabHero.SevenHorses) {
            // Seven horses: draw the whole team back to front, whole-number scale (same layout as
            // HorseTeam in the companions pack).
            val k = minOf(size.width.toInt() / TEAM_W, size.height.toInt() / TEAM_H).coerceAtLeast(1)
            val left = ((size.width - TEAM_W * k) / 2).toInt()
            val top = ((size.height - TEAM_H * k) / 2).toInt()
            translate(drag.value.x, drag.value.y) {
                for (h in 6 downTo 0) {
                    val r = horseRow(h, state, rearHorse)
                    val fh = (f + h * 3) % HORSE_FRAMES[r % 4]
                    drawImage(
                        image = sheet,
                        srcOffset = IntOffset(fh * HORSE_CELL, r * HORSE_CELL),
                        srcSize = IntSize(HORSE_CELL, HORSE_CELL),
                        dstOffset = IntOffset(left + h * HORSE_STEP * k, top + (h % 2) * 4 * k),
                        dstSize = IntSize(HORSE_CELL * k, HORSE_CELL * k),
                        filterQuality = FilterQuality.None
                    )
                }
            }
        } else {
            // Single sprite: whole-number scaling keeps the pixels crisp.
            val cell = hero.cell
            val k = (size.minDimension / cell).toInt().coerceAtLeast(1)
            val left = ((size.width - cell * k) / 2).toInt()
            val top = ((size.height - cell * k) / 2).toInt()
            translate(drag.value.x, drag.value.y) {
                drawImage(
                    image = sheet,
                    srcOffset = IntOffset(f * cell, row * cell),
                    srcSize = IntSize(cell, cell),
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(cell * k, cell * k),
                    filterQuality = FilterQuality.None
                )
                // Eclipse-only: pupils follow the finger (art from the user's pack).
                if (hero == LabHero.Eclipse) ECLIPSE_EYES[row][f]?.let { e ->
                    val p = finger
                    val lookX = if (p == null) 0 else ((p.x - size.width / 2) / (size.width / 4)).coerceIn(-1f, 1f).times(2).roundToInt()
                    val lookY = if (p == null) 0 else if (p.y > size.height / 2) 1 else 0
                    for ((i, side) in listOf(0 to -1, 2 to 1)) {
                        val x = e[i] - side + lookX - 1
                        val y = e[i + 1] + lookY - 2
                        drawRect(Color(0xFF06030D), Offset((left + x * k).toFloat(), (top + y * k).toFloat()), Size(2f * k, 5f * k))
                    }
                }
            }
        }
    }
}
