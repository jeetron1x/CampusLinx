package com.campuslinx.unofficial.adventure

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal val colors = listOf(Color(0xffffba4c), Color(0xff47e9c5), Color(0xffff8664))
internal val names = listOf(
    listOf("Pip", "Emberfox", "Solar fox"),
    listOf("Dew", "Reedwing", "Tide owl"),
    listOf("Fig", "Bloomkin", "Grove keeper")
)

private val skies = listOf(0xff6e4834, 0xff2a5c6c, 0xff216663, 0xff1e554a, 0xff215866, 0xff814323)
private val ink = Color(0xff101f21)
private val stone = Color(0xff314642)
private val cream = Color(0xffffedbb)

@Composable
internal fun Island(j: Journal, region: Int, motion: Boolean) {
    val rise = if (motion) {
        val loop = rememberInfiniteTransition(label = "Companion")
        loop.animateFloat(0f, 3f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "Float").value
    } else 0f
    val accent = colors[j.dye]
    val name = names[j.species][j.stage]
    Canvas(Modifier.fillMaxWidth().aspectRatio(2.12f).clip(RoundedCornerShape(21.dp))
        .semantics { contentDescription = "$name on the floating island of ${realms[region].title}" }) {
        drawRect(Brush.verticalGradient(listOf(ink, Color(skies[region]), accent.copy(alpha = .6f))))
        scale(size.width / 212f, size.height / 100f, Offset.Zero) {
            repeat(46) { i ->
                val x = (i * 73 % 212).toFloat()
                val y = (i * 31 % 53).toFloat()
                block(x,y,1f,1f,cream.copy(alpha = if (i%3 == 0) .95f else .45f))
                if (i%9 == 0) star(x,y,cream)
            }
            val sun = Offset(155f,32f)
            drawCircle(Brush.radialGradient(listOf(accent, Color.Transparent), sun, 36f),36f,sun)
            drawCircle(cream, 15f, sun)
            drawCircle(ink, 14.3f, sun + Offset(-1.5f, -1f))
            repeat(24) { i ->
                val y = 47f + (i * 17 % 16)
                block(i*9f,y,10f,65f,stone.copy(alpha=.64f))
            }
            for (x in listOf(16f, 38f, 170f, 190f)) {
                val top = 39f + (x.toInt()*region % 17)
                block(x,top,9f,48f,ink)
                repeat(4) { k -> block(x+3-k*2,top-9+k*2,3f+4*k,2f,ink) }
                repeat(3) { k -> block(x+3,top+3+k*6,2f,3f,accent) }
            }
            block(0f,76f,212f,24f,ink)
            repeat(16) { i ->
                block((i*47%207).toFloat(),79f+i%7*3,5f+i%4,1f,accent.copy(alpha=.38f))
            }
            // Floating basalt columns, grass and trail lights.
            repeat(15) { i ->
                val x = 53f + 7*i
                val depth = 22f - kotlin.math.abs(7-i)*2 + (i*5 % 4)
                block(x,70f,7f,depth+2,ink)
                block(x+1,71f,6f,depth,if (i%2==0) stone else Color(0xff42564b))
                block(x,68f,7f,4f,accent)
                block(x,68f,7f,1f,cream)
                if (i % 4 == 0) block(x+1,72f,2f,5f,accent)
            }
            for (x in listOf(63f,146f)) {
                block(x,51f,2f,17f,ink)
                block(x-3,49f,8f,10f,ink)
                block(x-2,51f,6f,6f,accent)
                block(x,52f,2f,4f,cream)
            }
            translate(83f, 20f - rise.roundToInt()) { pet(j.species,j.stage,accent) }
        }
    }
}

private fun DrawScope.block(x: Float,y: Float,w: Float,h: Float,c: Color) =
    drawRect(c, Offset(x,y), Size(w,h))

private fun DrawScope.star(x: Float, y: Float, c: Color) {
    block(x-2,y,5f,1f,c)
    block(x,y-2,1f,5f,c)
}

private fun DrawScope.pet(kind: Int, stage: Int, c: Color) {
    val shade = Color(0xffb15961)
    for (side in 0..1) {
        scale(if (side == 0) 1f else -1f, 1f, Offset(23f,23f)) {
            if (stage >= 1) {
                repeat(4) { i ->
                    block(-4f+i*3,20f+i*4,14f,7f,ink)
                    block(-2f+i*3,22f+i*4,11f,3f,if (stage == 2) cream else c)
                }
            }
            when (kind) {
                0 -> repeat(5) { i ->
                    block(7f,5f+i*3,4f+i*3,4f,ink)
                    block(9f,8f+i*3,1f+i*2,3f,c)
                }
                1 -> repeat(4) { i -> block(2f+i*2,8f+i*3,10f,4f,c) }
                else -> {
                    block(17f,6f,3f,10f,ink)
                    block(9f,5f,9f,6f,c)
                    block(7f,3f,7f,4f,cream)
                }
            }
        }
    }
    block(11f,29f,24f,16f,ink)
    block(13f,30f,20f,12f,c)
    block(17f,32f,12f,10f,cream)
    for (x in listOf(11f,27f)) block(x,42f,8f,3f,shade)
    block(9f,13f,28f,21f,ink)
    block(6f,17f,34f,14f,ink)
    block(11f,15f,24f,17f,c)
    block(8f,18f,30f,11f,c)
    for (x in listOf(12f,26f)) {
        block(x,20f,8f,9f,cream)
        block(x+2,21f,4f,6f,ink)
        block(x+2,21f,2f,2f,Color.White)
        block(x-1,28f,4f,2f,shade)
    }
    block(21f,26f,4f,2f,ink)
    block(22f,28f,2f,2f,ink)
    if (stage >= 1) {
        block(11f,33f,24f,3f,shade)
        star(22f,35f,cream)
    }
    if (stage == 2) {
        block(15f,8f,16f,5f,cream)
        for (x in listOf(15f,21f,27f)) block(x,4f,4f,5f,cream)
        star(23f,9f,shade)
    }
}
