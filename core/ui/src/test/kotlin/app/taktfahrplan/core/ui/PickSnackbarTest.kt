package app.taktfahrplan.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PickSnackbarTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val shown = mutableListOf<PickChange>()
    private var undone = 0

    @Test
    fun pickSnackbar_screenLeft_countsAsShown() {
        val change = PickChange.Saved(1, PickState.Going)
        var isOnScreen by mutableStateOf(true)
        composeRule.setContent { if (isOnScreen) Host(change) }
        composeRule.onNodeWithText("Undo").assertIsDisplayed()

        isOnScreen = false
        composeRule.waitForIdle()
        assertEquals(listOf(change), shown)
    }

    @Test
    fun pickSnackbar_screenRotated_goesOn() {
        composeRule.setContent { Host(PickChange.Saved(1, PickState.Going)) }
        composeRule.onNodeWithText("Undo").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertEquals(emptyList<PickChange>(), shown)
    }

    @Test
    fun pickSnackbar_failedChange_saysSoWithoutUndo() {
        composeRule.setContent { Host(PickChange.Failed(1, canUndo = false)) }

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun pickSnackbar_otherEdits_areNamedAndCanBeUndone() {
        val texts = mapOf(
            PlanEdit.Dismissed to "Dismissed",
            PlanEdit.ShownAgain to "Shown again",
            PlanEdit.OwnSaved to "Entry saved",
            PlanEdit.OwnDeleted to "Entry deleted",
            PlanEdit.Watched to "Marked as watched",
            PlanEdit.NotWatched to "No longer marked as watched",
        )
        var change by mutableStateOf<PickChange?>(null)
        composeRule.setContent { Host(change) }

        texts.entries.forEachIndexed { index, (edit, text) ->
            change = PickChange.Edited(index + 1, edit)
            composeRule.waitForIdle()
            composeRule.onNodeWithText(text).assertIsDisplayed()
            composeRule.onNodeWithText("Undo").assertIsDisplayed()
        }
    }

    @Test
    fun pickSnackbar_failedUndo_offersItAgain() {
        composeRule.setContent { Host(PickChange.Failed(1, canUndo = true)) }

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
    }

    @Test
    fun pickSnackbar_closedOverAnotherScreen_goesOnThere() {
        val change = PickChange.Saved(1, PickState.Going)
        val changes = MutableStateFlow<PickChange?>(change)
        val report = PickReport(changes, undo = { undone++; changes.value = null }, onShown = shown::add)
        var isSheetOpen by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalPickMessages provides remember { PickMessages() }) {
                Column {
                    Host(change = null)
                    if (isSheetOpen) Host(change, report)
                }
            }
        }
        composeRule.onNodeWithText("Undo").assertIsDisplayed()

        isSheetOpen = false
        composeRule.waitForIdle()
        assertEquals(emptyList<PickChange>(), shown)
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        assertEquals(1, undone)
        composeRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun pickSnackbar_closedOverAnOpenSheet_waitsUntilThatIsClosed() {
        val change = PickChange.Saved(1, PickState.Going)
        val report = PickReport(MutableStateFlow(change), undo = {}, onShown = shown::add)
        val messages = PickMessages().apply { openSheets = 1 }
        var isEventOpen by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalPickMessages provides messages) {
                Column {
                    Host(change = null)
                    if (isEventOpen) Host(change, report)
                }
            }
        }
        isEventOpen = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Undo").assertDoesNotExist()

        composeRule.runOnIdle { messages.openSheets = 0 }

        composeRule.onNodeWithText("Undo").assertIsDisplayed()
    }

    @Test
    fun pickSnackbar_closedAndTimeIsUp_countsAsShown() {
        val change = PickChange.Saved(1, PickState.Going)
        val report = PickReport(flowOf(change), undo = { undone++ }, onShown = shown::add)
        var isSheetOpen by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalPickMessages provides remember { PickMessages() }) {
                Column {
                    Host(change = null)
                    if (isSheetOpen) Host(change, report)
                }
            }
        }
        isSheetOpen = false
        composeRule.waitForIdle()

        composeRule.mainClock.advanceTimeBy(10_000)

        assertEquals(listOf<PickChange>(change), shown)
    }

    /** The system setting for how long a message stays that can be tapped. */
    @Test
    fun pickSnackbar_visitorNeedsTime_staysAsLongAsTheSystemSays() {
        val system = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ) = if (containsControls) 120_000L else originalTimeoutMillis
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides system) { Host(PickChange.Saved(1, PickState.Going)) }
        }

        composeRule.mainClock.advanceTimeBy(110_000)
        composeRule.onNodeWithText("Undo").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(15_000)
        composeRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun pickSnackbar_screenBehindComesTooLate_isNoLongerShown() {
        val change = PickChange.Saved(1, PickState.Going)
        val report = PickReport(flowOf(change), undo = { undone++ }, onShown = shown::add)
        val time = TestTimeSource()
        var isSheetOpen by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalPickMessages provides remember { PickMessages(time) }) {
                if (isSheetOpen) Host(change, report)
                var isBelowOpen by remember { mutableStateOf(false) }
                LaunchedEffect(isSheetOpen) {
                    if (isSheetOpen) return@LaunchedEffect
                    time += 11.seconds
                    isBelowOpen = true
                }
                if (isBelowOpen) Host(change = null)
            }
        }
        isSheetOpen = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Undo").assertDoesNotExist()
        assertEquals(listOf<PickChange>(change), shown)
    }

    @Composable
    private fun Host(change: PickChange?, report: PickReport? = null) = TaktfahrplanTheme {
        PickSnackbarHost(change, onUndo = { undone++ }, onShown = shown::add, report = report)
    }
}
