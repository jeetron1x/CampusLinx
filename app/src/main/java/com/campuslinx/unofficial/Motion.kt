package com.campuslinx.unofficial

/**
 * Every duration, spring and haptic slot lives in this one file, so the feel of the
 * app can be tuned without hunting through screens.
 *
 * Motion timings for the app.
 */
object Motion {
    // ---- Timing (milliseconds) ----
    const val WHEEL_BREAK_TOTAL = 600L      // whole bottom-tab transition
    const val WHEEL_BREAK_SHOOT_END = 150L  // 0..150: 8 spoke lines shoot out from the tap
    const val WHEEL_BREAK_HOLD_END = 250L   // 150..250: hold
    const val WHEEL_BREAK_WEDGE_MS = 350L   // 250..600: old screen splits into 8 wedges

    const val MORE_SHEET_RISE = 300L        // More sheet rising time
    const val MORE_TILE_STAGGER = 20L       // each tile follows 20 ms after the previous
    const val SHARED_ELEMENT = 300L         // card -> detail shared element
    const val COUNT_UP = 500L               // attendance % counts up on first view
    const val EXAM_SPOKE_STEP = 140L        // gap between exam progress spokes lighting up
    const val PRESS_SCALE = 0.97f           // pressed card / button scale
    const val TAB_UNDERLINE_MS = 260        // underline slide between bottom-bar items
    const val SHEET_HIDDEN_FRACTION = 0.55f // how far the sheet must be dragged to close

    // ---- v2: first-view rise (cards rise + fade, 40 ms apart) ----
    const val RISE_MS = 420
    const val RISE_STAGGER = 40L
    const val RISE_TRAVEL_DP = 22f

    // ---- v2: Home hero sun ----
    const val SUN_SPIN_FRICTION = 1.6f      // per-second decay of spin momentum after a drag
    const val SUN_FLARE_MS = 520L           // tap flare burst
    const val SUN_HOLD_MS = 3000L           // hold to trigger the full eclipse
    const val FULL_ECLIPSE_MS = 900L        // dim + Eclipse looms in
    const val FULL_ECLIPSE_STAY_MS = 2600L  // how long the full eclipse stays before easing out

    // ---- v2: easter eggs ----
    const val EGG_NAME_TAPS = 7
    const val EGG_HORSES_MS = 3400L
    const val EGG_SUNRISE_MS = 2800L
    const val EGG_FORTUNE_MS = 3600L

    // ---- v2.4: Home companions (lamp-bearer guide + horse-team pull-to-refresh) ----
    const val LAMP_TALK_MS = 4200L          // how long the tapped next-class bubble stays up
    const val HIDE_SEEK_MS = 9000L          // lamp-bearer comes back by himself after this
    const val LAMP_FOUND_MS = 1600L         // Celebrate row after he is found
    const val REFRESH_MS = 1900L            // how long the horse team gallops (refresh is local)

    // ---- Springs (damping ratio, stiffness) ----
    const val SPRING_DAMPING = 0.75f
    const val SPRING_STIFFNESS = 400f
    const val SPRING_PRESS_STIFFNESS = 900f
    const val SPRING_PRESS_DAMPING = 0.55f
    const val SPRING_INDICATOR_STIFFNESS = 500f
    const val SPRING_INDICATOR_DAMPING = 0.72f

    // ---- Haptics (ids mirror View.performHapticFeedback constants) ----
    const val HAPTIC_CONTEXT_CLICK = 6      // View.HAPTIC_CONTEXT_CLICK (API 23+)
    const val HAPTIC_CLOCK_TICK = 4         // View.HAPTIC_CLOCK_TICK (API 21+)
    const val HAPTIC_SEGMENT_TICK = 26      // View.HAPTIC_SEGMENT_TICK (API 34+)
    const val HAPTIC_CONFIRM = 16           // View.HAPTIC_CONFIRM (API 30+)
    const val HAPTIC_REJECT = 17            // View.HAPTIC_REJECT (API 30+)
    const val HAPTIC_LONG_PRESS = 0         // View.HAPTIC_LONG_PRESS (API 21+)

    // ---- Toggles (read from Prefs) ----
    const val PREF_HAPTICS = "settings_haptics_enabled"
    const val PREF_WHEEL_BREAK = "settings_wheel_break_enabled"
}
