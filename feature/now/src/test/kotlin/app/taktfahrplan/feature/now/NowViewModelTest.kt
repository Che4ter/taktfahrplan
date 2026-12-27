package app.taktfahrplan.feature.now

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.data.PositionRepository
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.SessionId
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class) // reason: control of virtual time has no stable API
@RunWith(RobolectricTestRunner::class) // For the real Bundle behind the saved state.
class NowViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val inFork = session("fork", "27T14:20", "27T15:00", fork)
    private val inAccess = session("access", "27T14:25", "27T15:00", access, kind = SessionKind.MainStage)
    private val planned = session("planned", "27T16:00", "27T17:00", fork)
    private val sessions = listOf(inFork, inAccess, planned)

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun viewModel(
        clock: FakeClock,
        schedule: FakeScheduleRepository,
        plan: FakePlanRepository,
        position: PositionRepository,
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = NowViewModel(
        schedule,
        plan,
        position,
        FakeSettingsRepository(),
        FakeMediaRepository(),
        FakePlanNewsRepository(),
        WhatsNext(plan, schedule, position, clock, dispatcher) { walking },
        clock,
        savedState,
        dispatcher,
    )

    /** The screen that shows a ViewModel over fakes, with one session planned and the visitor in access. */
    private inner class Screen(
        private val scope: TestScope,
        val clock: FakeClock = clockAt("27T14:04"),
        val schedule: FakeScheduleRepository = FakeScheduleRepository(sessions, rooms, clock),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) {
        val plan = FakePlanRepository(schedule)
        val position = FakePositionRepository()
        val viewModel = viewModel(clock, schedule, plan, position, savedState)

        init {
            scope.backgroundScope.launch {
                plan.setPick(planned.id, PickState.Going)
                position.setRoom(access.id)
                viewModel.uiState.collect {}
            }
            scope.runCurrent()
        }

        val state: NowUiState
            get() = viewModel.uiState.value

        val content: NowUiState.Content
            get() = state as NowUiState.Content

        val spontaneous: Spontaneous
            get() = checkNotNull(content.spontaneous)

        val soon: List<String>
            get() = spontaneous.startingSoon.rows.map { it.id.value }

        fun act(action: NowViewModel.() -> Unit) {
            viewModel.action()
            scope.runCurrent()
        }

        fun passMinute() {
            clock.advanceBy(1.minutes)
            scope.advanceTimeBy(1.minutes)
            scope.runCurrent()
        }

        suspend fun pickOf(id: SessionId) = plan.plan.first().picks[id]?.state
    }

    @Test
    fun nowViewModel_changeRoom_reordersResults() = runTest(dispatcher) {
        val screen = Screen(this)
        assertEquals(listOf("access", "fork"), screen.soon)

        screen.act { setRoom(fork.id) }

        assertEquals(listOf("fork", "access"), screen.soon)
        assertEquals(fork, screen.spontaneous.place?.room)
        assertEquals(listOf(fork, access), screen.spontaneous.rooms.recent)
    }

    @Test
    fun nowViewModel_minutePasses_updatesCountdown() = runTest(dispatcher) {
        val screen = Screen(this)
        assertEquals(Departure.LeaveIn(106.minutes), screen.content.next?.departure)

        screen.passMinute()

        assertEquals(Departure.LeaveIn(105.minutes), screen.content.next?.departure)
    }

    @Test
    fun nowViewModel_minutePasses_leavesTheListsAlone() = runTest(dispatcher) {
        val screen = Screen(this)
        val before = screen.content

        screen.passMinute()

        assertEquals(at("27T14:05"), screen.content.now)
        assertEquals(before.copy(now = screen.content.now, next = screen.content.next), screen.content)
    }

    @Test
    fun nowViewModel_hidden_stopsTheClock() = runTest(dispatcher) {
        val clock = clockAt("27T14:04")
        val viewModel = viewModel(clock, FakeScheduleRepository(sessions, rooms, clock), FakePlanRepository(), FakePositionRepository())
        val screen = backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        screen.cancel()

        clock.advanceBy(10.minutes)
        advanceTimeBy(10.minutes)

        assertEquals(at("27T14:04"), (viewModel.uiState.value as NowUiState.Content).now)
    }

    @Test
    fun clock_phoneSlept_isReadAgainAtOnce() = runTest(dispatcher) {
        val clock = clockAt("27T14:04")
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        val plan = FakePlanRepository(schedule).apply { setPick(planned.id, PickState.Going) }
        val viewModel = viewModel(clock, schedule, plan, RoomUntil(at("27T14:30"), clock))
        val states = mutableListOf<NowUiState>()
        val screen = backgroundScope.launch { viewModel.uiState.toList(states) }
        runCurrent()
        assertEquals(Departure.LeaveIn(106.minutes), viewModel.content.next?.departure)

        // The timers of the phone stand still while it sleeps, so only two seconds pass for them.
        screen.cancel()
        advanceTimeBy(2.seconds)
        clock.advanceBy(50.minutes)
        clock.onAppVisible()
        val again = backgroundScope.launch { viewModel.uiState.toList(states) }
        runCurrent()
        assertEquals(at("27T14:54"), viewModel.content.now)
        assertEquals(Departure.StartsIn(66.minutes), viewModel.content.next?.departure)
        // The room was never there at the new time, not even in between.
        val rooms = states.filterIsInstance<NowUiState.Content>().filter { it.now == viewModel.content.now }.map { it.spontaneous?.place?.room }
        assertEquals(setOf(null), rooms.toSet())

        again.cancel()
        clock.advanceBy((-45).minutes)
        clock.onAppVisible()
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals(at("27T14:09"), viewModel.content.now)
        assertEquals(Departure.LeaveIn(101.minutes), viewModel.content.next?.departure)
    }

    /** The visitor is in access until [end]. */
    private class RoomUntil(end: Instant, clock: FakeClock) : PositionRepository by FakePositionRepository() {
        override val position = clock.everyMinute().map { now ->
            Position(access.id, PositionSource.Manual, precisionMeters = null).takeIf { now < end }
        }
    }

    @Test
    fun position_tooOld_isUnknown() = runTest(dispatcher) {
        val screen = Screen(this)

        screen.position.expire()
        runCurrent()

        assertNull(screen.spontaneous.place?.room)
        assertEquals(Departure.StartsIn(116.minutes), screen.content.next?.departure)
        assertEquals(listOf(access), screen.spontaneous.rooms.recent)
    }

    @Test
    fun setRoom_cannotBeStored_saysSo() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.position.failing = true

        screen.act { setRoom(fork.id) }
        assertTrue(screen.content.roomNotSaved)
        assertEquals(access, screen.spontaneous.place?.room)

        screen.act { onRoomNotSavedShown() }
        assertEquals(false, screen.content.roomNotSaved)
    }

    @Test
    fun setPick_thenUndo_leavesThePlanAsItWas() = runTest(dispatcher) {
        val screen = Screen(this)

        screen.act { setPick(inFork.id, PickState.Going) }
        assertEquals(PickState.Going, screen.pickOf(inFork.id))
        assertEquals(inFork.id, screen.content.next?.id)
        assertEquals(PickState.Going, (screen.content.lastChange as PickChange.Saved).state)

        screen.act { undo() }
        assertNull(screen.pickOf(inFork.id))
        assertEquals(planned.id, screen.content.next?.id)
        assertNull(screen.content.lastChange)
    }

    @Test
    fun setPick_maybe_staysInTheList() = runTest(dispatcher) {
        val screen = Screen(this)

        screen.act { setPick(inFork.id, PickState.Maybe) }

        assertEquals(PickState.Maybe, screen.spontaneous.startingSoon.rows.single { it.id == inFork.id }.pick)
        assertEquals(planned.id, screen.content.next?.id)
    }

    @Test
    fun setPick_cannotBeStored_saysSo() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.plan.failing = true

        screen.act { setPick(inFork.id, PickState.Going) }

        assertTrue(screen.content.lastChange is PickChange.Failed)
        assertEquals(planned.id, screen.content.next?.id)
        screen.act { onChangeShown(checkNotNull(content.lastChange)) }
        assertNull(screen.content.lastChange)
    }

    @Test
    fun turnDown_leavesTheListUntilUndone() = runTest(dispatcher) {
        val screen = Screen(this)

        screen.act { turnDown(inFork.id) }
        assertTrue(screen.spontaneous.startingSoon.rows.none { it.id == inFork.id })
        assertEquals(PlanEdit.Dismissed, (screen.content.lastChange as PickChange.Edited).edit)

        screen.act { undo() }
        assertTrue(screen.spontaneous.startingSoon.rows.any { it.id == inFork.id })
    }

    private val NowViewModel.content: NowUiState.Content
        get() = uiState.value as NowUiState.Content

    @Test
    fun input_processDeath_isKept() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val screen = Screen(this, savedState = savedState)
        screen.act {
            setFreeTime(FreeTime.Hour)
            toggleKind(SessionKind.MainStage)
            toggleKind(SessionKind.Tour)
            toggleKind(SessionKind.Tour)
        }

        val restored = Screen(this, savedState = savedState.afterProcessDeath())

        assertEquals(FreeTime.Hour, restored.spontaneous.freeTime)
        assertEquals(setOf(SessionKind.MainStage), restored.spontaneous.kinds)
        assertEquals(listOf("access"), restored.soon)
        restored.act { resetKinds() }
        assertEquals(listOf("access", "fork"), restored.soon)
    }

    /** What is left of the saved state after the system wrote it down and read it again. */
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle {
        val parcel = Parcel.obtain()
        try {
            val bundle = Bundle()
            bundle.putString("free_time", get("free_time"))
            bundle.putStringArray("kinds", get("kinds"))
            bundle.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return SavedStateHandle.createHandle(Bundle.CREATOR.createFromParcel(parcel), null)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun savedState_unknownNames_startsWithDefaults() = runTest(dispatcher) {
        val savedState = SavedStateHandle(mapOf("free_time" to "Forever", "kinds" to arrayOf("Party")))

        val screen = Screen(this, savedState = savedState)

        assertEquals(FreeTime.UntilNext, screen.spontaneous.freeTime)
        assertEquals(emptySet<SessionKind>(), screen.spontaneous.kinds)
    }

    @Test
    fun firstStart_offline_canBeRetried() = runTest(dispatcher) {
        val clock = clockAt("27T14:04")
        val schedule = FakeScheduleRepository(clock = clock)
        val screen = Screen(this, clock, schedule)
        assertEquals(NowUiState.Loading, screen.state)

        schedule.syncError = SyncError.Offline
        schedule.syncDuration = 1.minutes
        screen.act { retry() }
        screen.passMinute()
        assertEquals(NowUiState.Offline(SyncError.Offline, retrying = false), screen.state)

        schedule.syncError = null
        schedule.serve(sessions, rooms)
        screen.act { retry() }
        assertEquals(NowUiState.Offline(SyncError.Offline, retrying = true), screen.state)
        screen.passMinute()
        assertEquals(Phase.During, screen.content.phase)
    }

    @Test
    fun beforeTheCongress_withoutASchedule_isKnown() = runTest(dispatcher) {
        val clock = clockAt("26T12:00")

        assertEquals(Phase.Before, Screen(this, clock, FakeScheduleRepository(clock = clock)).content.phase)
    }
}
