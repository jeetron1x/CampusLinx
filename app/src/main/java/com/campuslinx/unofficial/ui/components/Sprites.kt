package com.campuslinx.unofficial.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Original pixel art, defined entirely in code as 32 x 32 grids (no image files, no
 * outside artwork). 0 = transparent, any other value indexes the sprite's palette.
 */
class PixelSprite(val frames: List<Array<IntArray>>, val palette: List<Color>) {
    val frameCount: Int get() = frames.size
    val gridSize: Int get() = 32
}

/** Tiny helper to paint one 32 x 32 frame cell by cell. */
private class Grid {
    val g: Array<IntArray> = Array(32) { IntArray(32) }

    fun px(x: Int, y: Int, c: Int) {
        if (x in 0..31 && y in 0..31) g[y][x] = c
    }

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        for (y in y0..y1) for (x in x0..x1) px(x, y, c)
    }

    fun disc(cx: Float, cy: Float, r: Float, c: Int) {
        for (y in 0..31) for (x in 0..31) {
            val dx = x - cx
            val dy = y - cy
            if (dx * dx + dy * dy <= r * r) px(x, y, c)
        }
    }
}

object Sprites {

    // ------------------------------------------------------------------ The Eclipse
    const val ECLIPSE_FRAMES = 8
    const val HORSE_FRAMES = 6
    const val LAMP_FRAMES = 6

    /**
     * The Eclipse: a black disc, a ragged ember corona and two slit eyes.
     * 8-frame idle loop: the corona's flame tongues crawl around the rim; one frame blinks.
     */
    val eclipse: PixelSprite by lazy { buildEclipse() }

    /** Seven chariot horses in seven palettes (the sun's chariot team). 6-frame gallop loop. */
    val horses: List<PixelSprite> by lazy {
        listOf(
            // body, shade, mane/tail, eye
            intArrayOf(0xFFC97A4A.toInt(), 0xFF8E4E2C.toInt(), 0xFFFFB627.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFFF6F1FF.toInt(), 0xFFB9B0E0.toInt(), 0xFF7A66E8.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFFFFB627.toInt(), 0xFFD98E12.toInt(), 0xFFFF5D3A.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFFFF5D3A.toInt(), 0xFFB23A20.toInt(), 0xFFFFB627.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFF3EE6C1.toInt(), 0xFF1FAE90.toInt(), 0xFF1C1440.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFF8A76F0.toInt(), 0xFF5A48B8.toInt(), 0xFFF6F1FF.toInt(), 0xFF120C2B.toInt()),
            intArrayOf(0xFFBFD6FF.toInt(), 0xFF7E9AD6.toInt(), 0xFF3EE6C1.toInt(), 0xFF120C2B.toInt()),
        ).mapIndexed { index, colors -> buildHorse(index, colors) }
    }

    /** The small lamp-bearer guide. 6-frame loop: robe bobs, the lamp flame flickers. */
    val lampBearer: PixelSprite by lazy { buildLampBearer() }

    private fun buildEclipse(): PixelSprite {
        val palette = listOf(
            Color.Transparent,
            Color(0xFF07041A), // 1 black disc
            Color(0xFFB8341C), // 2 ember fringe
            Color(0xFFFF5D3A), // 3 flare
            Color(0xFFFFB627), // 4 corona
            Color(0xFFF6F1FF), // 5 moon (eyes)
        )
        val frames = (0 until ECLIPSE_FRAMES).map { f ->
            val gr = Grid()
            val t = f / ECLIPSE_FRAMES.toFloat() * 6.2831855f
            for (y in 0 until 32) for (x in 0 until 32) {
                val dx = x - 15.5f
                val dy = y - 15.5f
                val r = sqrt(dx * dx + dy * dy)
                if (r < 0.5f) continue
                val ang = atan2(dy, dx)
                // Ragged ember corona: flame tongues that crawl around the rim.
                val tongue = 0.55f * sin(ang * 7f + t) + 0.35f * sin(ang * 11f - 2f * t) + 0.25f * sin(ang * 15f + 3f * t)
                val outer = 11.7f + 2.0f * tongue
                if (r > 9.0f && r <= outer) {
                    val c = when {
                        r <= 10.1f + 0.8f * tongue -> 4
                        r <= outer - 1.1f -> 3
                        else -> 2
                    }
                    gr.px(x, y, c)
                }
            }
            // Black disc over the inner corona.
            gr.disc(15.5f, 15.5f, 8.9f, 1)
            // Two slit eyes (one frame is a half blink).
            if (f == 6) {
                gr.px(13, 15, 5); gr.px(13, 16, 4)
                gr.px(18, 15, 5); gr.px(18, 16, 4)
            } else {
                for (y in 14..16) {
                    gr.px(13, y, 5)
                    gr.px(18, y, 5)
                }
                gr.px(13, 15, 4)
                gr.px(18, 15, 4)
            }
            gr.g
        }
        return PixelSprite(frames, palette)
    }

    private fun buildHorse(variant: Int, colors: IntArray): PixelSprite {
        val palette = listOf(
            Color.Transparent,
            Color(colors[0]), // 1 body
            Color(colors[1]), // 2 shade / legs / hooves
            Color(colors[2]), // 3 mane and tail
            Color(colors[3]), // 4 eye
        )
        val frames = (0 until HORSE_FRAMES).map { f ->
            val gr = Grid()
            val ph = f / HORSE_FRAMES.toFloat() * 6.2831855f
            val lean = if (variant % 2 == 0) 0 else -1

            // Four legs swing with the gallop phase: two hind (left) and two fore (right).
            val hips = arrayOf(
                intArrayOf(9, lean),
                intArrayOf(11, -lean),
                intArrayOf(19, lean),
                intArrayOf(21, -lean),
            )
            hips.forEachIndexed { index, (hipX, lag) ->
                val off = if (index >= 2) PI.toFloat() else 0f
                val swing = sin(ph + off + lag * 0.45f)
                for (i in 0..8) {
                    val y = 19 + i
                    val x = hipX + (swing * i * 0.55f).roundToInt()
                    gr.px(x, y, 2)
                }
            }

            // Body (barrel + chest + belly shade).
            gr.rect(8, 13, 19, 18, 1)
            gr.rect(9, 19, 18, 19, 2)
            gr.rect(7, 14, 8, 18, 1)
            gr.rect(19, 12, 21, 18, 1)

            // Neck (thick diagonal) and head.
            for (i in 0..5) gr.rect(20 + i, 13 - i, 22 + i, 16 - i, 1)
            gr.rect(25, 8, 29, 11, 1)
            gr.rect(29, 9, 30, 11, 1) // muzzle
            gr.px(26, 6, 1); gr.px(29, 6, 1) // ears
            gr.px(28, 9, 4) // eye

            // Mane along the top edge of the neck.
            for (i in 0..5) gr.px(20 + i, 12 - i, 3)
            for (i in 1..5) gr.px(21 + i, 11 - i, 3)

            // Tail streams behind and waves with the phase.
            for (i in 0..6) {
                val tx = 6 - i + (sin(ph + i * 0.6f) * 1.6f).roundToInt()
                val ty = 12 - (i * 0.7f).roundToInt() + (cos(ph + i * 0.5f) * 1.2f).roundToInt()
                gr.px(tx, ty, 3)
                gr.px(tx, ty + 1, 3)
            }
            gr.g
        }
        return PixelSprite(frames, palette)
    }

    private fun buildLampBearer(): PixelSprite {
        val palette = listOf(
            Color.Transparent,
            Color(0xFF352872), // 1 robe
            Color(0xFFF6F1FF), // 2 arm / hand (moon)
            Color(0xFF120C2B), // 3 face shadow
            Color(0xFF3EE6C1), // 4 aurora eyes
            Color(0xFFFFB627), // 5 lamp flame (corona)
            Color(0x66FF5D3A), // 6 flare halo (soft)
            Color(0xFFFF5D3A), // 7 lantern frame (flare)
            Color(0xFF5A48B8), // 8 robe light patch / hood rim
        )
        val frames = (0 until LAMP_FRAMES).map { f ->
            val gr = Grid()
            val b = when (f) { 1, 2 -> -1; 4, 5 -> 1; else -> 0 }

            // Cloak: tapering triangle from shoulders to hem.
            for (y in 15..28) {
                val half = 3 + ((y - 15) * 0.35f).roundToInt()
                gr.rect(15 - half, y + b, 15 + half, y + b, 1)
            }
            gr.rect(11, 28 + b, 19, 28 + b, 8)

            // Hood.
            gr.rect(11, 9 + b, 19, 15 + b, 1)
            gr.rect(12, 8 + b, 18, 8 + b, 8)
            gr.px(11, 10 + b, 0); gr.px(19, 10 + b, 0)

            // Face opening with two glowing eyes.
            gr.rect(13, 11 + b, 17, 14 + b, 3)
            gr.px(14, 12 + b, 4); gr.px(16, 12 + b, 4)

            // Lamp position flickers a little; the halo pulses with it.
            val fy = 11 + b + (if (f % 2 == 0) 0 else 1)
            val haloR = 3.4f + (if (f % 3 == 0) 0.5f else 0f)
            for (y in 5..17) for (x in 21..30) {
                val dx = x - 25.5f
                val dy = (y - fy).toFloat()
                if (dx * dx + dy * dy <= haloR * haloR) gr.px(x, y, 6)
            }

            // Lantern: flare frame, corona glass, flame tip.
            gr.rect(24, fy - 2, 27, fy + 2, 7)
            gr.rect(25, fy - 1, 26, fy + 1, 5)
            gr.px(25 + (f % 2), fy - 3, 5)

            // Raised arm (drawn over the halo so the hand stays readable).
            for (i in 0..5) gr.px(19 + i, 17 - i + b, 2)
            gr.px(24, 11 + b, 2)

            gr.g
        }
        return PixelSprite(frames, palette)
    }
}

/**
 * Draws one frame of [sprite] with its top-left corner at ([left], [top]) inside a draw
 * scope whose coordinate space is already in pixels. Each sprite pixel is [pixel] wide.
 */
fun DrawScope.drawPixelSprite(
    sprite: PixelSprite,
    frame: Int,
    left: Float,
    top: Float,
    pixel: Float,
    alpha: Float = 1f,
) {
    val grid = sprite.frames[frame.mod(sprite.frames.size)]
    val n = sprite.gridSize
    // Grow by a hair so neighbouring pixels never show seams after scaling.
    val step = pixel + 0.35f
    for (y in 0 until n) {
        val row = grid[y]
        for (x in 0 until n) {
            val c = row[x]
            if (c != 0) {
                val color = sprite.palette[c]
                drawRect(
                    color = if (alpha >= 1f) color else color.copy(alpha = color.alpha * alpha),
                    topLeft = Offset(left + x * pixel, top + y * pixel),
                    size = Size(step, step),
                )
            }
        }
    }
}

/**
 * Shows a looping pixel sprite. With [animated] false (system animations off) it stays on
 * frame 0, so nothing moves.
 */
@Composable
fun PixelSpriteView(
    sprite: PixelSprite,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    frameMs: Long = 110L,
    frameOverride: Int? = null,
    alpha: Float = 1f,
) {
    var frame by remember(sprite) { mutableIntStateOf(0) }
    LaunchedEffect(sprite, animated, frameMs) {
        if (!animated) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (now - last >= frameMs * 1_000_000L) {
                frame = (frame + 1) % sprite.frameCount
                last = now
            }
        }
    }
    val shown = frameOverride ?: if (animated) frame else 0
    Canvas(modifier) {
        drawPixelSprite(
            sprite = sprite,
            frame = shown,
            left = 0f,
            top = 0f,
            pixel = size.minDimension / sprite.gridSize,
            alpha = alpha,
        )
    }
}
