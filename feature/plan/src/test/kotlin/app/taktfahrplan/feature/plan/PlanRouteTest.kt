package app.taktfahrplan.feature.plan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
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

    private val talk = session("talk", title = "Lessons learned")

    @Test
    fun planRoute_removeAndUndo_changeThePlan() {
        val schedule = FakeScheduleRepository(listOf(talk), mapOf(fork.id to fork))
        val plan = FakePlanRepository(schedule)
        runBlocking { plan.setPick(talk.id, PickState.Going) }
        val factory = PlanViewModel.factory(schedule, plan, FakeSettingsRepository(), FakeClock())
        val viewModel = ViewModelProvider.create(ViewModelStore(), factory)[PlanViewModel::class]
        var settingsOpened = 0
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenSettings = { settingsOpened++ }) }
        }
        composeRule.waitUntil { viewModel.uiState.value is PlanUiState.Content }

        composeRule.onNodeWithContentDescription("Plan “Lessons learned”").performClick()
        composeRule.waitUntil { (viewModel.uiState.value as PlanUiState.Content).days.isEmpty() }
        composeRule.onNodeWithText("Lessons learned").assertDoesNotExist()

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { (viewModel.uiState.value as PlanUiState.Content).days.isNotEmpty() }
        composeRule.onNodeWithText("Lessons learned").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        assertEquals(1, settingsOpened)
    }
}
