package studio.nigun.camera

/** Width x height in pixels. Plain Kotlin so the planning logic runs in JVM tests. */
data class Dim(val w: Int, val h: Int) {
    override fun toString() = "${w}x$h"
    val pixels: Long get() = w.toLong() * h
}

/**
 * What Camera2 says one lens can do, reduced to what the bind plan needs.
 * [fpsRanges] are CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES as (lower, upper) pairs.
 * [yuvMinFrameNs] / [previewMinFrameNs] are the minimum frame durations (StreamConfigurationMap
 * getOutputMinFrameDuration) of the YUV analysis stream and the preview (SurfaceTexture) stream at the
 * sizes the plan asks for; 0 when unknown.
 */
data class LensCaps(
    val fpsRanges: List<Pair<Int, Int>>,
    val yuvMinFrameNs: Long = 0L,
    val previewMinFrameNs: Long = 0L,
)

/**
 * One way to bind the camera. [previewMax] caps the preview size (null = CameraX default),
 * [analysisSize] is the analysis target (null = CameraX default), [fps] the AE target range forced on
 * the capture requests (null = leave it to the camera), [withPreview] false binds analysis alone.
 */
data class BindConfig(
    val name: String,
    val previewMax: Dim?,
    val analysisSize: Dim?,
    val fps: Pair<Int, Int>?,
    val withPreview: Boolean = true,
) {
    fun describe(): String = buildString {
        append(name).append(": ")
        append(if (withPreview) "preview ≤ ${previewMax ?: "default"}" else "no preview")
        append(", analysis ${analysisSize ?: "default"}")
        append(", fps ").append(fps?.let { "${it.first}-${it.second}" } ?: "auto")
    }
}

object BindPlanner {
    val PREVIEW_CAP = Dim(1280, 960)
    val ANALYSIS = Dim(640, 480)
    private const val NS_60 = 16_700_000L   // one frame at 60 fps, with a little rounding slack

    /** A 60 fps range the lens advertises (lower bound as high as possible), or null. */
    fun range60(caps: LensCaps): Pair<Int, Int>? =
        caps.fpsRanges.filter { it.second >= 60 }.maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { -it.second })

    /** A 30 fps range the lens advertises: a fixed 30 if offered, else the widest range ending at 30. */
    fun range30(caps: LensCaps): Pair<Int, Int>? =
        caps.fpsRanges.filter { it.second == 30 }.maxWithOrNull(compareBy<Pair<Int, Int>> { it.first })

    /**
     * True only when the lens both advertises a 60 fps AE range and its stream configuration can deliver
     * both streams at the planned sizes at 60 fps. Unknown frame durations count as "no".
     */
    fun supports60(caps: LensCaps): Boolean =
        range60(caps) != null &&
            caps.yuvMinFrameNs in 1..NS_60 &&
            caps.previewMinFrameNs in 1..NS_60

    /**
     * The ladder of configurations to try, safest-that-still-performs first. 60 fps is first only when
     * asked for and supported. Every later step removes one more thing that a camera HAL can refuse.
     */
    fun plan(caps: LensCaps, want60: Boolean): List<BindConfig> {
        val out = ArrayList<BindConfig>()
        if (want60 && supports60(caps)) out += BindConfig("60fps", PREVIEW_CAP, ANALYSIS, range60(caps))
        range30(caps)?.let { out += BindConfig("30fps", PREVIEW_CAP, ANALYSIS, it) }
        out += BindConfig("auto-fps", PREVIEW_CAP, ANALYSIS, null)
        out += BindConfig("camera-defaults", null, null, null)
        out += BindConfig("analysis-only", null, ANALYSIS, null, withPreview = false)
        return out.distinctBy { Triple(it.previewMax, it.analysisSize, it.fps) to it.withPreview }
    }
}

/** Why one bind attempt was abandoned. */
enum class BindFailure {
    /** bindToLifecycle threw (combination refused up front). */
    BIND_EXCEPTION,
    /** CameraX reported ERROR_STREAM_CONFIG: the HAL refused the stream combination. */
    STREAM_CONFIG,
    /** The camera closed with a fatal or unknown error. */
    CAMERA_ERROR,
    /** Bound, but no analysis frame arrived within the timeout. */
    NO_FRAMES,
}

/**
 * Walks the configurations of [BindPlanner.plan] as attempts fail. Pure state machine: the binder
 * reports outcomes, the ladder says what to try next. Attempts are recorded for the diagnostics.
 */
class BindLadder(val configs: List<BindConfig>) {
    init { require(configs.isNotEmpty()) }

    data class Attempt(val index: Int, val config: BindConfig, var outcome: Outcome, var detail: String? = null)
    enum class Outcome { TRYING, BOUND, STREAMING, FAILED }

    private val _attempts = ArrayList<Attempt>()
    val attempts: List<Attempt> get() = _attempts
    var index = 0; private set
    /** True once every configuration has failed. */
    var exhausted = false; private set
    val current: BindConfig get() = configs[index]

    /** Starts (or restarts) the attempt on the current configuration. */
    fun begin(): BindConfig {
        _attempts += Attempt(_attempts.size + 1, current, Outcome.TRYING)
        return current
    }

    fun bound() { _attempts.lastOrNull()?.outcome = Outcome.BOUND }
    fun streaming() { _attempts.lastOrNull()?.let { if (it.outcome != Outcome.FAILED) it.outcome = Outcome.STREAMING } }

    /** The current attempt failed; returns the next configuration to try, or null when none is left. */
    fun fail(why: BindFailure, detail: String?): BindConfig? {
        _attempts.lastOrNull()?.let { it.outcome = Outcome.FAILED; it.detail = "$why" + (detail?.let { d -> ": $d" } ?: "") }
        if (index + 1 >= configs.size) { exhausted = true; return null }
        index++
        return current
    }

    /** Jumps straight to the safest configuration that still shows a picture (used by "Safer settings"). */
    fun safest(): BindConfig {
        index = configs.indexOfFirst { it.name == "camera-defaults" }.takeIf { it >= 0 } ?: (configs.size - 1)
        exhausted = false
        return current
    }

    /** Starts at configuration [i] without recording attempts (the last configuration known to work). */
    fun startAt(i: Int) { if (i in configs.indices) index = i }

    /** Starts from the top again (new lens, new orientation or a manual retry). */
    fun reset() { index = 0; exhausted = false }
}
