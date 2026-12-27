package com.campuslinx.unofficial.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.ui.theme.CL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The chariot wheel: an outer rim, a fine inner ring, a hub and [spokeCount] spokes with
 * carved beads. [progress] (0..1) lights the spokes in order (used for exam progress later).
 */
@Composable
fun KonarkWheel(
    modifier: Modifier = Modifier,
    color: Color = CL.Corona,
    rotationDegrees: Float = 0f,
    progress: Float = 1f,
    spokeCount: Int = 8,
    stroke: Dp = 2.4.dp,
) {
    Canvas(modifier) {
        drawKonarkWheel(
            center = Offset(size.width / 2f, size.height / 2f),
            radius = size.minDimension / 2f,
            color = color,
            rotationDegrees = rotationDegrees,
            progress = progress,
            spokeCount = spokeCount,
            strokePx = stroke.toPx(),
        )
    }
}

internal fun DrawScope.drawKonarkWheel(
    center: Offset,
    radius: Float,
    color: Color,
    rotationDegrees: Float,
    progress: Float,
    spokeCount: Int,
    strokePx: Float,
) {
    if (radius <= 1f) return
    val outer = radius - strokePx
    val innerRing = outer * 0.80f
    val hub = outer * 0.24f
    rotate(rotationDegrees, pivot = center) {
        // Outer rim (thick) and inner carved ring (fine).
        drawCircle(color = color, radius = outer, center = center, style = Stroke(strokePx))
        drawCircle(
            color = color.copy(alpha = color.alpha * 0.6f),
            radius = innerRing,
            center = center,
            style = Stroke(strokePx * 0.45f),
        )
        // Spokes from the hub to the inner ring.
        val lit = spokeCount * progress.coerceIn(0f, 1f)
        for (i in 0 until spokeCount) {
            val amount = (lit - i).coerceIn(0f, 1f)
            if (amount <= 0f) continue
            val angle = (-90.0 + i * 360.0 / spokeCount) * PI / 180.0
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            val startR = hub + strokePx * 0.4f
            val endR = innerRing - strokePx * 0.4f
            val start = Offset(center.x + dx * startR, center.y + dy * startR)
            val end = Offset(center.x + dx * (startR + (endR - startR) * amount), center.y + dy * (startR + (endR - startR) * amount))
            drawLine(
                color = color,
                start = start,
                end = end,
                strokeWidth = strokePx * 0.85f,
                cap = StrokeCap.Round,
            )
            if (amount >= 1f) {
                // Small carved beads where each spoke meets the rings.
                drawCircle(color = color, radius = strokePx * 0.9f, center = Offset(center.x + dx * innerRing, center.y + dy * innerRing))
                drawCircle(color = color, radius = strokePx * 0.7f, center = Offset(center.x + dx * outer, center.y + dy * outer))
            }
        }
        // Hub: ring + centre stud.
        drawCircle(color = color, radius = hub, center = center, style = Stroke(strokePx * 1.25f))
        drawCircle(color = color, radius = strokePx * 1.0f, center = center)
    }
}

/** One star of the night sky. */
private class Star(
    val x: Float,
    val y: Float,
    val depth: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val twinkleSpeed: Float,
    val phase: Float,
    val kind: Int, // 0 = moon white, 1 = corona, 2 = aurora/flare mood colour
    val drift: Float,
)

private val STARS: List<Star> = (0 until 84).map { i ->
    val rnd = Random(i * 7919 + 31)
    Star(
        x = rnd.nextFloat(),
        y = rnd.nextFloat(),
        depth = 0.25f + rnd.nextFloat() * 0.75f,
        radiusDp = 0.7f + rnd.nextFloat() * 1.5f,
        baseAlpha = 0.22f + rnd.nextFloat() * 0.55f,
        twinkleSpeed = 0.6f + rnd.nextFloat() * 2.2f,
        phase = rnd.nextFloat() * 6.283f,
        kind = when {
            i % 11 == 0 -> 2
            i % 4 == 0 -> 1
            else -> 0
        },
        drift = 0.003f + rnd.nextFloat() * 0.008f,
    )
}

/**
 * Night-sky background: a starfield that drifts slowly and shifts with the phone's tilt
 * (accelerometer parallax), plus ONE clearly drawn chariot wheel turning in the lower
 * right. In the Sunlit mood the mood-coloured stars warm to aurora/gold; in Eclipse they
 * glow flare/orange. Motion and the sensor stop whenever [active] is false (app in the
 * background or system animations off), and the tilt listener is removed on dispose.
 */
@Composable
fun AmbientBackground(
    active: Boolean,
    modifier: Modifier = Modifier,
    sunlit: Boolean = false,
) {
    val context = LocalContext.current
    var time by remember { mutableFloatStateOf(0f) }
    var tiltX by remember { mutableFloatStateOf(0f) }
    var tiltY by remember { mutableFloatStateOf(0f) }

    // Smooth mood blend: 0 = Eclipse, 1 = Sunlit.
    var mood by remember { mutableFloatStateOf(if (sunlit) 1f else 0f) }
    LaunchedEffect(sunlit) {
        val target = if (sunlit) 1f else 0f
        while (mood != target) {
            val d = target - mood
            mood += d.coerceIn(-0.06f, 0.06f)
        }
    }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now
            time += dt
        }
    }

    // Tilt (accelerometer) runs only while the app is active; unregisters in onDispose.
    DisposableEffect(active, context) {
        if (!active) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val g = 9.81f
                val ax = (event.values[0] / g).coerceIn(-1f, 1f)
                val ay = ((event.values[1] - g) / g).coerceIn(-1f, 1f)
                // Low-pass filter so the sky glides instead of jittering.
                tiltX += (ax - tiltX) * 0.08f
                tiltY += (ay - tiltY) * 0.08f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (accel != null) sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(listener) }
    }

    val eclipseMoodColor = CL.Flare
    val sunlitMoodColor = CL.Aurora
    val eclipseWheel = CL.Corona
    val sunlitWheel = CL.Corona

    Canvas(modifier.fillMaxSize()) {
        val t = time
        val w = size.width
        val h = size.height
        val moodColor = lerp(eclipseMoodColor, sunlitMoodColor, mood)
        val transitX = tiltX * 30.dp.toPx()
        val transitY = tiltY * 20.dp.toPx()

        // ---- Starfield ----
        for (s in STARS) {
            val depth = s.depth
            // Slow downward drift, wrapped; parallax from tilt scales with depth.
            val yFrac = (((s.y + t * s.drift * (0.4f + depth)) % 1f) + 1f) % 1f
            val x = w * s.x + transitX * depth
            val y = h * yFrac + transitY * depth
            val twinkle = 0.62f + 0.38f * sin(t * s.twinkleSpeed + s.phase)
            val alpha = (s.baseAlpha * twinkle * (0.55f + 0.45f * depth)).coerceIn(0f, 1f)
            val col = when (s.kind) {
                0 -> CL.Moon
                1 -> CL.Corona
                else -> moodColor
            }
            drawCircle(
                color = col.copy(alpha = alpha),
                radius = s.radiusDp.dp.toPx() * (0.7f + 0.5f * depth),
                center = Offset(x, y),
            )
            // A soft cross glint on the brightest, nearest few stars.
            if (s.kind == 1 && depth > 0.8f) {
                val r = s.radiusDp.dp.toPx() * 2.4f
                drawLine(col.copy(alpha = alpha * 0.45f), Offset(x - r, y), Offset(x + r, y), strokeWidth = 1f)
                drawLine(col.copy(alpha = alpha * 0.45f), Offset(x, y - r), Offset(x, y + r), strokeWidth = 1f)
            }
        }

        // ---- One clearly drawn chariot wheel, lower right ----
        val wheelR = w * 0.30f
        val wheelCenter = Offset(w * 0.97f, h * 0.80f)
        // Soft corona glow disc behind the wheel so it reads as "drawn", not stray lines.
        drawCircle(
            color = lerp(CL.Corona, CL.Corona, mood).copy(alpha = 0.05f + 0.03f * mood),
            radius = wheelR * 1.12f,
            center = wheelCenter,
        )
        drawKonarkWheel(
            center = wheelCenter,
            radius = wheelR,
            color = lerp(eclipseWheel, sunlitWheel, mood).copy(alpha = 0.20f + 0.06f * mood),
            rotationDegrees = t * 6f, // one turn every 60 seconds, like a rolling chariot wheel
            progress = 1f,
            spokeCount = 8,
            strokePx = 3.2.dp.toPx(),
        )
    }
}
