package com.campuslinx.unofficial

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * One place for every vibration the app can make.
 *
 * - Light feedback goes through View.performHapticFeedback (respects the system haptic
 *   setting); older Android versions fall back to the closest constant they have.
 * - Stronger "thud" / heartbeat feedback uses VibrationEffect: the composition API on
 *   Android 12+ (API 31) when the primitive is supported, otherwise a short waveform.
 * - Everything is switched off by the app's Settings toggle or the system haptic setting.
 */
class Haptics(private val view: View?, private val vibrator: Vibrator?, private val enabled: Boolean) {

    val active: Boolean get() = enabled && view != null

    private fun perform(constant: Int) {
        if (!active) return
        runCatching { view!!.performHapticFeedback(constant) }
    }

    private fun vibrate(effect: VibrationEffect) {
        if (!enabled) return
        runCatching {
            val v = vibrator ?: return
            if (v.hasVibrator()) v.vibrate(effect)
        }
    }

    /** One tick per step: spinning the sun, dragging a slider. */
    fun tick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            perform(HapticFeedbackConstants.SEGMENT_TICK)
        } else {
            perform(HapticFeedbackConstants.CLOCK_TICK)
        }
        if (!active) return
    }

    /** Ordinary button press / tab click. */
    fun click() {
        perform(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun longPress() {
        perform(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Positive confirmation (attendance planner crosses 75% upward). */
    fun confirm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            perform(HapticFeedbackConstants.CONFIRM)
        } else {
            perform(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Negative confirmation (attendance planner drops below 75%). */
    fun reject() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            perform(HapticFeedbackConstants.REJECT)
        } else {
            perform(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** A deep, heavy thud (exam strike, the second half of a tab change). */
    fun thud() {
        if (!enabled) return
        var composed = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val v = vibrator ?: return@runCatching
                if (v.hasVibrator() && v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                    val effect = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f)
                        .compose()
                    v.vibrate(effect)
                    composed = true
                }
            }
        }
        if (composed) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(VibrationEffect.createOneShot(24L, 200))
        } else {
            @Suppress("DEPRECATION")
            runCatching { vibrator?.vibrate(24L) }
        }
        if (!composed) perform(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Bottom-tab change: a click, then a thud. */
    fun tabSwitch() {
        click()
        thud()
    }

    /** Easter egg found: a quick rise, then a click. */
    fun riseClick() {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 14L, 16L, 18L, 12L, 34L),
                    intArrayOf(0, 50, 0, 110, 0, 190),
                    -1,
                ),
            )
        }
        perform(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    /** Slow double beat for the full-eclipse reveal. */
    fun heartbeat() {
        if (!enabled) return
        val heartbeat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching {
            VibrationEffect.createWaveform(
                longArrayOf(0L, 70L, 120L, 70L, 520L, 70L, 120L, 70L, 640L),
                intArrayOf(0, 150, 0, 190, 0, 150, 0, 190, 0),
                -1,
            )
        }.getOrNull() else null
        if (heartbeat != null) {
            vibrate(heartbeat)
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                lightVibrator()?.let { v ->
                    @Suppress("DEPRECATION")
                    v.vibrate(longArrayOf(0L, 70L, 120L, 70L, 520L, 70L, 120L, 70L), -1)
                }
            }
        }
    }

    private fun lightVibrator(): Vibrator? = vibrator

    companion object {
        fun create(context: Context, view: View?, appEnabled: Boolean): Haptics {
            val systemOn = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
            }.getOrDefault(true)
            val vibrator = if (appEnabled && systemOn) findVibrator(context) else null
            return Haptics(view, vibrator, appEnabled && systemOn && view != null)
        }
    }
}

/** Finds the phone's vibrator (VibratorManager on Android 12+, the old service below that). */
private fun findVibrator(context: Context): Vibrator? {
    val app = context.applicationContext
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()
}

/** Remembers a Haptics helper that follows the Settings toggle. */
@Composable
fun rememberHaptics(hapticsOn: Boolean): Haptics {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(hapticsOn, view) { Haptics.create(context, view, hapticsOn) }
}
