package app.taktfahrplan.feature.plan

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h900dp-420dpi")
class PlanScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val talk = session("talk", "28T14:20", "28T15:00", SessionKind.MainStage, "Celestial navigation with lots of math")
        .copy(speakers = listOf("Trammell Hudson"))
    private val content = PlanUiState.Content(
        days = listOf(
            PlanDay(
                start = CongressDay.Day1.start,
                isPast = true,
                events = listOf(PlannedEvent(session("opening", title = "Opening"), fork, PickState.Going)),
            ),
            PlanDay(
                start = CongressDay.Day2.start,
                isPast = false,
                events = listOf(
                    PlannedEvent(talk, fork, PickState.Going),
                    PlannedEvent(session("yoga", "28T16:00", "28T17:00", title = "Morning Yoga"), fork, PickState.Maybe),
                    PlannedEvent(
                        session("gone", "28T20:00", "28T21:00", SessionKind.Community, "CDC Assemblies Intro").copy(cancelled = true),
                        fork,
                        PickState.Going,
                    ),
                ),
            ),
        ),
        watchLater = listOf(
            PlannedEvent(
                session("later", "29T11:00", "29T12:00", SessionKind.MainStage, "Lessons learned").copy(recordingPlanned = true),
                fork,
                PickState.WatchLater,
            ),
        ),
        colorMode = ColorMode.Kind,
        lastChange = null,
    )

    @Test
    fun planScreen_light() = capture(content)

    @Test
    @Config(qualifiers = "+night")
    fun planScreen_dark() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h1600dp-420dpi", fontScale = 2f)
    fun planScreen_fontScale200() = capture(content)

    @Test
    fun planScreen_empty() = capture(content.copy(days = emptyList(), watchLater = emptyList()))

    @Test
    fun planScreen_pastDay_opensAndCloses() {
        show(content)
        composeRule.onNodeWithText("Opening").assertDoesNotExist()

        composeRule.onNodeWithText("1 event").assert(hasStateDescription("Collapsed")).performClick()
        composeRule.onNodeWithText("Opening").assertIsDisplayed()

        composeRule.onNodeWithText("1 event").assert(hasStateDescription("Expanded")).performClick()
        composeRule.onNodeWithText("Opening").assertDoesNotExist()
    }

    @Test
    fun planScreen_rowAndStar_openAndRemove() {
        val opened = mutableListOf<SessionId>()
        val removed = mutableListOf<SessionId>()
        show(content, onRemovePick = removed::add, onOpenSession = opened::add)

        composeRule.onNodeWithText(talk.title).performClick()
        composeRule.onNodeWithContentDescription("Plan “${talk.title}”").performClick()
        assertEquals(listOf(talk.id), opened)
        assertEquals(listOf(talk.id), removed)
    }

    @Test
    fun planScreen_removed_offersUndo() {
        var undone = 0
        show(content.copy(lastChange = PickChange.Saved(1, state = null)), onUndo = { undone++ })

        composeRule.onNodeWithText("Removed from your plan").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
    }

    @Test
    fun planScreen_notSaved_saysSo() {
        show(content.copy(lastChange = PickChange.Failed(1, canUndo = false)))

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h400dp-420dpi")
    fun planScreen_restored_keepsPositionAndOpenDays() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { TaktfahrplanTheme { PlanScreen(content, {}, {}, {}, {}, {}) } }
        composeRule.onNodeWithText("1 event").performClick()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Lessons learned").assertIsDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        composeRule.onNodeWithText("Opening").assertIsDisplayed()
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(uiState: PlanUiState) {
        show(uiState)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }

    private fun show(
        uiState: PlanUiState,
        onRemovePick: (SessionId) -> Unit = {},
        onUndo: () -> Unit = {},
        onOpenSession: (SessionId) -> Unit = {},
    ) = composeRule.setContent {
        TaktfahrplanTheme { PlanScreen(uiState, onRemovePick, onUndo, onChangeShown = {}, onOpenSession, onOpenSettings = {}) }
    }
}
