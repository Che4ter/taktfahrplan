package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1400dp-420dpi")
class SessionRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val talk = SessionRowState(
        title = "Key Knowledge for Model Citizens (Lockpicking)",
        speakers = "Cameron, mh, Ray",
        timeText = "14:20 to 15:00",
        placeText = "distribute · B7",
        languages = listOf("en"),
        kind = SessionKind.MainStage,
        track = Track.Hardware,
        colorMode = ColorMode.Kind,
        pick = null,
        recordingPlanned = true,
        repeatHint = null,
        cancelled = false,
    )

    private val moved = UnseenChange(
        change = PlanChange.Moved(
            id = SessionId("talk"),
            title = "",
            oldStart = Instant.parse("2026-12-27T13:00:00+01:00"),
            oldEnd = Instant.parse("2026-12-27T13:40:00+01:00"),
            newStart = Instant.parse("2026-12-27T14:20:00+01:00"),
            newEnd = Instant.parse("2026-12-27T15:00:00+01:00"),
            place = null,
        ),
        oldRoom = null,
    )

    private val samples = listOf(
        talk,
        talk.copy(
            title = "Celestial navigation with lots of math",
            speakers = "Trammell Hudson",
            pick = PickState.Going,
            recordingPlanned = false,
            change = moved,
        ),
        talk.copy(
            title = "3D-Wackelkarten & Moiré zum Selbermachen",
            isNew = true,
            speakers = null,
            placeText = "B4/1_Workshop Space 2 · East foyer",
            languages = listOf("de", "en"),
            kind = SessionKind.Workshop,
            track = null,
            pick = PickState.Maybe,
            repeatHint = "Also on Mon 13:00",
        ),
        talk.copy(
            title = "CDC Assemblies Intro",
            isNew = true,
            speakers = null,
            placeText = "CDC Square · A1",
            kind = SessionKind.Community,
            track = null,
            pick = PickState.WatchLater,
        ),
        talk.copy(
            title = "Morning Yoga",
            speakers = null,
            placeText = "Location not set",
            languages = emptyList(),
            kind = SessionKind.SelfOrganized,
            track = null,
            pick = PickState.Going,
            cancelled = true,
        ),
        talk.copy(
            title = "The evolution of Access & Censorship",
            speakers = "willscott",
            track = Track.Society,
            colorMode = ColorMode.Track,
            turnedDown = true,
        ),
    )

    @Test
    fun sessionRow_title_isInTheLanguageOfTheEvent() {
        composeRule.setContent { TaktfahrplanTheme { SessionRow(talk, onClick = {}, onPick = {}, onSetPick = {}) } }

        val title = composeRule.onNodeWithText(talk.title, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single()
        assertEquals(listOf("en"), title.spanStyles.mapNotNull { it.item.localeList?.single()?.language })
    }

    @Test
    fun sessionRow_light() = captureSamples()

    @Test
    @Config(qualifiers = "+night")
    fun sessionRow_dark() = captureSamples()

    @Test
    @Config(qualifiers = "+h2600dp", fontScale = 2f)
    fun sessionRow_fontScale200() = captureSamples()

    @Test
    fun sessionRow_rowAndPick_areSeparateTargets() {
        var opened = 0
        var picked = 0
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk, onClick = { opened++ }, onPick = { picked++ }, onSetPick = {}) }
        }

        composeRule.onNodeWithText(talk.title).performClick()
        assertEquals(1 to 0, opened to picked)

        composeRule.onNodeWithContentDescription("Plan “${talk.title}”")
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1 to 1, opened to picked)
    }

    @Test
    fun sessionRow_lead_isReadBeforeTheTime() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk, onClick = {}, onPick = {}, onSetPick = {}, lead = { Text("Leave in 6 min") }) }
        }

        val texts = composeRule.onNodeWithText(talk.title).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertEquals(listOf(talk.title, talk.speakers, "Leave in 6 min"), texts.take(3))
    }

    @Test
    fun sessionRow_new_saysSoAfterTheTitle() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(isNew = true), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        val texts = composeRule.onNodeWithText(talk.title).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertEquals(listOf(talk.title, "New"), texts.take(2))
    }

    @Test
    fun sessionRow_screenReader_hearsThePlaceWithACommaAndTheKind() {
        composeRule.setContent { TaktfahrplanTheme { SessionRow(talk, onClick = {}, onPick = {}, onSetPick = {}) } }

        composeRule.onNodeWithContentDescription("14:20 to 15:00, distribute, B7, EN, Main stage", useUnmergedTree = true).assertExists()
    }

    /** All in one description, because a screen reader leaves out the icon inside a line that has its own. */
    @Test
    fun sessionRow_screenReader_hearsThatItIsNotRecorded() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(recordingPlanned = false), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        composeRule.onNodeWithContentDescription("14:20 to 15:00, distribute, B7, EN, Main stage, Not recorded", useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun sessionRow_kind_isInTheTileOnly_andTheLanguageNeverAloneOnALine() {
        composeRule.setContent { TaktfahrplanTheme { SessionRow(talk, onClick = {}, onPick = {}, onSetPick = {}) } }

        val texts = composeRule.onNodeWithText(talk.title).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertEquals(listOf(talk.title, talk.speakers, "14:20 to 15:00 · distribute · B7\u00A0·\u00A0EN"), texts)
    }

    @Test
    fun sessionRow_severalLanguages_stayTogetherOnALine() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(languages = listOf("de", "en")), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        composeRule.onNodeWithText(talk.title).assert(hasText("B7\u00A0·\u00A0DE,\u00A0EN", substring = true))
        composeRule.onNodeWithContentDescription("14:20 to 15:00, distribute, B7, DE, EN, Main stage", useUnmergedTree = true).assertExists()
    }

    @Test
    fun sessionRow_coloursByTrack_namesTheTrack() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(colorMode = ColorMode.Track), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        composeRule.onNodeWithText(talk.title).assert(hasText("Hardware", substring = true))
    }

    @Test
    fun sessionRow_noLanguage_saysSo() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(languages = emptyList()), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        composeRule.onNodeWithText(talk.title).assert(hasText("Language not set", substring = true))
    }

    @Test
    fun sessionRow_everyPickState_isDescribed() {
        composeRule.setContent {
            TaktfahrplanTheme {
                Column {
                    (PickState.entries + null).forEach { SessionRow(talk.copy(title = "$it", pick = it), {}, {}, {}) }
                }
            }
        }

        fun assertPick(title: String, matcher: SemanticsMatcher) =
            composeRule.onNodeWithContentDescription("Plan “$title”").assert(matcher)
        assertPick("Going", hasStateDescription("Going"))
        assertPick("Maybe", hasStateDescription("Maybe"))
        assertPick("WatchLater", hasStateDescription("Watch later"))
        assertPick("null", hasStateDescription("Not planned"))
    }

    @Test
    fun sessionRow_notRecordedOutsideMainStage_showsNoCamera() {
        composeRule.setContent {
            TaktfahrplanTheme {
                Column {
                    SessionRow(talk.copy(kind = SessionKind.Workshop, recordingPlanned = false), {}, {}, {})
                }
            }
        }

        composeRule.onNodeWithContentDescription("Not recorded", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun sessionRow_cancelled_saysSoInText() {
        composeRule.setContent {
            TaktfahrplanTheme { SessionRow(talk.copy(cancelled = true), onClick = {}, onPick = {}, onSetPick = {}) }
        }

        composeRule.onNodeWithText(talk.title).assert(hasText("Cancelled"))
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun captureSamples() {
        composeRule.setContent { TaktfahrplanTheme { SampleList() } }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }

    @Composable
    private fun SampleList() {
        Column(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            samples.forEach { SessionRow(it, onClick = {}, onPick = {}, onSetPick = {}) }
        }
    }
}
