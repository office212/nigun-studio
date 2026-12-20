package studio.nigun.audio

import studio.nigun.R

/**
 * The reverb send's space (MasterParam.BUS_A_TYPE). 1-4 are measured rooms played by convolution
 * (CC BY 4.0, credits in the About screen), 5 a generated plate, 0 the original algorithmic reverb.
 * A measured space loads in the background the first time it is chosen (about 5 ms of work, 0.6-2.2
 * MB of memory); the classic reverb plays until it is ready, so the reverb is never missing.
 * [labelRes]/[descRes]: short name and a one-line explanation for a picker.
 */
enum class ReverbSpace(val id: Int, val labelRes: Int, val descRes: Int, val decaySeconds: Float) {
    CLASSIC(0, R.string.sp_classic, R.string.sp_classic_desc, 3.3f),
    ROOM(1, R.string.sp_room, R.string.sp_room_desc, 0.6f),
    SMALL_HALL(2, R.string.sp_small_hall, R.string.sp_small_hall_desc, 1.3f),
    WEDDING_HALL(3, R.string.sp_wedding_hall, R.string.sp_wedding_hall_desc, 1.5f),
    /** A stone chapel standing in for a synagogue: no measured synagogue with a clean licence exists. */
    SYNAGOGUE(4, R.string.sp_stone, R.string.sp_stone_desc, 2.4f),
    PLATE(5, R.string.sp_plate, R.string.sp_plate_desc, 2.0f);

    companion object {
        /** The default of a new project (MasterParam.BUS_A_TYPE's default). */
        val DEFAULT = SMALL_HALL
        fun of(value: Float): ReverbSpace = entries.firstOrNull { it.id == Math.round(value) } ?: DEFAULT
    }
}
