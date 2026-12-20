package studio.nigun.camera

/** One line of the Air screen's readiness strip. */
enum class ReadyCheck { PERMISSION, CAMERA, LIGHT, HAND, SPEED, KEYBOARD }

/** OK = fine, WARN = works but worse, BAD = will not play, WAIT = not known yet. */
enum class ReadyLevel { OK, WARN, BAD, WAIT }

/**
 * A readiness item with the measured numbers behind it (the UI words them; no text here so tests stay
 * language-free). [a]/[b]: brightness/contrast for LIGHT, best hand score 0..1 and hand count for HAND,
 * camera fps and detection ms for SPEED.
 */
data class ReadyItem(val check: ReadyCheck, val level: ReadyLevel, val a: Float = 0f, val b: Float = 0f, val lighting: Lighting? = null)

/**
 * "Can I play now, and if not, why": the camera permission, frames arriving, the light, a hand in view (with
 * the detector's confidence), frame rate and detection time, and whether the keyboard is placed. Everything comes
 * from numbers the pipeline already measures ([DiagState], [LatencyView], [AirSnapshot]); nothing is guessed.
 */
object AirReadiness {
    /** Frame rate at or above which tracking is smooth; below [FPS_WARN] fast taps are missed. */
    const val FPS_OK = 24f
    const val FPS_WARN = 15f
    /** Hand-model time per frame: above [DETECT_WARN] ms it adds clearly audible delay. */
    const val DETECT_OK = 35f
    const val DETECT_WARN = 70f

    fun compute(diag: DiagState, lat: LatencyView, snap: AirSnapshot?, keysSelected: Boolean, now: Long): List<ReadyItem> {
        val out = ArrayList<ReadyItem>()
        val permOk = diag.permission == PermState.GRANTED || diag.permission == PermState.UNKNOWN && diag.firstFrameAtMs > 0
        out += ReadyItem(ReadyCheck.PERMISSION, when (diag.permission) {
            PermState.GRANTED -> ReadyLevel.OK
            PermState.DENIED_BLOCKED, PermState.DENIED_CAN_ASK -> ReadyLevel.BAD
            else -> if (permOk) ReadyLevel.OK else ReadyLevel.WAIT
        })
        val problems = DiagRules.problems(diag, now)
        val streaming = diag.firstFrameAtMs > 0 && now - diag.lastFrameAtMs <= DiagRules.NO_FRAME_MS
        out += ReadyItem(ReadyCheck.CAMERA, when {
            problems.any { it.blocking } && diag.permission == PermState.GRANTED -> ReadyLevel.BAD
            streaming && diag.model == ModelState.READY -> ReadyLevel.OK
            else -> ReadyLevel.WAIT
        })
        val light = if (streaming) LightingRules.assess(diag.luma, diag.contrast) else Lighting.UNKNOWN
        out += ReadyItem(ReadyCheck.LIGHT, when (light) {
            Lighting.GOOD -> ReadyLevel.OK
            Lighting.DIM, Lighting.FLAT, Lighting.BRIGHT -> ReadyLevel.WARN
            Lighting.DARK, Lighting.BLACK -> ReadyLevel.BAD
            Lighting.UNKNOWN -> ReadyLevel.WAIT
        }, diag.luma, diag.contrast, light)
        val seen = snap?.hands?.filter { !it.lost } ?: emptyList()
        val best = seen.maxOfOrNull { it.score } ?: 0f
        out += ReadyItem(ReadyCheck.HAND, when {
            !streaming -> ReadyLevel.WAIT
            seen.isEmpty() -> ReadyLevel.WARN
            else -> ReadyLevel.OK
        }, best, seen.size.toFloat())
        out += ReadyItem(ReadyCheck.SPEED, when {
            lat.frames < 2 -> ReadyLevel.WAIT
            lat.fps < FPS_WARN || lat.detectMs > DETECT_WARN -> ReadyLevel.BAD
            lat.fps < FPS_OK || lat.detectMs > DETECT_OK -> ReadyLevel.WARN
            else -> ReadyLevel.OK
        }, lat.fps, lat.detectMs)
        if (keysSelected) out += ReadyItem(ReadyCheck.KEYBOARD, when {
            snap == null -> ReadyLevel.WAIT
            snap.calib == CalibState.RUNNING -> ReadyLevel.WAIT
            snap.ready -> if (snap.calibInfo?.usedDefault == true) ReadyLevel.WARN else ReadyLevel.OK
            else -> ReadyLevel.BAD
        })
        return out
    }

    /** True when nothing is BAD or still WAITing: the person can play. */
    fun canPlay(items: List<ReadyItem>) = items.none { it.level == ReadyLevel.BAD || it.level == ReadyLevel.WAIT }
}
