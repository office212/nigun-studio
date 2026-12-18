package studio.nigun.camera

import kotlin.math.hypot

/** MediaPipe hand landmark indices. */
object Lm {
    const val WRIST = 0
    const val THUMB_MCP = 2
    const val THUMB_TIP = 4
    const val INDEX_MCP = 5
    const val INDEX_TIP = 8
    const val MIDDLE_MCP = 9
    const val MIDDLE_TIP = 12
    const val RING_MCP = 13
    const val RING_TIP = 16
    const val PINKY_MCP = 17
    const val PINKY_TIP = 20
    const val COUNT = 21

    val TIPS = intArrayOf(THUMB_TIP, INDEX_TIP, MIDDLE_TIP, RING_TIP, PINKY_TIP)
    /** Knuckle of each finger, same order as [TIPS]. */
    val KNUCKLES = intArrayOf(THUMB_MCP, INDEX_MCP, MIDDLE_MCP, RING_MCP, PINKY_MCP)

    /** Bones for drawing the skeleton. */
    val BONES = intArrayOf(
        0, 1, 1, 2, 2, 3, 3, 4, 0, 5, 5, 6, 6, 7, 7, 8, 5, 9, 9, 10, 10, 11, 11, 12,
        9, 13, 13, 14, 14, 15, 15, 16, 13, 17, 0, 17, 17, 18, 18, 19, 19, 20,
    )
}

/**
 * One detected hand in one frame. [xy] holds 21 (x, y) pairs normalised to the upright,
 * display-oriented (and for the front camera mirrored) image: x in 0..1 across the width,
 * y in 0..1 down the height. [score] is the detector's confidence for this hand.
 */
class HandObs(val xy: FloatArray, val score: Float) {
    init { require(xy.size == Lm.COUNT * 2) }
}

/**
 * Hands seen in one camera frame. [tNanos] is the frame's capture time; [aspect] is image
 * width / height, used to measure distances in "image height" units so they do not depend on
 * orientation.
 */
class HandFrame(val tNanos: Long, val hands: List<HandObs>, val aspect: Float = 0.75f)

/**
 * A hand followed across frames in a fixed slot (0 or 1), with smoothed landmarks and their
 * per-frame velocity. Positions are normalised image coordinates; distances and velocities are
 * in image-height units (x is scaled by the aspect ratio).
 */
class TrackedHand(val slot: Int) {
    val xy = FloatArray(Lm.COUNT * 2)
    val prev = FloatArray(Lm.COUNT * 2)
    var aspect = 0.75f
    var score = 0f
    var lastSeenNanos = Long.MIN_VALUE
    var dtSec = 0f
    var active = false
    /** True while the hand has been missing for longer than the loss timeout. */
    var lost = true
    /** Hand size: wrist to middle-finger knuckle, in image-height units (smoothed). */
    var size = 0.1f
    /** Frames since (re)acquired; velocities are valid from the second frame. */
    var frames = 0

    fun x(i: Int) = xy[i * 2]
    fun y(i: Int) = xy[i * 2 + 1]
    /** Vertical velocity of landmark [i], image heights per second (positive = moving down). */
    fun vy(i: Int): Float = if (frames < 2 || dtSec <= 0f) 0f else (xy[i * 2 + 1] - prev[i * 2 + 1]) / dtSec
    fun vx(i: Int): Float = if (frames < 2 || dtSec <= 0f) 0f else (xy[i * 2] - prev[i * 2]) * aspect / dtSec
    fun dist(a: Int, b: Int): Float = hypot((x(a) - x(b)) * aspect, y(a) - y(b))
    fun rawSize(): Float = dist(Lm.WRIST, Lm.MIDDLE_MCP).coerceAtLeast(0.01f)

    /** Average fingertip-to-wrist distance over palm size: about 1 for a fist, about 2 for an open hand. */
    fun openness(): Float {
        var s = 0f
        for (t in intArrayOf(Lm.INDEX_TIP, Lm.MIDDLE_TIP, Lm.RING_TIP, Lm.PINKY_TIP)) s += dist(t, Lm.WRIST)
        return s / 4f / rawSize()
    }
}
