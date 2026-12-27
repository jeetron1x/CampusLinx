package com.campuslinx.unofficial.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.theme.CL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The sign-in screen's calming backdrop: a deep night-to-violet gradient with three slow drifting
 * glow orbs (corona, aurora, flare — the app palette) and a faint field of stars. The motion is
 * very slow on purpose and stops completely when the phone's animations are switched off.
 */
@Composable
internal fun LoginBackdrop(animationsOn: Boolean, modifier: Modifier = Modifier) {
    val drift: Float
    val sway: Float
    if (animationsOn) {
        val transition = rememberInfiniteTransition(label = "login-backdrop")
        val d by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(15000, easing = LinearEasing), RepeatMode.Reverse),
            label = "drift",
        )
        val s by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse),
            label = "sway",
        )
        drift = d
        sway = s
    } else {
        drift = 0.35f
        sway = 0.5f
    }
    val stars = remember {
        val rnd = Random(19)
        List(34) {
            Triple(rnd.nextFloat(), rnd.nextFloat() * 0.72f, 0.35f + rnd.nextFloat() * 0.65f)
        }
    }
    Box(
        modifier = modifier
            .clipToBounds()
            .background(
                // AMOLED: almost the whole backdrop is true black; only a faint violet breath at the very top.
                Brush.verticalGradient(
                    listOf(Color(0xFF07060D), CL.Void, CL.Void, CL.VoidDeep),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Soft corona glow, top-left, drifting down-right (kept faint so the black stays black).
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CL.Corona.copy(alpha = 0.11f), CL.Corona.copy(alpha = 0.03f), Color.Transparent),
                    center = Offset(w * (0.12f + 0.30f * drift), h * (0.10f + 0.12f * drift)),
                    radius = w * 0.66f,
                ),
                radius = w * 0.66f,
                center = Offset(w * (0.12f + 0.30f * drift), h * (0.10f + 0.12f * drift)),
            )
            // Aurora glow, right side, swaying down.
            val ax = w * (0.92f - 0.26f * sway)
            val ay = h * (0.34f + 0.10f * sway)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CL.Aurora.copy(alpha = 0.07f), CL.Aurora.copy(alpha = 0.02f), Color.Transparent),
                    center = Offset(ax, ay),
                    radius = w * 0.56f,
                ),
                radius = w * 0.56f,
                center = Offset(ax, ay),
            )
            // Ember glow low on the screen, breathing gently.
            val fx = w * (0.44f + 0.18f * (drift - 0.5f))
            val fy = h * (0.90f - 0.08f * sway)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CL.Flare.copy(alpha = 0.07f), CL.Flare.copy(alpha = 0.02f), Color.Transparent),
                    center = Offset(fx, fy),
                    radius = w * 0.62f,
                ),
                radius = w * 0.62f,
                center = Offset(fx, fy),
            )
            // Faint drifting stars.
            for ((x, y, base) in stars) {
                val tw = base * (0.55f + 0.45f * sin((drift * PI + x * 9.0)).toFloat().let { (it + 1f) / 2f })
                drawCircle(
                    color = CL.Moon.copy(alpha = 0.10f + 0.22f * tw),
                    radius = (0.7f + 1.1f * base) * density,
                    center = Offset(x * w, y * h),
                )
            }
        }
    }
}

/**
 * Boot-style intro shown over the sign-in screen on first appearance: pure black background, the
 * CampusLinx mark zooms in and fades up, a soft corona halo breathes behind it and three sonar
 * rings ripple outward. It ends by fading out and calling [onDone]; a tap skips it. When the
 * phone's animations are switched off it calls [onDone] immediately (nothing moves).
 */
@Composable
internal fun BootLogoIntro(animationsOn: Boolean, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    var finished by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!finished) {
            finished = true
            onDone()
        }
    }
    LaunchedEffect(Unit) {
        if (!animationsOn) {
            finish()
            return@LaunchedEffect
        }
        progress.animateTo(1f, tween(2700, easing = LinearEasing))
        finish()
    }
    val p = progress.value
    val fadeIn = (p / 0.20f).coerceIn(0f, 1f)
    val exit = ((p - 0.86f) / 0.14f).coerceIn(0f, 1f)
    val markAlpha = fadeIn * (1f - exit)
    val grow = (p / 0.42f).coerceIn(0f, 1f)
    val ease = 1f - (1f - grow) * (1f - grow) // fast start, soft landing
    val scale = 0.68f + 0.32f * ease + 0.10f * exit
    val wordAlpha = ((p - 0.28f) / 0.22f).coerceIn(0f, 1f) * (1f - exit)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(role = Role.Button, onClickLabel = "Skip intro", onClick = finish)
            .semantics { contentDescription = "CampusLinx boot animation. Tap to skip." },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.46f
            // Breathing corona halo behind the mark.
            val pulse = sin(p * PI.toFloat() * 4f)
            val haloR = size.width * (0.34f + 0.05f * pulse)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CL.Corona.copy(alpha = 0.26f * markAlpha),
                        CL.Flare.copy(alpha = 0.10f * markAlpha),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )
            // Three sonar rings ripple outward from the badge.
            for (i in 0 until 3) {
                val rp = p * 2.9f - i * 0.30f
                if (rp > 0f && rp < 1f) {
                    drawCircle(
                        color = (if (i == 0) CL.Corona else CL.Moon).copy(alpha = (1f - rp) * 0.42f * fadeIn * (1f - exit)),
                        radius = size.width * (0.18f + 0.40f * rp),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx() * (1f - 0.5f * rp)),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.cl_logo_mark),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(156.dp)
                    .graphicsLayer {
                        this.alpha = markAlpha
                        scaleX = scale
                        scaleY = scale
                    },
            )
            Spacer(Modifier.height(22.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.graphicsLayer { this.alpha = wordAlpha },
            ) {
                Text(
                    text = "CAMPUS",
                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 3.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = CL.Moon,
                )
                Text(
                    text = "LINX",
                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 3.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = CL.Corona,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "SOA UNIVERSITY · UNOFFICIAL",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                color = CL.MoonMuted,
                modifier = Modifier.graphicsLayer { alpha = wordAlpha },
            )
        }
        Text(
            text = "Tap to skip",
            style = MaterialTheme.typography.labelSmall,
            color = CL.MoonFaint,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp)
                .graphicsLayer { alpha = 0.55f * fadeIn },
        )
    }
}

/**
 * The CampusLinx mark (pixel-art eclipse with the graduated "CL") with a soothing loop:
 *  - a one-time entrance (the mark eases in with a soft spring while the halo fades up),
 *  - a slow warm halo that breathes behind the mark,
 *  - a thin corona arc that orbits the badge,
 *  - the mark itself "breathes" and sways a couple of degrees.
 * Everything is static when the phone's animations are switched off.
 */
@Composable
internal fun AnimatedLoginLogo(
    animationsOn: Boolean,
    modifier: Modifier = Modifier,
    dimension: Dp = 64.dp,
) {
    val breath: Float
    val halo: Float
    val orbit: Float
    if (animationsOn) {
        val transition = rememberInfiniteTransition(label = "logo")
        val b by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breath",
        )
        val h by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse),
            label = "halo",
        )
        val o by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "orbit",
        )
        breath = b
        halo = h
        orbit = o
    } else {
        breath = 0f
        halo = 0.45f
        orbit = 32f
    }

    // One-time entrance when the login screen appears.
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val appear = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (animationsOn) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
        } else {
            tween(0)
        },
        label = "logo-appear",
    ).value

    Box(modifier.size(dimension), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val minSide = this.size.minDimension
            // Warm corona halo breathing behind the badge.
            val glowR = (minSide * (0.60f + 0.12f * halo) * appear).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CL.Corona.copy(alpha = (0.30f + 0.24f * halo) * appear),
                        CL.Flare.copy(alpha = 0.10f * appear),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = glowR,
                ),
                radius = glowR,
                center = c,
            )
            // Thin orbit arc travelling around the badge, with a bright head dot.
            rotate(orbit, pivot = c) {
                val r = minSide * 0.47f
                drawArc(
                    color = CL.Corona.copy(alpha = 0.80f * appear),
                    startAngle = -64f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
                )
                val ang = Math.toRadians(-64.0)
                drawCircle(
                    color = CL.Moon.copy(alpha = 0.95f * appear),
                    radius = 2.0.dp.toPx(),
                    center = Offset(c.x + (r * kotlin.math.cos(ang)).toFloat(), c.y + (r * kotlin.math.sin(ang)).toFloat()),
                )
            }
        }
        Image(
            painter = painterResource(R.drawable.cl_logo_mark),
            contentDescription = "CampusLinx logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(dimension * 0.84f)
                .graphicsLayer {
                    val sc = (0.80f + 0.20f * appear) * (1f + 0.035f * breath * appear)
                    scaleX = sc
                    scaleY = sc
                    alpha = appear.coerceIn(0f, 1f)
                    rotationZ = if (animationsOn) -4f * (breath - 0.5f) * appear else 0f
                }
                .clip(RoundedCornerShape(dimension * 0.26f)),
        )
    }
}

/** Logo row: animated mark + "CAMPUSLINX" wordmark + small tagline. */
@Composable
internal fun LoginBrandHeader(
    animationsOn: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedLoginLogo(animationsOn = animationsOn, dimension = 68.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "CAMPUS",
                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.5.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = CL.Moon,
                )
                Text(
                    text = "LINX",
                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.5.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = CL.Corona,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "SOA UNIVERSITY · UNOFFICIAL",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                color = CL.MoonMuted,
            )
        }
    }
}

/** Dark translucent rounded card that holds the sign-in fields. */
@Composable
internal fun LoginCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(CL.Dusk.copy(alpha = 0.80f))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(CL.Moon.copy(alpha = 0.26f), CL.Stroke.copy(alpha = 0.55f), CL.Corona.copy(alpha = 0.22f)),
                ),
                shape = RoundedCornerShape(28.dp),
            )
            .padding(horizontal = 18.dp, vertical = 20.dp),
        content = content,
    )
}

/**
 * Rounded input used on the sign-in card: leading icon, placeholder, optional trailing action
 * (password eye / refresh button).
 */
@Composable
internal fun LoginTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CL.DuskDeep.copy(alpha = if (enabled) 0.88f else 0.55f))
            .border(1.dp, CL.Stroke.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = CL.MoonMuted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (value.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = CL.MoonFaint, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (enabled) CL.Moon else CL.MoonMuted),
                cursorBrush = SolidColor(CL.Corona),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    capitalization = capitalization,
                    autoCorrectEnabled = false,
                    keyboardType = keyboardType,
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }, onNext = { onSubmit?.invoke() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

/** Small square icon button placed inside a field or next to the captcha picture. */
@Composable
internal fun LoginIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = CL.Moon,
    background: Color = CL.DuskRaised,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (enabled) background else background.copy(alpha = 0.5f))
            .border(1.dp, CL.Stroke.copy(alpha = 0.8f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else tint.copy(alpha = 0.45f), modifier = Modifier.size(21.dp))
    }
}

/** Full-width gradient "Sign in →" button matching the card's theme. */
@Composable
internal fun LoginPrimaryButton(
    text: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val active = enabled && !loading
    val brush = Brush.horizontalGradient(
        colors = if (active) {
            listOf(CL.Corona, Color(0xFFFF9A3D), CL.Flare)
        } else {
            listOf(CL.Corona.copy(alpha = 0.38f), CL.Flare.copy(alpha = 0.38f))
        },
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(brush)
            .clickable(enabled = active, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = CL.Void,
                    strokeWidth = 2.4.dp,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CL.Void,
            )
            if (!loading) {
                Spacer(Modifier.width(10.dp))
                Icon(AppIcons.ArrowRight, contentDescription = null, tint = CL.Void, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Quiet secondary tile ("Switch account"): raised glass with a small leading icon. */
@Composable
internal fun LoginTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CL.Dusk.copy(alpha = 0.72f),
        contentColor = CL.Moon,
        border = androidx.compose.foundation.BorderStroke(1.dp, CL.Stroke.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CL.DuskRaised),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = CL.Corona, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = CL.Moon)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = CL.MoonMuted, maxLines = 1)
                }
            }
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = CL.MoonMuted, modifier = Modifier.size(20.dp))
        }
    }
}

/** Centered small print under the card. */
@Composable
internal fun LoginFooterNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = CL.MoonFaint,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
}
