package app.taktfahrplan.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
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
            PlanEdit.Resolved to "Conflict resolved",
            PlanEdit.Dismissed to "Dismissed",
            PlanEdit.ShownAgain to "Shown again",
            PlanEdit.OwnSaved to "Entry saved",
            PlanEdit.OwnDeleted to "Entry deleted",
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

    @Composable
    private fun Host(change: PickChange?) = TaktfahrplanTheme {
        PickSnackbarHost(change, onUndo = { undone++ }, onShown = shown::add)
    }
}
