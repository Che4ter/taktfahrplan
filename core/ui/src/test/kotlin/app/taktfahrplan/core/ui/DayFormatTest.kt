package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class DayFormatTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Half past midnight in Berlin. */
    private val night = Instant.parse("2026-12-27T23:30:00Z")

    @Test
    fun dayTexts_english_readNaturally() {
        assertEquals(listOf("Monday, December 28", "Mon"), textsOf(night))
    }

    @Test
    @Config(qualifiers = "de")
    fun dayTexts_german_readNaturally() {
        assertEquals(listOf("Montag, 28. Dezember", "Mo"), textsOf(night))
    }

    private fun textsOf(instant: Instant): List<String> {
        lateinit var result: List<String>
        composeRule.setContent { result = texts(instant) }
        composeRule.waitForIdle()
        return result
    }

    @Composable
    private fun texts(instant: Instant) = listOf(dayText(instant), weekdayText(instant))
}
