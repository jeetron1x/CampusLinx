package com.campuslinx.unofficial.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * CampusLinx palette (eclipse theme). The six core colours are fixed; every other
 * tone is a tint of one of them. The older Konark names stay as aliases for the same colours.
 */
object CL {
    // ---- Core (AMOLED edition: true-black backgrounds, near-black raised surfaces) ----
    val Void = Color(0xFF000000)    // background — true black so OLED pixels stay off
    val Dusk = Color(0xFF0D0D12)    // cards, raised surfaces
    val Corona = Color(0xFFFFB627)  // sun / primary accent
    val Flare = Color(0xFFFF5D3A)   // ember / warning accent
    val Aurora = Color(0xFF3EE6C1)  // safe / positive accent
    val Moon = Color(0xFFF6F1FF)    // text

    // Mood accents: Sunlit (every subject >= 75%) vs Eclipse (any subject below).
    val SunlitAccent = Color(0xFFFFC94D)
    val EclipseAccent = Color(0xFFFF5D3A)

    // ---- Derived tones ----
    val DuskRaised = Color(0xFF16161E)
    val DuskDeep = Color(0xFF050507)
    val VoidDeep = Color(0xFF000000)
    val Stroke = Color(0xFF262633)
    val StrokeSoft = Color(0x66F6F1FF)
    val MoonMuted = Color(0xB8F6F1FF)
    val MoonFaint = Color(0x80F6F1FF)
    val CoronaSoft = Color(0x33FFB627)
    val AuroraSoft = Color(0x263EE6C1)
    val FlareSoft = Color(0x26FF5D3A)
    val Scrim = Color(0xE6000000)
    val Track = Color(0x33F6F1FF)

    // ---- Konark aliases (same colours, new names) ----
    val NightIndigo = Void
    val TempleBlue = Dusk
    val TempleBlueRaised = DuskRaised
    val TempleBlueDeep = DuskDeep
    val Marigold = Corona
    val MarigoldSoft = CoronaSoft
    val Lagoon = Aurora
    val LagoonSoft = AuroraSoft
    val Laterite = Flare
    val LateriteSoft = FlareSoft
    val Sand = Moon
    val SandMuted = MoonMuted
    val SandFaint = MoonFaint
}
