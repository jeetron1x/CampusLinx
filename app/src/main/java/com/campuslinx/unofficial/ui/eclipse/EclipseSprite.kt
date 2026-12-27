package com.campuslinx.unofficial.ui.eclipse

// The Eclipse boss: states, pupil positions from the user's eclipse_sprite_pack, and the
// Eclipse-specific entry point. The drawing / frame-loop code lives in PixelSprite.kt and is
// shared with the other lab heroes. Art: res/drawable-nodpi/eclipse_sheet.png - 8 rows x 16
// frames of 144x144 px, nearest-neighbour scaling, whole-number scale factors. Never redraw or
// smooth the art.

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.campuslinx.unofficial.Haptics

/** Sheet row, frame count and base speed of each Eclipse state. Loop ranges live in specFor(). */
enum class EclipseState(val row: Int, val frames: Int, val fps: Int) {
    Idle(0, 16, 12), Notice(1, 8, 12), React(2, 10, 14), Dragged(3, 8, 12),
    Laugh(4, 12, 10), Hurt(5, 12, 12), Asleep(6, 16, 7), Defeated(7, 16, 10)
}

// Eye centres per frame (leftX, leftY, rightX, rightY); null = no pupils.
internal val ECLIPSE_EYES = arrayOf(
    arrayOf<IntArray?>(intArrayOf(61, 73, 83, 73), intArrayOf(61, 74, 83, 74), intArrayOf(61, 74, 83, 74), intArrayOf(61, 75, 83, 75), intArrayOf(61, 75, 83, 75), intArrayOf(61, 75, 83, 75), intArrayOf(61, 74, 83, 74), intArrayOf(61, 74, 83, 74), intArrayOf(61, 73, 83, 73), intArrayOf(61, 72, 83, 72), intArrayOf(61, 72, 83, 72), null, null, null, intArrayOf(61, 72, 83, 72), intArrayOf(61, 72, 83, 72)), // idle
    arrayOf<IntArray?>(null, intArrayOf(62, 68, 82, 68), intArrayOf(62, 66, 82, 66), intArrayOf(61, 69, 83, 69), intArrayOf(61, 68, 83, 68), intArrayOf(61, 69, 83, 69), intArrayOf(61, 70, 83, 70), intArrayOf(61, 72, 83, 72)), // notice
    arrayOf<IntArray?>(null, null, null, null, null, null, intArrayOf(60, 76, 84, 76), intArrayOf(62, 71, 82, 71), intArrayOf(61, 73, 83, 73), intArrayOf(61, 73, 83, 73)), // react
    arrayOf<IntArray?>(intArrayOf(62, 73, 82, 73), intArrayOf(63, 74, 83, 74), intArrayOf(64, 73, 84, 73), intArrayOf(63, 72, 83, 72), intArrayOf(62, 73, 82, 73), intArrayOf(61, 74, 81, 74), intArrayOf(60, 73, 80, 73), intArrayOf(61, 72, 81, 72)), // dragged
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null, null, null), // laugh
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null, null, null), // hurt
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null), // asleep
    arrayOf<IntArray?>(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null), // defeated
)

/**
 * mood: the resting state (Idle, Laugh for low attendance, Asleep, Defeated).
 * cue + cueId: play a state on demand; increase cueId each time (e.g. Hurt when an exam is finished).
 * haptics: optional; when supplied, drag/poke feedback goes through the app's Haptics helper so the
 * Settings toggle and system haptic setting are respected.
 */
@Composable
fun EclipseSprite(
    mood: EclipseState,
    modifier: Modifier = Modifier,
    cue: EclipseState? = null,
    cueId: Int = 0,
    haptics: Haptics? = null,
) = HeroSprite(hero = LabHero.Eclipse, mood = mood, modifier = modifier, cue = cue, cueId = cueId, haptics = haptics)
