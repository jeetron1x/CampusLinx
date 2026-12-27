package com.campuslinx.unofficial.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CLColors = darkColorScheme(
    primary = CL.Marigold,
    onPrimary = CL.NightIndigo,
    primaryContainer = CL.MarigoldSoft,
    onPrimaryContainer = CL.Marigold,
    secondary = CL.Lagoon,
    onSecondary = CL.NightIndigo,
    secondaryContainer = CL.LagoonSoft,
    onSecondaryContainer = CL.Lagoon,
    tertiary = CL.Laterite,
    onTertiary = CL.NightIndigo,
    tertiaryContainer = CL.LateriteSoft,
    onTertiaryContainer = CL.Laterite,
    background = CL.NightIndigo,
    onBackground = CL.Sand,
    surface = CL.NightIndigo,
    onSurface = CL.Sand,
    surfaceVariant = CL.TempleBlue,
    onSurfaceVariant = CL.SandMuted,
    surfaceContainer = CL.TempleBlue,
    surfaceContainerHigh = CL.TempleBlueRaised,
    surfaceContainerHighest = CL.TempleBlueRaised,
    surfaceContainerLow = CL.TempleBlueDeep,
    surfaceContainerLowest = CL.NightIndigo,
    outline = CL.Stroke,
    outlineVariant = CL.Stroke,
    error = CL.Laterite,
    onError = CL.NightIndigo,
    scrim = CL.Scrim,
)

private val CLShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun CampusLinxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CLColors,
        typography = CLTypography,
        shapes = CLShapes,
        content = content,
    )
}
