package studio.nigun.camera

import android.content.Context

/** What the Air screen shows for the camera permission. */
enum class PermUi {
    /** Permission granted: open the camera. */
    GRANTED,
    /** Never asked: ask once by ourselves. */
    AUTO_ASK,
    /** The system dialog is up: wait, with a way out. */
    WAITING,
    /** Asking again will show the system dialog: offer "Allow camera". */
    ASK_BUTTON,
    /** Android will not show the dialog any more: send the person to the app settings (and offer one more try). */
    SETTINGS,
}

/**
 * Permission decisions, kept free of Android so every path is tested.
 *
 * Android tells apps little: [rationale] (shouldShowRequestPermissionRationale) is true after exactly one
 * denial, and false both before the first request and after "Don't allow" twice. One UI also lets people
 * dismiss the dialog (back, tap outside) without answering, which counts as no answer at all. So we keep
 * our own count of real denials and note when a request came back denied instantly, without a dialog, which
 * is the only reliable sign that the system has stopped asking.
 */
object PermissionLogic {
    /** A denial faster than this came without a dialog being shown. */
    const val INSTANT_MS = 350L

    fun decide(
        granted: Boolean,
        askedBefore: Boolean,
        requesting: Boolean,
        rationale: Boolean,
        denials: Int,
        lastDeniedInstantly: Boolean,
    ): PermUi = when {
        granted -> PermUi.GRANTED
        requesting -> PermUi.WAITING
        !askedBefore -> PermUi.AUTO_ASK
        rationale -> PermUi.ASK_BUTTON
        // asked, but never actually denied: the dialog was dismissed, so it will show again
        denials == 0 && !lastDeniedInstantly -> PermUi.ASK_BUTTON
        // denied once on a system that keeps asking (no rationale shown yet) and the last request did show a dialog
        denials == 1 && !lastDeniedInstantly -> PermUi.ASK_BUTTON
        else -> PermUi.SETTINGS
    }

    fun state(ui: PermUi): PermState = when (ui) {
        PermUi.GRANTED -> PermState.GRANTED
        PermUi.AUTO_ASK -> PermState.NOT_ASKED
        PermUi.WAITING -> PermState.ASKING
        PermUi.ASK_BUTTON -> PermState.DENIED_CAN_ASK
        PermUi.SETTINGS -> PermState.DENIED_BLOCKED
    }

    /** Counts a request result: returns the new denial count. A grant resets it. */
    fun afterResult(granted: Boolean, denials: Int): Int = if (granted) 0 else denials + 1

    fun deniedInstantly(granted: Boolean, elapsedMs: Long): Boolean = !granted && elapsedMs in 0 until INSTANT_MS
}

/** Small camera-only preferences (kept apart from the app preferences). */
class CameraPrefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("nigun_camera", Context.MODE_PRIVATE)

    var denials: Int get() = sp.getInt("denials", 0); set(v) = sp.edit().putInt("denials", v).apply()
    var deniedInstantly: Boolean get() = sp.getBoolean("deniedInstantly", false); set(v) = sp.edit().putBoolean("deniedInstantly", v).apply()
    /** The person turned the GPU on for hand tracking. Off by default: the CPU works everywhere. */
    var useGpu: Boolean get() = sp.getBoolean("useGpu", false); set(v) = sp.edit().putBoolean("useGpu", v).apply()
    /**
     * Set just before the GPU delegate starts and cleared once it produced a result. Still set on the next
     * launch means the app died inside the GPU driver: the GPU is then switched off automatically.
     */
    var gpuStarting: Boolean get() = sp.getBoolean("gpuStarting", false); set(v) = sp.edit().putBoolean("gpuStarting", v).commit().let { }
    var gpuCrashed: Boolean get() = sp.getBoolean("gpuCrashed", false); set(v) = sp.edit().putBoolean("gpuCrashed", v).apply()
    /** Name of the last configuration that streamed, per lens: the next start begins there. */
    fun goodConfig(lensId: String): String? = sp.getString("good_$lensId", null)
    fun setGoodConfig(lensId: String, name: String?) = sp.edit().putString("good_$lensId", name).apply()
}
