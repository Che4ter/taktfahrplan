package app.taktfahrplan.feature.plan.importing

import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.data.PlanImport
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSession
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.feature.plan.fork
import app.taktfahrplan.feature.plan.session
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class ImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val lego = onHub("lego", "28T14:20", "28T15:00")
    private val yoga = onHub("yoga", "27T14:20", "27T15:00")
    private val talk = onHub("talk", "29T11:00", "29T12:00")
    private val shared = SharedSessions(
        listOf(reference("lego"), reference("yoga"), reference("talk"), reference("gone", title = "Gone"), reference("nameless")),
        omitted = 2,
    )

    private var schedule = FakeScheduleRepository(listOf(lego, yoga, talk), mapOf(fork.id to fork))
    private val plan by lazy { FakePlanRepository(schedule) }
    private val planImport by lazy { PlanImport(plan) }

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun content_sharedSessions_areSelectedAndOrderedByStart() = runTest {
        val content = open().content

        assertEquals(listOf("yoga", "lego", "talk"), content.rows.map { it.id.value })
        assertEquals(3, content.selectedCount)
        assertEquals(fork, content.rows.first().room)
        assertEquals(listOf("Gone", "nameless"), content.missing)
        assertEquals(2, content.omitted)
        assertEquals(PickState.Maybe, content.state)
    }

    @Test
    fun import_selectedSessions_arePlannedAsChosen() = runTest {
        val viewModel = open()
        viewModel.setSelected(yoga.id, false)
        viewModel.setSelected(lego.id, false)
        viewModel.setSelected(lego.id, true)
        viewModel.setState(PickState.WatchLater)
        runCurrent()
        assertEquals(2, viewModel.content.selectedCount)

        viewModel.import()
        runCurrent()

        assertEquals(mapOf(lego.id to PickState.WatchLater, talk.id to PickState.WatchLater), states())
        assertEquals(ImportProgress.Done, viewModel.content.progress)
        assertEquals(2, planImport.lastImport.first()?.count)
        // The rows stay as they were while the screen closes.
        assertEquals(2, viewModel.content.selectedCount)
    }

    @Test
    fun import_toWatchLaterWithoutRecording_becomesMaybe() = runTest {
        schedule = FakeScheduleRepository(listOf(lego, yoga.copy(recordingPlanned = false), talk), mapOf(fork.id to fork))
        val viewModel = open()
        viewModel.setState(PickState.WatchLater)
        runCurrent()

        viewModel.import()
        runCurrent()

        val expected = mapOf(lego.id to PickState.WatchLater, yoga.id to PickState.Maybe, talk.id to PickState.WatchLater)
        assertEquals(expected, states())
        assertEquals(3, planImport.lastImport.first()?.count)
    }

    @Test
    fun import_alreadyPlannedSession_isLeftAlone() = runTest {
        plan.setPick(lego.id, PickState.Going)
        val viewModel = open()
        assertEquals(PickState.Going, viewModel.content.rows.single { it.id == lego.id }.planned)
        assertEquals(2, viewModel.content.selectedCount)

        viewModel.import()
        runCurrent()

        assertEquals(PickState.Going, states()[lego.id])
        assertEquals(PickState.Maybe, states()[yoga.id])
    }

    @Test
    fun import_storageFails_isReportedAndCanBeTriedAgain() = runTest {
        val viewModel = open()
        plan.failing = true
        viewModel.import()
        runCurrent()
        assertEquals(ImportProgress.Failed, viewModel.content.progress)
        assertEquals(emptyMap<SessionId, PickState>(), states())
        assertNull(planImport.lastImport.first())

        viewModel.onFailureShown()
        plan.failing = false
        viewModel.import()
        runCurrent()
        assertEquals(ImportProgress.Done, viewModel.content.progress)
        assertEquals(3, states().size)
    }

    @Test
    fun import_calledTwice_keepsTheUndo() = runTest {
        val viewModel = open()
        viewModel.import()
        viewModel.import()
        runCurrent()
        viewModel.import()
        runCurrent()

        assertNotNull(planImport.lastImport.first())
    }

    @Test
    fun uiState_nothingShared_saysSoEvenWithoutSchedule() = runTest {
        schedule = FakeScheduleRepository()
        assertEquals(ImportUiState.NothingShared, open(SharedSessions.None).uiState.value)
    }

    @Test
    fun uiState_textTooLong_saysSoInsteadOfNothingShared() = runTest {
        assertEquals(ImportUiState.TooLong, open(SharedSessions.TooLong).uiState.value)
    }

    @Test
    fun uiState_noSchedule_waitsAndOffersRetry() = runTest {
        schedule = FakeScheduleRepository()
        schedule.syncError = SyncError.Offline
        val viewModel = open()
        assertEquals(ImportUiState.Loading, viewModel.uiState.value)
        schedule.sync()
        runCurrent()
        assertEquals(ImportUiState.Offline(SyncError.Offline, retrying = false), viewModel.uiState.value)

        schedule.syncError = null
        schedule.serve(listOf(lego, yoga, talk))
        schedule.syncDuration = 1.seconds
        viewModel.retry()
        viewModel.retry()
        runCurrent()
        assertEquals(ImportUiState.Offline(SyncError.Offline, retrying = true), viewModel.uiState.value)

        advanceTimeBy(2.seconds)
        assertEquals(3, viewModel.content.rows.size)
        assertEquals(2, schedule.syncCount)
    }

    @Test
    fun uiState_firstStartWithSuccessBeforeTheSessions_staysLoading() = runTest {
        val loaded = MutableStateFlow(emptyList<Session>())
        val late = object : ScheduleRepository by schedule {
            override val sessions: Flow<List<Session>> = loaded
        }
        val viewModel = open(schedule = late)
        assertEquals(ImportUiState.Loading, viewModel.uiState.value)

        loaded.value = listOf(lego, yoga, talk)
        runCurrent()
        assertEquals(3, viewModel.content.rows.size)
    }

    @Test
    fun choice_processDeath_isRestored() = runTest {
        val saved = SavedStateHandle()
        val before = open(saved = saved)
        before.setSelected(yoga.id, false)
        before.setState(PickState.Going)

        val content = open(saved = SavedStateHandle(saved.keys().associateWith { saved[it] })).content
        assertEquals(listOf(false, true, true), content.rows.map { it.isSelected })
        assertEquals(PickState.Going, content.state)
    }

    private fun onHub(slug: String, start: String, end: String): Session =
        session(slug, start, end).copy(recordingPlanned = true, hubUrl = "https://events.ccc.de/congress/2026/hub/event/$slug/")

    private fun reference(slug: String, title: String? = null) = SharedSession(slug, id = null, title)

    private suspend fun states() = plan.plan.first().picks.mapValues { it.value.state }

    private fun TestScope.open(
        shared: SharedSessions = this@ImportViewModelTest.shared,
        saved: SavedStateHandle = SavedStateHandle(),
        schedule: ScheduleRepository = this@ImportViewModelTest.schedule,
    ): ImportViewModel {
        val viewModel = ImportViewModel(shared, schedule, plan, planImport, saved, dispatcher)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val ImportViewModel.content get() = uiState.value as ImportUiState.Content
}
