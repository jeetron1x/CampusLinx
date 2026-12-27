package com.campuslinx.unofficial.ui.retro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campuslinx.unofficial.R

/**
 * 8-bit retro pieces for the Eclipse lab: pixel font (Press Start 2P, SIL OFL 1.1), stepped
 * pixel boxes and chunky arcade buttons styled after the reference button sheet
 * (bright pill fill, thick ink outline, hard bottom shadow, white pixel caps).
 */
object Retro {
    val Ink = Color(0xFF130E2C)
    val Night = Color(0xFF181240)
    val NightDeep = Color(0xFF0E0A26)
    val Panel = Color(0xFF241C5C)
    val PanelLight = Color(0xFF342A82)
    val PanelLine = Color(0xFF4D41A8)
    val White = Color(0xFFFDFBFF)
    val Muted = Color(0xFFA6A0E4)

    // Flat arcade button fills, taken from the second reference sheet (game-over yellow,
    // pause blue, menu green, level-up red, plus pink/purple accents).
    val Blue = Color(0xFF4FA8EA); val BlueLo = Color(0xFF2E7FC4)
    val Pink = Color(0xFFFF6FB5); val PinkLo = Color(0xFFD0438C)
    val Purple = Color(0xFFB07CFF); val PurpleLo = Color(0xFF7644DE)
    val Yellow = Color(0xFFFFD23F); val YellowLo = Color(0xFFD9A21F)
    val Green = Color(0xFF58C25A); val GreenLo = Color(0xFF2F9440)
    val Teal = Color(0xFF4FD6C0); val TealLo = Color(0xFF1FA48C)
    val Red = Color(0xFFE8473F); val RedLo = Color(0xFFB62D2B)
    val Lavender = Color(0xFF8F9BFF); val LavenderLo = Color(0xFF5660D4)
    val Orange = Color(0xFFFF9A3D); val OrangeLo = Color(0xFFD0652A)
}

/** Mixes two colours (t = 0 -> a, t = 1 -> b). */
private fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)

val PixelFont: FontFamily = FontFamily(Font(R.font.press_start_2p, FontWeight.Normal))

/** Pixel text style: Press Start 2P, optional hard offset shadow (no blur). */
@Composable
fun pixelStyle(
    size: TextUnit,
    color: Color = Retro.White,
    lineHeight: TextUnit = TextUnit.Unspecified,
    shadow: Boolean = false,
    align: TextAlign = TextAlign.Start,
): TextStyle = TextStyle(
    fontFamily = PixelFont,
    fontWeight = FontWeight.Normal,
    fontSize = size,
    lineHeight = lineHeight,
    letterSpacing = 0.5.sp,
    color = color,
    textAlign = align,
    shadow = if (shadow) Shadow(color = Retro.Ink.copy(alpha = 0.85f), offset = Offset(2f, 2f), blurRadius = 0f) else null,
)

/** Fills a rectangle with its four corner "pixels" (cut x cut) removed - the classic 8-bit box. */
fun DrawScope_pixelRect(scope: androidx.compose.ui.graphics.drawscope.DrawScope, color: Color, x: Float, y: Float, w: Float, h: Float, cut: Float) {
    if (w <= 0f || h <= 0f) return
    val c = cut.coerceAtMost(w / 2f).coerceAtMost(h / 2f).coerceAtLeast(0f)
    with(scope) {
        drawRect(color, Offset(x + c, y), Size(w - 2 * c, h))
        if (h - 2 * c > 0f) {
            drawRect(color, Offset(x, y + c), Size(c, h - 2 * c))
            drawRect(color, Offset(x + w - c, y + c), Size(c, h - 2 * c))
        }
    }
}

/** 8-bit panel: optional hard shadow, chunky outline and stepped corners. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.pixelPanel(
    fill: Color, x: Float, y: Float, w: Float, h: Float, cut: Float, border: Float,
    borderColor: Color = Retro.Ink, shadow: Float = 0f, shadowColor: Color = Retro.Ink,
) {
    val ph = h - shadow
    if (shadow > 0f) DrawScope_pixelRect(this, shadowColor, x, y + shadow, w, ph, cut)
    DrawScope_pixelRect(this, borderColor, x, y, w, ph, cut)
    DrawScope_pixelRect(this, fill, x + border, y + border, w - 2 * border, ph - 2 * border, (cut - border).coerceAtLeast(0f))
}

/** Modifier: draws a pixel panel behind the content (reserves the shadow inside the bounds). */
fun Modifier.pixelPanel(
    fill: Color,
    cut: Dp = 8.dp,
    border: Dp = 2.dp,
    borderColor: Color = Retro.Ink,
    shadow: Dp = 4.dp,
    shadowColor: Color = Retro.Ink,
): Modifier = drawBehind {
    this.pixelPanel(fill, 0f, 0f, size.width, size.height, cut.toPx(), border.toPx(), borderColor, shadow.toPx(), shadowColor)
}

/**
 * Flat arcade button after the second reference sheet: solid bright fill, thin ink border,
 * small corner radius, inner top highlight + bottom shade line, black pixel caps text.
 * Selected = full-bright fill inside a white ring; unselected = slightly toned-down fill.
 */
@Composable
fun PixelButton(
    text: String,
    color: Color,
    shade: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    fontSize: TextUnit = 8.sp,
    textColor: Color = Retro.Ink,
) {
    val fill = when {
        !enabled -> Retro.PanelLight
        selected -> color
        else -> mix(color, shade, 0.22f)
    }
    Box(
        modifier = modifier
            .drawBehind {
                val w = size.width
                val h = size.height
                val ring = 1.6.dp.toPx()
                val b = 2.dp.toPx()
                if (selected && enabled) {
                    // white selection ring, then the ink border, then the bright fill
                    drawRoundRect(Retro.White, Offset.Zero, Size(w, h), CornerRadius(6.dp.toPx()))
                    drawRoundRect(Retro.Ink, Offset(ring, ring), Size(w - 2 * ring, h - 2 * ring), CornerRadius(4.6.dp.toPx()))
                    drawRoundRect(fill, Offset(ring + b, ring + b), Size(w - 2 * (ring + b), h - 2 * (ring + b)), CornerRadius(3.dp.toPx()))
                    drawRect(Retro.White.copy(alpha = 0.45f), Offset(ring + b + 4.dp.toPx(), ring + b + 2.dp.toPx()), Size((w - 2 * (ring + b) - 8.dp.toPx()).coerceAtLeast(4f), 1.6.dp.toPx()))
                } else {
                    drawRoundRect(Retro.Ink, Offset.Zero, Size(w, h), CornerRadius(5.dp.toPx()))
                    drawRoundRect(fill, Offset(b, b), Size(w - 2 * b, h - 2 * b), CornerRadius(3.4.dp.toPx()))
                    val a = if (enabled) 0.42f else 0.12f
                    drawRect(Retro.White.copy(alpha = a), Offset(b + 4.dp.toPx(), b + 2.dp.toPx()), Size((w - 2 * b - 8.dp.toPx()).coerceAtLeast(4f), 1.6.dp.toPx()))
                    drawRect(shade.copy(alpha = if (enabled) 0.55f else 0.15f), Offset(b + 4.dp.toPx(), h - b - 4.dp.toPx()), Size((w - 2 * b - 8.dp.toPx()).coerceAtLeast(4f), 1.8.dp.toPx()))
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            text = text.uppercase(),
            style = pixelStyle(fontSize, if (enabled) textColor else Retro.Muted.copy(alpha = 0.7f)),
            maxLines = 1,
        )
    }
}

/** Small square flat arcade button (Back, steppers). Same style as [PixelButton]. */
@Composable
fun PixelIconButton(
    label: String,
    color: Color,
    shade: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textColor: Color = Retro.Ink,
    fontSize: TextUnit = 12.sp,
) {
    val fill = if (enabled) color else Retro.PanelLight
    Box(
        modifier = modifier
            .drawBehind {
                val w = size.width
                val h = size.height
                val b = 2.dp.toPx()
                drawRoundRect(Retro.Ink, Offset.Zero, Size(w, h), CornerRadius(5.dp.toPx()))
                drawRoundRect(fill, Offset(b, b), Size(w - 2 * b, h - 2 * b), CornerRadius(3.4.dp.toPx()))
                drawRect(Retro.White.copy(alpha = if (enabled) 0.42f else 0.12f), Offset(b + 4.dp.toPx(), b + 2.dp.toPx()), Size((w - 2 * b - 8.dp.toPx()).coerceAtLeast(4f), 1.6.dp.toPx()))
                drawRect(shade.copy(alpha = if (enabled) 0.55f else 0.15f), Offset(b + 4.dp.toPx(), h - b - 4.dp.toPx()), Size((w - 2 * b - 8.dp.toPx()).coerceAtLeast(4f), 1.8.dp.toPx()))
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            text = label,
            style = pixelStyle(fontSize, if (enabled) textColor else Retro.Muted.copy(alpha = 0.7f)),
            maxLines = 1,
        )
    }
}

/** 8-bit slider: chunky track, square pixel thumb, drag or tap anywhere. value is 0..1. */
@Composable
fun PixelSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    track: Color = Retro.Yellow,
    thumb: Color = Retro.Pink,
    thumbShade: Color = Retro.PinkLo,
) {
    var w by remember { mutableIntStateOf(1) }
    Canvas(
        modifier
            .height(34.dp)
            .onSizeChanged { w = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onChange((down.position.x / w).coerceIn(0f, 1f))
                    drag(down.id) { c ->
                        onChange((c.position.x / w).coerceIn(0f, 1f))
                        c.consume()
                    }
                }
            }
    ) {
        val px = 2.dp.toPx()
        val cut = 3.dp.toPx()
        val trackH = 16.dp.toPx()
        val ty = (size.height - 2.dp.toPx() - trackH) / 2f
        // track: ink outline, dark groove, coloured fill
        DrawScope_pixelRect(this, Retro.Ink, 0f, ty, size.width, trackH, cut)
        DrawScope_pixelRect(this, Retro.NightDeep, px, ty + px, size.width - 2 * px, trackH - 2 * px, 0f)
        val fw = ((size.width - 2 * px) * value.coerceIn(0f, 1f))
        if (fw > 0f) DrawScope_pixelRect(this, track, px, ty + px, fw, trackH - 2 * px, 0f)
        // thumb: 18 dp pixel block
        val tw = 18.dp.toPx()
        val tx = (value.coerceIn(0f, 1f) * (size.width - tw)).coerceIn(0f, size.width - tw)
        val tyy = (size.height - 2.dp.toPx() - tw) / 2f
        DrawScope_pixelRect(this, Retro.Ink, tx, tyy + px, tw, tw, 5.dp.toPx())
        DrawScope_pixelRect(this, Retro.Ink, tx, tyy, tw, tw, 5.dp.toPx())
        DrawScope_pixelRect(this, thumb, tx + px, tyy + px, tw - 2 * px, tw - 2 * px, 3.dp.toPx())
        drawRect(Retro.White.copy(alpha = 0.85f), Offset(tx + 5.dp.toPx(), tyy + 4.dp.toPx()), Size(2.dp.toPx(), 5.dp.toPx()))
        drawRect(thumbShade, Offset(tx + tw - 7.dp.toPx(), tyy + tw - 9.dp.toPx()), Size(2.dp.toPx(), 4.dp.toPx()))
    }
}
