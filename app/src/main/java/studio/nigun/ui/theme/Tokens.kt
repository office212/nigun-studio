package studio.nigun.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * The one set of measures every screen uses: spacing steps, corner radii and touch sizes.
 * Work screens (studio, mixer, piano roll, sampler, hum, composer) are dense: panels with a thin
 * header strip and 8–12 dp gaps; play screens keep big targets. Never under 48 dp to touch.
 */
object Dim {
    /** spacing steps */
    val xs = 4.dp
    val s = 6.dp
    val m = 8.dp
    val l = 12.dp
    val xl = 16.dp
    /** screen edge padding */
    val gutter = 12.dp

    /** corner radii: chips and inner wells / buttons and panels / sheets and hero tiles */
    val rSmall = 8.dp
    val rMedium = 10.dp
    val rLarge = 14.dp

    /** minimum touch target; big play-screen buttons use [touchLarge] */
    val touch = 48.dp
    val touchLarge = 56.dp
    /** work toolbar height */
    val toolbar = 56.dp
}

object Shapes {
    val small = RoundedCornerShape(Dim.rSmall)
    val medium = RoundedCornerShape(Dim.rMedium)
    val large = RoundedCornerShape(Dim.rLarge)
}
