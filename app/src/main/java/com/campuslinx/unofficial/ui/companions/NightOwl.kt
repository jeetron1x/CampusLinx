package com.campuslinx.unofficial.ui.companions

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.theme.CL
import kotlinx.coroutines.delay

private enum class Owl(val row: Int, val frames: Int, val fps: Int, val loops: Boolean) {
    Idle(0, 16, 10, true), FlyIn(1, 12, 14, false), Hoot(2, 10, 10, false), Ruffled(3, 12, 14, false),
    Yawn(4, 12, 8, false), Asleep(5, 16, 6, true), FlyAway(6, 10, 14, false)
}

// Eye centres per frame; null = eyes closed.
private val OWL_EYES = arrayOf(
    arrayOf<IntArray?>(intArrayOf(50,48,78,48), intArrayOf(50,49,78,49), intArrayOf(50,49,78,49), intArrayOf(50,49,78,49), intArrayOf(51,49,79,50), intArrayOf(53,48,81,50), intArrayOf(55,47,83,50), intArrayOf(55,47,83,50), intArrayOf(55,46,83,49), intArrayOf(53,46,81,48), intArrayOf(51,46,79,47), intArrayOf(50,47,78,47), intArrayOf(50,46,78,46), null, intArrayOf(50,47,78,47), intArrayOf(50,47,78,47)),
    arrayOf<IntArray?>(intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48)),
    arrayOf<IntArray?>(intArrayOf(50,48,78,48), intArrayOf(50,50,78,50), null, null, intArrayOf(50,46,78,46), intArrayOf(50,50,78,50), null, null, intArrayOf(50,46,78,46), intArrayOf(50,48,78,48)),
    arrayOf<IntArray?>(intArrayOf(44,50,72,46), intArrayOf(56,46,84,50), intArrayOf(45,49,73,46), intArrayOf(55,46,83,49), intArrayOf(46,49,74,46), intArrayOf(54,46,82,49), intArrayOf(48,48,76,47), intArrayOf(52,47,80,48), intArrayOf(49,48,77,47), intArrayOf(51,47,79,48), intArrayOf(50,48,78,48), intArrayOf(50,48,78,48)),
    arrayOf<IntArray?>(intArrayOf(50,48,78,48), intArrayOf(50,48,78,48), null, null, null, null, null, null, intArrayOf(50,48,78,48), intArrayOf(50,49,78,49), intArrayOf(50,49,78,49), intArrayOf(50,49,78,49)),
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null),
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null),
)

/**
 * Full-screen night visit (00:00-03:59, at most once per night; also reachable from Settings).
 * Hold a finger on the owl to make it look, tap it to ruffle its feathers, long-press to let it
 * sleep, drag the moon to change its phase, or say good night and watch it yawn and fly away.
 * The backdrop is fully opaque so nothing of the screen behind shows through.
 */
@Composable
fun NightOwlOverlay(onDismiss: () -> Unit, hapticsOn: Boolean = true) {
    val owl = ImageBitmap.imageResource(R.drawable.owl_sheet)
    val moon = ImageBitmap.imageResource(R.drawable.moon_sheet)
    val haptics = rememberHaptics(hapticsOn)
    var state by remember { mutableStateOf(Owl.FlyIn) }
    var plays by remember { mutableIntStateOf(0) }
    var leaving by remember { mutableStateOf(false) }
    var phase by remember { mutableFloatStateOf(4f) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val lift = remember { Animatable(1f) } // 1 = above the screen, 0 = on the branch

    val frame = remember(state, plays) { mutableIntStateOf(0) }
    LaunchedEffect(frame) {
        while (true) {
            delay(1000L / state.fps)
            if (frame.intValue < state.frames - 1) frame.intValue++
            else if (state.loops) frame.intValue = 0
            else break
        }
        when (state) {
            Owl.FlyIn -> {
                haptics.longPress()
                state = Owl.Hoot
            }
            Owl.Hoot, Owl.Ruffled -> state = Owl.Idle
            Owl.Yawn -> state = if (leaving) Owl.FlyAway else Owl.Idle
            Owl.FlyAway -> onDismiss()
            else -> {}
        }
    }
    LaunchedEffect(Unit) { lift.animateTo(0f, tween(850)) }
    LaunchedEffect(state) { if (state == Owl.FlyAway) lift.animateTo(1f, tween(700)) }
    BackHandler { onDismiss() }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF080614))
            .pointerInput(Unit) { detectTapGestures { } } // blocks touches to the screen behind
            .safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Canvas(
            Modifier.size(144.dp).pointerInput(Unit) {
                var last = 4
                detectDragGestures { change, amount ->
                    change.consume()
                    phase = (phase + amount.x / 40f).mod(8f)
                    if (phase.toInt() != last) {
                        last = phase.toInt()
                        haptics.tick()
                    }
                }
            }
        ) {
            val k = (size.minDimension / 48).toInt().coerceAtLeast(1)
            drawImage(
                moon, IntOffset(phase.toInt().coerceIn(0, 7) * 48, 0), IntSize(48, 48),
                IntOffset((size.width.toInt() - 48 * k) / 2, 0), IntSize(48 * k, 48 * k),
                filterQuality = FilterQuality.None
            )
        }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1.2f).pointerInput(Unit) {
                detectTapGestures(
                    onPress = { finger = it; tryAwaitRelease(); finger = null },
                    onTap = {
                        if (!leaving && lift.value < 0.05f) {
                            state = Owl.Ruffled
                            plays++
                            haptics.click()
                        }
                    },
                    onLongPress = {
                        if (!leaving && lift.value < 0.05f) {
                            state = Owl.Asleep
                            haptics.longPress()
                        }
                    }
                )
            }
        ) {
            val k = (size.minDimension / 128).toInt().coerceAtLeast(1)
            val left = (size.width.toInt() - 128 * k) / 2
            val top = (size.height.toInt() - 128 * k) / 2 - (lift.value * size.height * 2).toInt()
            val f = frame.intValue
            drawImage(
                owl, IntOffset(f * 128, state.row * 128), IntSize(128, 128),
                IntOffset(left, top), IntSize(128 * k, 128 * k), filterQuality = FilterQuality.None
            )
            OWL_EYES[state.row][f]?.let { e ->
                val p = finger
                val dx = if (p == null) 0 else ((p.x - size.width / 2) / (size.width / 6)).toInt().coerceIn(-3, 3)
                val dy = if (p == null) 0 else ((p.y - size.height / 2) / (size.height / 6)).toInt().coerceIn(-2, 2)
                val half = state == Owl.Yawn
                for (i in listOf(0, 2)) {
                    val x = e[i] + dx
                    val y = e[i + 1] + if (half) 4 else dy
                    val r = if (half) 3 else 6
                    drawRect(Color(0xFF0C0716), Offset((left + (x - r) * k).toFloat(), (top + (y - r + 2) * k).toFloat()), Size(2f * r * k, (2f * r - 4) * k))
                    drawRect(Color(0xFF0C0716), Offset((left + (x - r + 2) * k).toFloat(), (top + (y - r) * k).toFloat()), Size((2f * r - 4) * k, 2f * r * k))
                    if (!half) drawRect(Color.White, Offset((left + (x - 3) * k).toFloat(), (top + (y - 3) * k).toFloat()), Size(3f * k, 3f * k))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Still up?",
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp),
                color = CL.Moon,
            )
            Text(
                text = "Sleep is also a study strategy.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFC9BFEA),
            )
        }
        Button(enabled = !leaving, onClick = {
            leaving = true
            state = Owl.Yawn
            plays++
            haptics.click()
        }) { Text("Good night") }
    }
}
