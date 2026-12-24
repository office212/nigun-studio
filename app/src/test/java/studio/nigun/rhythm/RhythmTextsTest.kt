package studio.nigun.rhythm

import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.R

/** The number of rhythms in the app's texts is the library's (they said 270 long after it had 272). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RhythmTextsTest {
    @Test fun theTextsCountTheLibrary() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        for (lang in listOf("en", "he")) {
            val c = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) })
            for (id in listOf(R.string.pf_all_rhythms, R.string.hint_RHYTHMS)) {
                val text = c.getString(id)
                assertEquals("$lang: $text", RhythmLibrary.builtIn.size.toString(), Regex("\\d+").find(text)?.value)
            }
        }
    }
}
