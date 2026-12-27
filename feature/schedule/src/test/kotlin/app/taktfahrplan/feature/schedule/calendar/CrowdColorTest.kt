package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.ColorScheme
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

/** For shapes without text. */
private const val VISIBLE = 3f

@RunWith(RobolectricTestRunner::class)
class CrowdColorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun number_everyTopicInTheLight_isReadable() = checkContrast()

    @Test
    @Config(qualifiers = "night")
    fun number_everyTopicInTheDark_isReadable() = checkContrast()

    @Test
    fun bar_everyTopicInTheLight_standsOut() = checkBars()

    @Test
    @Config(qualifiers = "night")
    fun bar_everyTopicInTheDark_standsOut() = checkBars()

    private fun checkBars() = check { scheme, accent -> contrastOf(barColor(accent, scheme), scheme.surface).takeIf { it < VISIBLE } }

    private fun checkContrast() = check { scheme, accent ->
        listOf(1, 4, 30).flatMap { count -> listOf(false, true).map { CrowdColors(accent, count, isPast = it, scheme) } }
            .minOf { minOf(contrastOf(it.number, it.bar), contrastOf(scheme.onSurfaceVariant, it.card)) }
            .takeIf { it < READABLE }
    }

    /** Runs [problem] for the accent of every kind and track. It returns a contrast that is too low. */
    private fun check(problem: (ColorScheme, Color) -> Float?) {
        val failures = mutableListOf<String>()
        composeRule.setContent {
            TaktfahrplanTheme {
                val scheme = MaterialTheme.colorScheme
                val accents = SessionKind.entries.associate { it.name to sessionColors(it, null, ColorMode.Kind).accent } +
                    (Track.entries + null).associate { "track $it" to sessionColors(SessionKind.MainStage, it, ColorMode.Track).accent }
                accents.forEach { (name, accent) -> problem(scheme, accent)?.let { failures += "$name: $it" } }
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
