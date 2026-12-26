package app.taktfahrplan.feature.plan

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.WalkingTimes
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val talk = session("talk", "27T14:00", "27T15:00", SessionKind.MainStage, "Lessons learned")
    private val film = session("film", "27T14:30", "27T15:30", title = "Film")

    private val schedule = FakeScheduleRepository(listOf(talk, film), mapOf(fork.id to fork))
    private val plan = FakePlanRepository(schedule)

    private fun viewModelWithConflict(): PlanViewModel {
        runBlocking { listOf(talk, film).forEach { plan.setPick(it.id, PickState.Going) } }
        return PlanViewModel(
            savedState = SavedStateHandle(),
            scheduleRepository = schedule,
            planRepository = plan,
            settingsRepository = FakeSettingsRepository(),
            walkingTimes = { WalkingTimes(emptyMap()) },
            clock = FakeClock(),
        )
    }

    @Test
    fun planRoute_undoFails_canBeTriedAgain() {
        val viewModel = viewModelWithConflict()
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = {}) }
        }
        composeRule.waitUntil { viewModel.conflicts() == 1 }
        composeRule.onNodeWithText("Apply").performScrollTo().performClick()
        composeRule.waitUntil { viewModel.conflicts() == 0 }

        plan.failing = true
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { composeRule.onAllNodesWithText("Could not be saved").fetchSemanticsNodes().isNotEmpty() }

        plan.failing = false
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { viewModel.conflicts() == 1 }
    }

    @Test
    fun planRoute_applyAndUndo_changeThePlan() {
        val viewModel = viewModelWithConflict()
        var settingsOpened = 0
        composeRule.setContent {
            TaktfahrplanTheme {
                PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = { settingsOpened++ })
            }
        }
        composeRule.waitUntil { viewModel.conflicts() == 1 }

        composeRule.onNodeWithText("Apply").performScrollTo().performClick()
        composeRule.waitUntil { viewModel.conflicts() == 0 }
        composeRule.onNodeWithText("Film").assertDoesNotExist()

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { viewModel.conflicts() == 1 }
        composeRule.onNodeWithText("Film").assertExists()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        assertEquals(1, settingsOpened)
    }

    private fun PlanViewModel.conflicts() = (uiState.value as? PlanUiState.Content)?.conflictCount
}
