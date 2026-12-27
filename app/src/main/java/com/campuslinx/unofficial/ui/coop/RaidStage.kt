package com.campuslinx.unofficial.ui.coop

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.ui.eclipse.EclipseSprite
import com.campuslinx.unofficial.ui.eclipse.EclipseState
import com.campuslinx.unofficial.ui.theme.CL
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One hit on the boss. id must be unique; member is 0..4 (also the colour). */
data class RaidHit(val id: String, val member: Int)

private const val W = 240
private const val H = 300
private val SPOTS = listOf(IntOffset(72, 204), IntOffset(0, 204), IntOffset(144, 204), IntOffset(36, 170), IntOffset(108, 170))
private val BACK_TO_FRONT = listOf(3, 4, 1, 2, 0)

private fun DrawScope.sprite(sheet: ImageBitmap, size: Int, col: Int, row: Int, x: Float, y: Float, k: Int, ox: Int, oy: Int) =
    drawImage(
        sheet, IntOffset(col * size, row * size), IntSize(size, size),
        IntOffset(ox + (x * k).toInt(), oy + (y * k).toInt()), IntSize(size * k, size * k),
        filterQuality = FilterQuality.None
    )

/**
 * members: party size (1..5). healthLeft: 0..1. hit: the next hit to play, one at a time.
 * focusMember / focusProgress: optional focus-timer ring drawn around that member's spot
 * (0..1 fills the ring; -1 hides it). Needs EclipseSprite.kt and eclipse_sheet.png.
 */
@Composable
fun RaidStage(
    members: Int,
    healthLeft: Float,
    hit: RaidHit?,
    onHitFinished: (String) -> Unit,
    modifier: Modifier = Modifier,
    focusMember: Int = -1,
    focusProgress: Float = 0f,
) {
    val party = ImageBitmap.imageResource(R.drawable.party_sheet)
    val fx = ImageBitmap.imageResource(R.drawable.fx_sheet)
    val view = LocalView.current
    val density = LocalDensity.current
    val finished by rememberUpdatedState(onHitFinished)
    var tick by remember { mutableIntStateOf(0) }
    var attacker by remember { mutableIntStateOf(-1) }
    var castFrame by remember { mutableIntStateOf(0) }
    var orbOn by remember { mutableStateOf(false) }
    val flight = remember { Animatable(0f) }
    var impact by remember { mutableIntStateOf(-1) }
    var cueId by remember { mutableIntStateOf(0) }
    var cheering by remember { mutableIntStateOf(-1) }
    var cheerFrame by remember { mutableIntStateOf(0) }
    var known by remember { mutableIntStateOf(members) }
    var portal by remember { mutableIntStateOf(-1) }
    var victory by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) { while (true) { delay(100); tick++ } }

    LaunchedEffect(hit?.id) {
        val h = hit ?: return@LaunchedEffect
        attacker = h.member.coerceIn(0, 4)
        impact = -1
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        for (f in 0..4) { castFrame = f; delay(70) }
        val rest = launch { for (f in 5..9) { castFrame = f; delay(70) }; attacker = -1 }
        orbOn = true
        flight.snapTo(0f)
        flight.animateTo(1f, tween(420))
        orbOn = false
        cueId++
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        )
        for (f in 0..9) { impact = f; delay(55) }
        impact = -1
        rest.join()
        finished(h.id)
    }
    LaunchedEffect(members) {
        if (members > known) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            for (f in 0..11) { portal = f; delay(60) }
            portal = -1
        }
        known = members
    }
    LaunchedEffect(healthLeft <= 0f) {
        if (healthLeft <= 0f) {
            repeat(3) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); delay(180) }
            repeat(3) { for (f in 0..11) { victory = f; delay(70) } }
            victory = -1
        }
    }
    LaunchedEffect(cheering) {
        if (cheering >= 0) {
            for (f in 0..11) { cheerFrame = f; delay(80) }
            cheering = -1
        }
    }

    BoxWithConstraints(modifier.aspectRatio(W.toFloat() / H)) {
        val k = minOf(constraints.maxWidth / W, constraints.maxHeight / H).coerceAtLeast(1)
        val ox = (constraints.maxWidth - W * k) / 2
        val oy = (constraints.maxHeight - H * k) / 2
        val bossSize = with(density) { (144 * k + 1).toDp() }

        EclipseSprite(
            mood = when {
                healthLeft <= 0f -> EclipseState.Defeated
                healthLeft > 0.5f -> EclipseState.Laugh
                else -> EclipseState.Idle
            },
            modifier = Modifier.offset { IntOffset(ox + 48 * k, oy) }.size(bossSize),
            cue = EclipseState.Hurt,
            cueId = cueId,
        )
        Canvas(Modifier.fillMaxSize()) {
            for (m in BACK_TO_FRONT) {
                if (m >= members) continue
                val (row, col) = when {
                    m == attacker -> 1 to castFrame
                    m == cheering || healthLeft <= 0f -> 2 to if (m == cheering) cheerFrame else (tick + m * 2) % 12
                    else -> 0 to (tick + m * 3) % 16
                }
                sprite(party, 96, col, m * 3 + row, SPOTS[m].x.toFloat(), SPOTS[m].y.toFloat(), k, ox, oy)
            }
            if (portal >= 0) {
                val s = SPOTS[(members - 1).coerceIn(0, 4)]
                sprite(fx, 64, portal, 2, s.x + 8f, s.y + 34f, k, ox, oy)
            }
            if (orbOn) {
                val s = SPOTS[hit?.member?.coerceIn(0, 4) ?: 0]
                val t = flight.value
                val sx = s.x + 73f
                val sy = s.y + 40f
                val x = (1 - t) * (1 - t) * sx + 2 * (1 - t) * t * (sx - 20) + t * t * 120
                val y = (1 - t) * (1 - t) * sy + 2 * (1 - t) * t * 70 + t * t * 76
                sprite(fx, 64, tick % 8, 0, x - 32, y - 32, k, ox, oy)
            }
            if (impact >= 0) sprite(fx, 64, impact, 1, 88f, 44f, k, ox, oy)
            if (victory >= 0) sprite(fx, 64, victory, 3, 88f, 44f, k, ox, oy)
            // Focus timer ring around one member's spot (drawn over the sprites, under the boss).
            if (focusMember in 0 until members) {
                val s = SPOTS[focusMember]
                val cx = (s.x + 48f) * k + ox
                val cy = (s.y + 56f) * k + oy
                val r = 44f * k
                drawArc(
                    color = CL.Track,
                    startAngle = -90f, sweepAngle = 360f, useCenter = false,
                    topLeft = Offset(cx - r, cy - r), size = Size(r * 2, r * 2),
                    style = Stroke(3.5f * k, cap = StrokeCap.Round),
                )
                if (focusProgress > 0f) {
                    drawArc(
                        color = CL.Corona,
                        startAngle = -90f, sweepAngle = 360f * focusProgress.coerceIn(0f, 1f), useCenter = false,
                        topLeft = Offset(cx - r, cy - r), size = Size(r * 2, r * 2),
                        style = Stroke(3.5f * k, cap = StrokeCap.Round),
                    )
                }
            }
        }
        // Tap a party member to make them cheer. Covers only the party area, so the boss stays touchable.
        Box(
            Modifier.offset { IntOffset(ox, oy + 180 * k) }
                .size(with(density) { (W * k).toDp() }, with(density) { (120 * k).toDp() })
                .pointerInput(members, k) {
                    detectTapGestures { p ->
                        val x = p.x / k
                        val y = p.y / k + 180
                        val m = BACK_TO_FRONT.reversed().firstOrNull {
                            it < members && x >= SPOTS[it].x + 18 && x <= SPOTS[it].x + 66 &&
                                y >= SPOTS[it].y + 14 && y <= SPOTS[it].y + 92
                        }
                        if (m != null) {
                            cheerFrame = 0
                            cheering = m
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        }
                    }
                }
        )
    }
}
