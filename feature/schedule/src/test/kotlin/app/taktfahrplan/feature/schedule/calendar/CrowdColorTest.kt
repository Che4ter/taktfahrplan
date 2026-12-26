package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.sessionColors
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val READABLE = 4.5f

@RunWith(RobolectricTestRunner::class)
class CrowdColorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun number_everyTopicInTheLight_isReadable() = checkContrast()

    @Test
    @Config(qualifiers = "night")
    fun number_everyTopicInTheDark_isReadable() = checkContrast()

    private fun checkContrast() {
        val failures = mutableListOf<String>()
        composeRule.setContent {
            TaktfahrplanTheme {
                val scheme = MaterialTheme.colorScheme
                val accents = SessionKind.entries.associate { it.name to sessionColors(it, null, ColorMode.Kind).accent } +
                    (Track.entries + null).associate { "track $it" to sessionColors(SessionKind.MainStage, it, ColorMode.Track).accent }
                accents.forEach { (name, accent) ->
                    listOf(1, 4, 30).forEach { count ->
                        val now = CrowdColors(accent, count, isPast = false, scheme)
                        val past = CrowdColors(accent, count, isPast = true, scheme)
                        listOf(now, past).forEach {
                            val contrast = minOf(contrastOf(it.number, it.bar), contrastOf(scheme.onSurfaceVariant, it.card))
                            if (contrast < READABLE) failures += "$name with $count: $contrast"
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

    @Test
    fun bar_moreEvents_isStronger() {
        composeRule.setContent {
            TaktfahrplanTheme {
                val scheme = MaterialTheme.colorScheme
                val accent = sessionColors(SessionKind.Tour, null, ColorMode.Kind).accent
                val bars = listOf(1, 3, 6).map { CrowdColors(accent, it, isPast = false, scheme).bar.compositeOver(Color.White).luminance() }
                check(bars == bars.sortedDescending() && bars.toSet().size == bars.size) { "The brightness is $bars" }
            }
        }
        composeRule.waitForIdle()
    }

    private fun contrastOf(text: Color, background: Color): Float {
        val (dark, light) = listOf(text.luminance(), background.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
