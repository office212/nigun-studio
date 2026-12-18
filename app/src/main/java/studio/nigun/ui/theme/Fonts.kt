package studio.nigun.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import studio.nigun.R

/**
 * Bundled variable fonts (SIL Open Font License 1.1, see licenses/):
 *  - Heebo: interface and body text, Hebrew + Latin
 *  - Frank Ruhl Libre: display titles, a classic Hebrew serif
 */
@OptIn(ExperimentalTextApi::class)
object Fonts {
    private fun heebo(w: Int) = Font(R.font.heebo, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    private fun frank(w: Int) = Font(R.font.frank_ruhl_libre, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    val heebo = FontFamily(heebo(300), heebo(400), heebo(500), heebo(600), heebo(700), heebo(800))
    val frank = FontFamily(frank(400), frank(500), frank(600), frank(700), frank(900))

    fun install() {
        AppFonts.body = heebo
        AppFonts.display = frank
    }
}
