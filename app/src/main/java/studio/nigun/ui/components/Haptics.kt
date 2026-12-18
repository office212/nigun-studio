package studio.nigun.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import studio.nigun.data.Prefs

/** Short, velocity-scaled taps that feel like touching an instrument (primitives on Android 11+). */
class Haptics(context: Context) {
    private val prefs = Prefs(context)
    private val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val primitives = Build.VERSION.SDK_INT >= 30 && vib?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) == true

    fun tap(velocity: Float) {
        if (!prefs.haptics) return
        val v = vib ?: return
        val scale = (prefs.hapticStrength * (0.35f + 0.65f * velocity)).coerceIn(0.05f, 1f)
        runCatching {
            if (primitives && Build.VERSION.SDK_INT >= 30) {
                v.vibrate(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale).compose())
            } else if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createOneShot(8, (scale * 255).toInt().coerceIn(1, 255)))
            } else {
                v.vibrate(VibrationEffect.createOneShot(6, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val ctx = LocalContext.current
    return remember { Haptics(ctx) }
}
