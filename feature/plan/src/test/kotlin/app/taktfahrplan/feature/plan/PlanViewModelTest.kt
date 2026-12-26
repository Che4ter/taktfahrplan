package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class PlanViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()

    private lateinit var schedule: FakeScheduleRepository
    private lateinit var plan: FakePlanRepository
    private lateinit var storage: FailingPlanRepository

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun uiState_nothingPicked_isEmptyAfterLoading() = runTest {
        given(session("a"))
        assertEquals(PlanUiState.Loading, viewModel().uiState.value)

        val content = open().content
        assertTrue(content.days.isEmpty() && content.watchLater.isEmpty())
    }

    @Test
    fun planViewModel_picks_areSortedByStart() = runTest {
        given(session("late", "27T20:00", "27T21:00"), session("early", "27T11:00", "27T12:00"), session("noon", "27T12:30", "27T13:00"))
        pick(PickState.Going, "late", "noon")
        pick(PickState.Maybe, "early")

        val day = open().content.days.single()
        assertEquals(listOf("early", "noon", "late"), day.events.ids())
        assertEquals(listOf(PickState.Maybe, PickState.Going, PickState.Going), day.events.map { it.pick })
        assertEquals(fork, day.events.first().room)
    }

    @Test
    fun days_nightSession_belongsToTheDayBefore() = runTest {
        given(session("night", "28T01:30", "28T02:30"), session("morning", "28T10:00", "28T11:00"))
        pick(PickState.Going, "night", "morning")

        val days = open().content.days
        assertEquals(listOf(CongressDay.Day1.start, CongressDay.Day2.start), days.map { it.start })
        assertEquals(listOf(listOf("night"), listOf("morning")), days.map { it.events.ids() })
    }

    @Test
    fun days_sessionBeforeTheCongress_isStillShown() = runTest {
        given(session("setup", "26T10:00", "26T11:00"))
        pick(PickState.Going, "setup")

        assertEquals(CongressDay.Day1.start - 1.days, open().content.days.single().start)
    }

    @Test
    fun days_past_areMarkedFromSixInTheMorning() = runTest {
        given(session("first"), session("second", "28T10:00", "28T11:00"))
        pick(PickState.Going, "first", "second")
        clock.advanceBy(17.hours)
        assertEquals(listOf(false, false), open().content.days.map { it.isPast })

        clock.advanceBy(1.hours)
        assertEquals(listOf(true, false), open().content.days.map { it.isPast })
    }

    @Test
    fun watchLater_allDays_areApartAndSorted() = runTest {
        given(session("tuesday", "29T10:00", "29T11:00"), session("sunday"), session("going"))
        pick(PickState.WatchLater, "tuesday", "sunday")
        pick(PickState.Going, "going")

        val content = open().content
        assertEquals(listOf("sunday", "tuesday"), content.watchLater.ids())
        assertEquals(listOf("going"), content.days.single().events.ids())
    }

    @Test
    fun uiState_cancelledPick_staysAndIsMarked() = runTest {
        given(session("gone"), session("other"))
        pick(PickState.Going, "gone")
        schedule.serve(listOf(session("other")))
        schedule.sync()

        assertTrue(open().content.days.single().events.single().session.cancelled)
    }

    @Test
    fun removePick_thenUndo_bringsItBack() = runTest {
        given(session("a"))
        pick(PickState.Maybe, "a")
        val viewModel = open()
        viewModel.removePick(session("a").id)
        runCurrent()
        assertTrue(viewModel.content.days.isEmpty())
        assertNull((viewModel.content.lastChange as PickChange.Saved).state)

        viewModel.undo()
        runCurrent()
        assertEquals(PickState.Maybe, viewModel.content.days.single().events.single().pick)
        assertNull(viewModel.content.lastChange)
    }

    @Test
    fun removePick_storageFails_isReportedAndKeepsThePick() = runTest {
        given(session("a"))
        pick(PickState.Going, "a")
        val viewModel = open()
        storage.isFailing = true
        viewModel.removePick(session("a").id)
        runCurrent()

        assertTrue(viewModel.content.lastChange is PickChange.Failed)
        assertEquals(PickState.Going, viewModel.content.days.single().events.single().pick)
    }

    @Test
    fun days_nextDayBegins_becomePastWhileOpen() = runTest {
        given(session("a"))
        pick(PickState.Going, "a")
        val viewModel = open()
        assertFalse(viewModel.content.days.single().isPast)

        clock.advanceBy(18.hours)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertTrue(viewModel.content.days.single().isPast)
    }

    private fun given(vararg sessions: Session) {
        schedule = FakeScheduleRepository(sessions.toList(), mapOf(fork.id to fork), clock)
        plan = FakePlanRepository(schedule)
        storage = FailingPlanRepository(plan)
    }

    private suspend fun pick(state: PickState, vararg ids: String) = ids.forEach { plan.setPick(session(it).id, state) }

    private fun viewModel() = PlanViewModel(schedule, storage, FakeSettingsRepository(), clock, dispatcher)

    private fun TestScope.open(): PlanViewModel {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val PlanViewModel.content get() = uiState.value as PlanUiState.Content

    private fun List<PlannedEvent>.ids() = map { it.session.id.value }
}

/** Passes everything on to [delegate], unless the device is told to fail. */
private class FailingPlanRepository(private val delegate: PlanRepository) : PlanRepository by delegate {
    var isFailing = false

    override suspend fun setPick(id: SessionId, state: PickState?) {
        failIfAsked()
        delegate.setPick(id, state)
    }

    private fun failIfAsked() {
        if (isFailing) throw StorageException(IllegalStateException("The test asked for it"))
    }
}
