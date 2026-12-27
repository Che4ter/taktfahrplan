package app.taktfahrplan.feature.event

import android.content.Intent
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.startShareProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class EventRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModel: EventViewModel
    private val talk = session("talk", kind = SessionKind.MainStage, title = "Lessons learned")

    @Test
    fun eventRoute_pickAndUndo_changeThePlan() {
        showRoute()
        composeRule.onNodeWithText("Going").performClick()
        composeRule.waitUntil { pick() == PickState.Going }
        composeRule.onNodeWithText("Going").assertIsOn()

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { pick() == null }
        composeRule.onNodeWithText("Going").assertIsOff()
    }

    @Test
    fun eventRoute_share_opensTheChooser() {
        RuntimeEnvironment.getApplication().startShareProvider()
        showRoute()
        composeRule.onNodeWithContentDescription("Share").performClick()

        val app = shadowOf(RuntimeEnvironment.getApplication())
        // It draws the preview first.
        composeRule.waitUntil(10_000) { app.peekNextStartedActivity() != null }
        val chooser = app.nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val message = checkNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, message.action)
        assertTrue(message.getStringExtra(Intent.EXTRA_TEXT).orEmpty().startsWith("Lessons learned\n"))
    }

    private fun pick() = (viewModel.uiState.value as EventUiState.Content).pick

    private fun showRoute() {
        val schedule = FakeScheduleRepository(listOf(talk), mapOf(fork.id to fork))
        val factory = EventViewModel.factory(
            sessionId = talk.id,
            scheduleRepository = schedule,
            planRepository = FakePlanRepository(schedule),
            settingsRepository = FakeSettingsRepository(),
            mediaRepository = FakeMediaRepository(),
            planNews = FakePlanNewsRepository(),
            clock = FakeClock(),
        )
        viewModel = ViewModelProvider.create(ViewModelStore(), factory)[EventViewModel::class]
        composeRule.setContent { TaktfahrplanTheme { EventRoute(viewModel, onOpenSession = {}, onBack = {}) } }
        composeRule.waitUntil { viewModel.uiState.value is EventUiState.Content }
    }
}
