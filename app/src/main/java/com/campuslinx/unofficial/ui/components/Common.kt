package com.campuslinx.unofficial.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.ui.theme.CL

/** Which corner of a card carries the small carved notch. */
enum class NotchCorner { TopEnd, BottomEnd, BottomStart, TopStart }

/**
 * Rounded rectangle with one corner chamfered — the "small carved notch" of the card style.
 */
class NotchedShape(
    private val radius: Dp = 20.dp,
    private val notch: Dp = 12.dp,
    private val corner: NotchCorner = NotchCorner.TopEnd,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }.coerceAtMost(size.minDimension / 2f)
        val n = with(density) { notch.toPx() }.coerceAtMost(size.minDimension / 2f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (corner == NotchCorner.TopStart) moveTo(n, 0f) else moveTo(r, 0f)
            // Top edge
            if (corner == NotchCorner.TopEnd) {
                lineTo(w - n, 0f); lineTo(w, n)
            } else {
                lineTo(w - r, 0f); quadraticTo(w, 0f, w, r)
            }
            // Right edge
            if (corner == NotchCorner.BottomEnd) {
                lineTo(w, h - n); lineTo(w - n, h)
            } else {
                lineTo(w, h - r); quadraticTo(w, h, w - r, h)
            }
            // Bottom edge
            if (corner == NotchCorner.BottomStart) {
                lineTo(n, h); lineTo(0f, h - n)
            } else {
                lineTo(r, h); quadraticTo(0f, h, 0f, h - r)
            }
            // Left edge
            if (corner == NotchCorner.TopStart) {
                lineTo(0f, n); lineTo(n, 0f)
            } else {
                lineTo(0f, r); quadraticTo(0f, 0f, r, 0f)
            }
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * The standard card: Dusk fill, thin border, calm rounded corners.
 * Importance is expressed with [radius] / [contentPadding]: hero cards get 26 dp and
 * 20 dp padding, ordinary cards 18 dp and 14 dp. (The old carved notch is no longer cut
 * into every card; [corner] and [notch] are kept so existing call sites still compile.)
 */
@Composable
fun NotchedCard(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") corner: NotchCorner = NotchCorner.TopEnd,
    containerColor: Color = CL.Dusk,
    borderColor: Color = CL.Stroke,
    radius: Dp = 18.dp,
    @Suppress("UNUSED_PARAMETER") notch: Dp = 12.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * The ONE sample-data badge: it sits in a screen header and covers every sample number
 * on that screen, so cards never repeat it.
 */
@Composable
fun SampleBadge(modifier: Modifier = Modifier) {
    Text(
        text = "SAMPLE DATA",
        style = MaterialTheme.typography.labelSmall,
        color = CL.Void,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(CL.Corona)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Legacy name kept for the screens that still place their own badge (step 2 restyles them). */
@Composable
fun SampleChip(modifier: Modifier = Modifier) = SampleBadge(modifier)

/** Accent that follows the Grahan mood: Aurora when Sunlit, Flare when Eclipse. */
fun moodAccent(sunlit: Boolean): Color = if (sunlit) CL.Aurora else CL.Flare

/**
 * First-view entrance: content rises and fades in, each item [Motion.RISE_STAGGER] ms
 * after the previous one. Only alpha and translationY are animated (graphicsLayer), so
 * the screen itself does not recompose per frame. With [enabled] false (system animations
 * off) the content simply appears.
 */
@Composable
fun RiseIn(
    index: Int,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        androidx.compose.foundation.layout.Box(modifier) { content() }
        return
    }
    val progress = androidx.compose.runtime.remember(index) { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(index) {
        kotlinx.coroutines.delay(index * com.campuslinx.unofficial.Motion.RISE_STAGGER)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = com.campuslinx.unofficial.Motion.SPRING_DAMPING,
                stiffness = com.campuslinx.unofficial.Motion.SPRING_STIFFNESS,
            ),
        )
    }
    androidx.compose.foundation.layout.Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * com.campuslinx.unofficial.Motion.RISE_TRAVEL_DP.dp.toPx()
        },
    ) { content() }
}

/** True when the phone's system animations are switched on (scale > 0). */
@Composable
fun rememberSystemAnimationsOn(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(context) {
        val scale = android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale > 0f
    }
}

/** Status / tag pill, e.g. "Safe" in lagoon or "Low" in laterite. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, background: Color = color.copy(alpha = 0.16f)) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Section title with an optional trailing text action ("View all"). */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = CL.Sand,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = CL.Marigold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

/** Screen title block used at the top of each tab. */
@Composable
fun ScreenHeader(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = CL.Marigold,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) trailing()
        }
        Spacer(Modifier.height(4.dp))
        Text(text = title, style = MaterialTheme.typography.headlineLarge, color = CL.Sand)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = CL.SandMuted)
        }
    }
}

/**
 * Button press feel (shared by PrimaryButton / SecondaryButton): the button shrinks to
 * 96% while held, springs back when released and plays a light click.
 */
@Composable
private fun rememberPressScale(interaction: MutableInteractionSource): Float {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return scale
}

private fun pressClick(view: View) {
    runCatching { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
}

/** Primary action: marigold fill, night indigo label. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val view = LocalView.current
    val scale = rememberPressScale(interaction)
    Surface(
        onClick = {
            pressClick(view)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) CL.Marigold else CL.Marigold.copy(alpha = 0.35f),
        contentColor = CL.NightIndigo,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** Secondary action: raised temple blue with thin border. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val view = LocalView.current
    val scale = rememberPressScale(interaction)
    Surface(
        onClick = {
            pressClick(view)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(14.dp),
        color = CL.TempleBlueRaised,
        contentColor = if (enabled) CL.Sand else CL.SandMuted,
        border = BorderStroke(1.dp, CL.Stroke),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (enabled) CL.Marigold else CL.SandMuted)
                Spacer(Modifier.width(8.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Top bar for full-screen overlays (Notices, Settings, web pages). */
@Composable
fun OverlayTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(icon = AppIcons.ArrowLeft, contentDescription = "Back", onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = CL.Sand,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        actions()
    }
}

/** Round icon button used in top bars (min 48 dp target). */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CL.Sand,
    background: Color = CL.TempleBlue,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, CL.Stroke, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Small round icon chip used on list rows and tiles. */
@Composable
fun IconChip(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = CL.Marigold,
    background: Color = CL.TempleBlueRaised,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/** One-line notice shown under a heading (size of the Sample chip). */
@Composable
fun SampleNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        SampleChip()
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = CL.SandFaint,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
