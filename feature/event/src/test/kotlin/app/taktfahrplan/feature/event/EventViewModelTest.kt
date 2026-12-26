package app.taktfahrplan.feature.event

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class EventViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private val talk = session("talk", "27T14:00", "27T15:00", SessionKind.MainStage).copy(recordingPlanned = true)

    private lateinit var schedule: FakeScheduleRepository
    private lateinit var plan: FakePlanRepository

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun uiState_beforeTheFirstData_isLoading() = runTest {
        given(talk)

        assertEquals(EventUiState.Loading, viewModel().uiState.value)
    }

    @Test
    fun uiState_knownId_showsSessionAndRoom() = runTest {
        given(talk)
        val content = open("talk").content

        assertEquals(talk, content.session)
        assertEquals(fork, content.room)
        assertNull(content.pick)
        assertEquals(ColorMode.Track, content.colorMode)
    }

    @Test
    fun uiState_unknownId_showsNotFound() = runTest {
        given(talk)

        assertEquals(EventUiState.NotFound, open("unknown").uiState.value)
    }

    @Test
    fun uiState_unknownIdDuringFirstLoad_waitsForTheSchedule() = runTest {
        given()
        schedule.serve(listOf(talk), mapOf(fork.id to fork))
        schedule.syncDuration = 1.minutes
        val viewModel = open("talk")
        backgroundScope.launch { schedule.sync() }

        runCurrent()
        assertEquals(EventUiState.Loading, viewModel.uiState.value)
        advanceTimeBy(2.minutes)
        assertEquals(talk, viewModel.content.session)
    }

    @Test
    fun uiState_unknownIdAndFirstLoadFailed_showsNotFound() = runTest {
        given()
        schedule.syncError = SyncError.Offline
        val viewModel = open("talk")
        schedule.sync()
        runCurrent()

        assertEquals(EventUiState.NotFound, viewModel.uiState.value)
    }

    @Test
    fun eventViewModel_setWatchLater_updatesPlan() = runTest {
        given(talk)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.WatchLater)
        runCurrent()

        assertEquals(PickState.WatchLater, plan.plan.first().picks[talk.id]?.state)
        assertEquals(PickState.WatchLater, viewModel.content.pick)
        assertEquals(PickState.WatchLater, viewModel.content.lastChange?.state)
    }

    @Test
    fun togglePick_activeState_removesThePick() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Going)
        runCurrent()

        assertNull(viewModel.content.pick)
        assertTrue(plan.plan.first().picks.isEmpty())
    }

    @Test
    fun undo_removedPick_bringsItBack() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Maybe)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Maybe)
        runCurrent()
        viewModel.undo()
        runCurrent()

        assertEquals(PickState.Maybe, viewModel.content.pick)
        assertNull(viewModel.content.lastChange)
    }

    @Test
    fun onChangeShown_lastChange_disappears() = runTest {
        given(talk)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Going)
        runCurrent()
        viewModel.onChangeShown(checkNotNull(viewModel.content.lastChange))
        runCurrent()

        assertNull(viewModel.content.lastChange)
        assertEquals(PickState.Going, viewModel.content.pick)
    }

    @Test
    fun overlaps_goingMaybeAndOwn_areListedByStart() = runTest {
        val going = session("going", "27T14:30", "27T15:30")
        val maybe = session("maybe", "27T13:30", "27T14:01")
        val later = session("later")
        given(talk, going, maybe, later, session("unplanned"))
        plan.setPick(going.id, PickState.Going)
        plan.setPick(maybe.id, PickState.Maybe)
        plan.setPick(later.id, PickState.WatchLater)
        plan.setPick(talk.id, PickState.Going)
        plan.saveOwn(PlanItem.Own(0, "Dinner", berlin("27T14:10"), berlin("27T14:20")))

        assertEquals(listOf("Session maybe", "Dinner", "Session going"), open("talk").content.overlaps.map { it.title })
    }

    @Test
    fun overlaps_touchingTimes_areNone() = runTest {
        val before = session("before", "27T13:00", "27T14:00")
        val after = session("after", "27T15:00", "27T16:00")
        given(talk, before, after)
        plan.setPick(before.id, PickState.Going)
        plan.setPick(after.id, PickState.Going)

        assertEquals(emptyList<Overlap>(), open("talk").content.overlaps)
    }

    @Test
    fun overlaps_movedAndCancelledPicks_useTheCurrentSchedule() = runTest {
        val away = session("away")
        val moved = session("moved", "27T18:00", "27T19:00")
        val gone = session("gone")
        given(talk, away, moved, gone)
        listOf(away, moved, gone).forEach { plan.setPick(it.id, PickState.Going) }
        val viewModel = open("talk")
        assertEquals(listOf("Session away", "Session gone"), viewModel.content.overlaps.map { it.title })

        val nowHere = moved.copy(start = berlin("27T14:30"), end = berlin("27T15:30"))
        schedule.serve(listOf(talk, away.copy(start = berlin("28T14:00"), end = berlin("28T15:00")), nowHere))
        schedule.sync()
        runCurrent()

        assertEquals(listOf(Overlap(moved.title, nowHere.start, nowHere.end)), viewModel.content.overlaps)
    }

    @Test
    fun overlaps_cancelledSession_hasNone() = runTest {
        val going = session("going")
        given(talk, going)
        plan.setPick(going.id, PickState.Going)
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        schedule.serve(listOf(going))
        schedule.sync()
        runCurrent()

        assertTrue(viewModel.content.session.cancelled)
        assertEquals(emptyList<Overlap>(), viewModel.content.overlaps)
    }

    @Test
    fun uiState_repeats_listsOnlyFuture() = runTest {
        val runs = listOf("27T11:00", "28T10:00", "27T14:00", "29T10:00", "29T12:00", "30T10:00", "30T12:00")
            .mapIndexed { index, start -> session("run$index", start, start, title = "Yoga #$index") }
        given(*runs.toTypedArray(), session("other"))

        assertEquals(listOf("run2", "run3", "run4", "run5"), open("run1").content.repeats.map { it.id.value })
    }

    @Test
    fun repeats_timePasses_areLeftOutNextTime() = runTest {
        given(session("a", title = "Yoga"), session("b", "28T10:00", "28T11:00", title = "Yoga"))
        assertEquals(1, open("a").content.repeats.size)
        clock.advanceBy(24.hours)

        assertEquals(emptyList<Session>(), open("a").content.repeats)
    }

    @Test
    fun uiState_cancelledPickRemoved_staysOpenAndCanBeUndone() = runTest {
        given(talk, session("other"))
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        schedule.serve(listOf(session("other")))
        schedule.sync()
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)

        viewModel.togglePick(PickState.Going)
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)
        assertNull(viewModel.content.pick)
        assertNotNull(viewModel.content.lastChange)

        viewModel.undo()
        runCurrent()
        assertEquals(PickState.Going, viewModel.content.pick)
    }

    @Test
    fun uiState_openSessionReinstated_isNoLongerCancelled() = runTest {
        given(talk, session("other"))
        val viewModel = open("talk")
        schedule.serve(listOf(session("other")))
        schedule.sync()
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)

        schedule.serve(listOf(talk, session("other")))
        schedule.sync()
        runCurrent()
        assertFalse(viewModel.content.session.cancelled)
    }

    private fun given(vararg sessions: Session) {
        schedule = FakeScheduleRepository(sessions.toList(), mapOf(fork.id to fork), clock)
        plan = FakePlanRepository(schedule)
    }

    private fun viewModel(id: String = "talk") = EventViewModel(
        sessionId = SessionId(id),
        scheduleRepository = schedule,
        planRepository = plan,
        settingsRepository = FakeSettingsRepository(Settings(colorMode = ColorMode.Track)),
        clock = clock,
        dispatcher = dispatcher,
    )

    private fun TestScope.open(id: String): EventViewModel {
        val viewModel = viewModel(id)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val EventViewModel.content get() = uiState.value as EventUiState.Content
}
