package app.taktfahrplan.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.DarkMode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val TEXT_CONTRAST = 4.5

@RunWith(RobolectricTestRunner::class)
class SessionColorsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sessionColors_everyKindAndTrack_meetContrast() {
        val combinations = SessionKind.entries.flatMap { kind ->
            (Track.entries + null).flatMap { track -> ColorMode.entries.map { Triple(kind, track, it) } }
        }
        val colors = mutableMapOf<String, SessionColors>()
        composeRule.setContent {
            listOf(false, true).forEach { dark ->
                DeviceConfigurationOverride(DeviceConfigurationOverride.DarkMode(dark)) {
                    TaktfahrplanTheme {
                        combinations.forEach { (kind, track, mode) ->
                            colors["$kind $track $mode dark=$dark"] = sessionColors(session(kind, track), mode)
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(combinations.size * 2, colors.size)
        colors.forEach { (name, it) ->
            assertContrast(name, it.onContainer, it.container)
            assertContrast(name, it.onContainerVariant, it.container)
        }
    }

    @Test
    fun sessionColors_trackMode_followTheTrack() {
        lateinit var security: SessionColors
        lateinit var art: SessionColors
        lateinit var artWorkshop: SessionColors
        composeRule.setContent {
            TaktfahrplanTheme {
                security = sessionColors(session(SessionKind.MainStage, Track.Security), ColorMode.Track)
                art = sessionColors(session(SessionKind.MainStage, Track.Art), ColorMode.Track)
                artWorkshop = sessionColors(session(SessionKind.Workshop, Track.Art), ColorMode.Track)
            }
        }
        composeRule.waitForIdle()

        assertNotEquals(security, art)
        assertEquals(art, artWorkshop)
    }

    @Test
    fun sessionIcon_everyKindAndTrack_isDistinct() {
        val kinds = SessionKind.entries.map { sessionIcon(it, track = null, ColorMode.Kind) }
        val tracks = Track.entries.map { sessionIcon(SessionKind.MainStage, it, ColorMode.Track) }

        assertEquals(SessionKind.entries.size, kinds.toSet().size)
        assertEquals(Track.entries.size, tracks.toSet().size)
    }

    @Test
    fun sessionIcon_trackModeWithoutTrack_fallsBackToKind() {
        assertEquals(
            sessionIcon(SessionKind.Tour, track = null, ColorMode.Kind),
            sessionIcon(SessionKind.Tour, track = null, ColorMode.Track),
        )
    }

    private fun assertContrast(name: String, text: Color, background: Color) {
        val (darker, lighter) = listOf(text.luminance(), background.luminance()).sorted()
        val contrast = (lighter + 0.05) / (darker + 0.05)
        assertTrue("$name has contrast $contrast", contrast >= TEXT_CONTRAST)
    }
}
