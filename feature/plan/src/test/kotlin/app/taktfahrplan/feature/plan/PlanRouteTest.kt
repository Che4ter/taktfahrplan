package app.taktfahrplan.feature.plan

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.setPick
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private fun viewModelWithConflict(clock: FakeClock = FakeClock()): PlanViewModel {
        runBlocking { listOf(talk, film).forEach { plan.setPick(it.id, PickState.Going) } }
        return viewModel(schedule, plan, clock)
    }

    private fun viewModel(schedule: ScheduleRepository, plan: PlanRepository, clock: FakeClock = FakeClock()) = PlanViewModel(
        savedState = SavedStateHandle(),
        scheduleRepository = schedule,
        planRepository = plan,
        settingsRepository = FakeSettingsRepository(),
        mediaRepository = FakeMediaRepository(),
        planNews = FakePlanNewsRepository(),
        whatsNext = WhatsNext(plan, schedule, FakePositionRepository(), clock) { MeasuredWalks(emptyMap()) },
        clock = clock,
    )

    @Test
    fun planRoute_undoFails_canBeTriedAgain() {
        val viewModel = viewModelWithConflict()
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = {}, onImport = {}) }
        }
        waitForText("Film", isThere = true)
        viewModel.removePick(film.id)
        composeRule.waitUntil { viewModel.conflicts() == 0 }

        plan.failing = true
        composeRule.onNodeWithText("Undo").performClick()
        waitForText("Could not be saved", isThere = true)

        plan.failing = false
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { viewModel.conflicts() == 1 }
    }

    /** The recording of a talk that was only marked to watch later can come much later than the mark. */
    @Test
    fun planRoute_watchedAndUndo_changeThePlan() {
        val viewModel = viewModelWithConflict(FakeClock(berlin("28T05:40")))
        runBlocking { plan.setPick(film.id, PickState.WatchLater) }
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = {}, onImport = {}) }
        }
        fun isWatched() = runBlocking { plan.plan.first() }.picks.getValue(film.id).isWatched
        composeRule.waitUntil { composeRule.onAllNodesWithContentDescription("Watch later, 1 event").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("Watch later, 1 event").performClick()

        composeRule.onNodeWithContentDescription("Watched, ${film.title}").performClick()
        waitForText("Watched (1)", isThere = true)
        assertTrue(isWatched())

        waitForText("Undo", isThere = true)
        composeRule.onNodeWithText("Undo").performClick()
        waitForText("Watched (1)", isThere = false)
        assertFalse(isWatched())
    }

    @Test
    fun planRoute_removeAndUndo_changeThePlan() {
        val viewModel = viewModelWithConflict()
        var settingsOpened = 0
        composeRule.setContent {
            TaktfahrplanTheme {
                PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = { settingsOpened++ }, onImport = {})
            }
        }
        waitForText("Film", isThere = true)

        viewModel.removePick(film.id)
        composeRule.waitUntil { viewModel.conflicts() == 0 }
        waitForText("Film", isThere = false)

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { viewModel.conflicts() == 1 }
        waitForText("Film", isThere = true)

        composeRule.onNodeWithContentDescription("Settings").performClick()
        assertEquals(1, settingsOpened)
    }

    @Test
    fun planRoute_clockPassesSixWhileAnOwnEntryIsWritten_savesOnTheDayBefore() {
        val clock = FakeClock(berlin("28T05:40"))
        val viewModel = viewModelWithConflict(clock)
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = {}, onImport = {}) }
        }
        composeRule.waitUntil { composeRule.onAllNodesWithContentDescription("Add").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Title").performTextInput("Night shift")

        clock.advanceBy(30.minutes)
        clock.onAppVisible()
        composeRule.waitUntil { (viewModel.uiState.value as PlanUiState.Content).day == CongressDay.Day2 }
        composeRule.onNodeWithText("Save").performScrollTo().performClick()

        composeRule.waitUntil { own().isNotEmpty() }
        assertEquals("Night shift" to berlin("28T05:30"), own().single().run { title to start })
    }

    @Test
    fun planRoute_firstScheduleArrivesWhileAnOwnEntryIsWritten_keepsTheText() {
        val fake = FakeScheduleRepository().apply { syncError = SyncError.Offline }
        runBlocking { fake.sync() }
        val loaded = MutableStateFlow(emptyList<Session>())
        val late = object : ScheduleRepository by fake {
            override val sessions: Flow<List<Session>> = loaded
        }
        val viewModel = viewModel(late, FakePlanRepository(fake))
        fun missing() = (viewModel.uiState.value as? PlanUiState.Content)?.noSchedule
        composeRule.setContent {
            TaktfahrplanTheme { PlanRoute(viewModel, onOpenSession = {}, onOpenShortlist = {}, onOpenSettings = {}, onImport = {}) }
        }
        composeRule.waitUntil { composeRule.onAllNodesWithContentDescription("Add").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Title").performTextInput("Night shift")

        // The success arrives before the sessions.
        fake.syncError = null
        fake.serve(listOf(talk), mapOf(fork.id to fork))
        runBlocking { fake.sync() }
        composeRule.waitUntil { missing() == NoSchedule.Loading }
        composeRule.onNodeWithText("Night shift").assertExists()

        loaded.value = listOf(talk)
        composeRule.waitUntil { missing() == null }
        composeRule.onNodeWithText("Night shift").assertExists()
    }

    private fun own() = runBlocking { plan.plan.first().own }

    /** The screen follows the state a little later. */
    private fun waitForText(text: String, isThere: Boolean) =
        composeRule.waitUntil { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() == isThere }

    private fun PlanViewModel.conflicts() = (uiState.value as? PlanUiState.Content)?.conflictCount
}
