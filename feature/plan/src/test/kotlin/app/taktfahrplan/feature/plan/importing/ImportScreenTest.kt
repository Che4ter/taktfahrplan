package app.taktfahrplan.feature.plan.importing

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.taktfahrplan.core.data.ImportedPicks
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.feature.plan.berlin
import app.taktfahrplan.feature.plan.fork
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
class ImportScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val content = ImportUiState.Content(
        rows = listOf(
            row("lessons", "Lessons learned", "27T11:00", "27T11:40"),
            row("planned", "Morning Yoga", "27T16:00", "27T17:00", planned = PickState.Going),
            row("math", "Celestial navigation with lots of math and a title that needs a second line", "28T14:20", "28T15:00"),
            row("lego", "Lego for grown-ups", "29T20:00", "29T21:00", isSelected = false).copy(room = null, locationText = null),
        ),
        missing = listOf("CDC Assemblies Intro", "Schicht am Einlass"),
        omitted = 0,
        state = PickState.Maybe,
        progress = ImportProgress.Choosing,
    )

    /** Only what is selected matters. */
    private val watchLater = content.copy(
        rows = content.rows.map { if (it.id.value in listOf("math", "lego")) it.copy(recordingPlanned = false) else it },
        state = PickState.WatchLater,
    )

    private fun row(
        id: String,
        title: String,
        start: String,
        end: String,
        planned: PickState? = null,
        isSelected: Boolean = planned == null,
    ) = ImportRow(SessionId(id), title, berlin(start), berlin(end), fork, locationText = null, recordingPlanned = true, planned, isSelected)

    @Test
    fun importScreen_light() = capture(content)

    @Test
    @Config(qualifiers = "+de-night")
    fun importScreen_germanDark() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h1600dp-420dpi", fontScale = 2f)
    fun importScreen_fontScale200() = capture(content.copy(omitted = 7))

    @Test
    @Config(qualifiers = "+de")
    fun importScreen_nothingShared_namesWhatWorks() {
        capture(ImportUiState.NothingShared)

        listOf("«Als Text teilen»", "JSON").forEach {
            composeRule.onNodeWithText(it, substring = true).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "+de")
    fun importScreen_textTooLong_namesTheLimit() {
        capture(ImportUiState.TooLong)

        composeRule.onNodeWithText("Das ist zu lang zum Übernehmen. Auf einmal gehen höchstens 500 Events.").assertIsDisplayed()
        composeRule.onNodeWithText("Verstanden").assertIsDisplayed()
    }

    @Test
    fun importScreen_offline() = capture(ImportUiState.Offline(SyncError.Offline, retrying = false))

    @Test
    fun importScreen_onlyPlannedAndMissing_hasNothingToConfirm() {
        show(content.copy(rows = content.rows.filter { it.planned != null }))

        composeRule.onNodeWithText("1 event found").assertIsDisplayed()
        composeRule.onNodeWithText("Import 0").assertDoesNotExist()
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
    }

    @Test
    fun importScreen_rows_changeTheSelection() {
        val changes = mutableListOf<Pair<String, Boolean>>()
        show(content, onSelect = { id, isSelected -> changes += id.value to isSelected })

        composeRule.onNodeWithText("Lessons learned").assertIsOn().performClick()
        composeRule.onNodeWithText("Lego for grown-ups").assertIsOff().performClick()
        composeRule.onNodeWithText("Morning Yoga").assertHasNoClickAction()
        composeRule.onNode(hasText("Morning Yoga") and hasText("Already in your plan as “Going”")).assertIsDisplayed()
        assertEquals(listOf("lessons" to false, "lego" to true), changes)
    }

    @Test
    fun importScreen_choice_saysWhatRemindersAreFor() {
        show(content)

        composeRule.onNodeWithText("You are only reminded of what you mark as “Going”.").assertIsDisplayed()
    }

    @Test
    fun importScreen_stateAndConfirm_areReported() {
        val states = mutableListOf<PickState>()
        var imports = 0
        show(content, onSetState = states::add, onImport = { imports++ })

        composeRule.onNodeWithText("Maybe").assertIsSelected()
        composeRule.onNodeWithText("Watch later").performClick()
        composeRule.onNodeWithText("Import 2").assertIsEnabled().performClick()
        assertEquals(listOf(PickState.WatchLater), states)
        assertEquals(1, imports)
    }

    @Test
    @Config(qualifiers = "+de")
    fun importScreen_watchLaterWithoutRecording() = capture(watchLater)

    @Test
    fun importScreen_watchLaterWithoutRecording_saysWhatBecomesOfThem() {
        show(watchLater)
        composeRule.onNodeWithText("1 event will not be recorded, so it is imported as “Maybe”.").assertIsDisplayed()
    }

    @Test
    fun importScreen_nothingSelected_cannotConfirm() {
        show(content.copy(rows = content.rows.map { it.copy(isSelected = false) }))
        composeRule.onNodeWithText("Import 0").assertIsNotEnabled()
    }

    @Test
    fun importScreen_running_cannotConfirmAgain() {
        show(content.copy(progress = ImportProgress.Running))
        composeRule.onNodeWithText("Import 2").assertIsNotEnabled()
    }

    @Test
    fun importScreen_failed_saysSo() {
        show(content.copy(progress = ImportProgress.Failed))

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Import 2").assertIsEnabled()
    }

    @Test
    fun importScreen_longList_reachesTheMissingOnes() {
        val rows = List(100) { row("$it", "Talk $it", "27T11:00", "27T11:40") }
        show(content.copy(rows = rows, missing = listOf("Twice", "Twice")))

        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("2 not found"))
        composeRule.onNodeWithText("2 not found").assertIsDisplayed()
    }

    @Test
    fun importScreen_messages_offerAWayOn() {
        var backs = 0
        var retries = 0
        show(ImportUiState.Offline(SyncError.Offline, retrying = false), onRetry = { retries++ }, onBack = { backs++ })

        composeRule.onNodeWithText("Try again").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1 to 1, retries to backs)
    }

    @Test
    fun importedPicksSnackbar_import_saysHowMany() {
        composeRule.setContent {
            Snackbar(ImportedPicks(1, count = 23, undoFailed = false))
        }
        composeRule.onNodeWithText("23 events imported").assertIsDisplayed()
    }

    @Test
    fun importedPicksSnackbar_undoFailed_offersItAgain() {
        var undone = 0
        composeRule.setContent {
            Snackbar(ImportedPicks(2, count = 23, undoFailed = true), onUndo = { undone++ })
        }
        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
    }

    @Test
    fun importedPicksSnackbar_coveredMeanwhile_comesBackForItsWholeTime() {
        var isCovered by mutableStateOf(false)
        var timesShown = 0
        composeRule.setContent {
            Snackbar(ImportedPicks(1, count = 23, undoFailed = false), onShown = { timesShown++ }, isCovered = isCovered)
        }
        composeRule.onNodeWithText("23 events imported").assertIsDisplayed()

        isCovered = true
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(11_000)
        composeRule.onNodeWithText("23 events imported").assertDoesNotExist()
        assertEquals(0, timesShown)

        isCovered = false
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(9_000)
        composeRule.onNodeWithText("23 events imported").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(2_000)
        assertEquals(1, timesShown)
    }

    @Composable
    private fun Snackbar(
        lastImport: ImportedPicks,
        onUndo: () -> Unit = {},
        onShown: () -> Unit = {},
        isCovered: Boolean = false,
    ) = TaktfahrplanTheme {
        val hostState = remember { SnackbarHostState() }
        SnackbarHost(hostState)
        ImportedPicksSnackbar(lastImport, onUndo, onShown = { onShown() }, hostState, isCovered)
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(uiState: ImportUiState) {
        show(uiState)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }

    private fun show(
        uiState: ImportUiState,
        onSelect: (SessionId, Boolean) -> Unit = { _, _ -> },
        onSetState: (PickState) -> Unit = {},
        onImport: () -> Unit = {},
        onRetry: () -> Unit = {},
        onBack: () -> Unit = {},
    ) = composeRule.setContent {
        TaktfahrplanTheme { ImportScreen(uiState, onSelect, onSetState, onImport, onFailureShown = {}, onRetry, onBack) }
    }
}
