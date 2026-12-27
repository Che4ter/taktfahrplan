package app.taktfahrplan.feature.plan

import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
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
    private val savedState = SavedStateHandle()

    private val media = FakeMediaRepository(clock = clock)
    private val news = FakePlanNewsRepository()
    private val position = FakePositionRepository(clock)

    private lateinit var schedule: FakeScheduleRepository
    private lateinit var plan: FakePlanRepository

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun uiState_nothingPicked_isEmptyAfterLoading() = runTest {
        given(session("a"), session("b"))
        assertEquals(PlanUiState.Loading, viewModel().uiState.value)

        val content = open().content
        assertTrue(content.rows.isEmpty() && content.watchLater.isEmpty())
        assertEquals(CongressDay.Day1, content.day)
        assertEquals(2, content.openCount)
        assertEquals(0, content.conflictCount)
    }

    @Test
    fun uiState_planFromANewerApp_saysSoInsteadOfBeingEmpty() = runTest {
        given(session("a"))
        assertFalse(open().content.isPlanFromNewerApp)

        plan.comeFromNewerApp()
        assertTrue(open().content.isPlanFromNewerApp)
    }

    @Test
    fun day_notSelected_followsTheDate() = runTest {
        given(session("a"))
        val viewModel = open()
        clock.advanceBy(18.hours)
        advanceTimeBy(1.minutes)
        settle()
        assertEquals(CongressDay.Day2, viewModel.content.day)

        viewModel.selectDay(CongressDay.Day1)
        settle()
        assertEquals(CongressDay.Day1, viewModel.content.day)
    }

    @Test
    fun clock_phoneSlept_isReadAgainAtOnce() = runTest {
        given(session("a"))
        pick(PickState.Going, "a")
        val viewModel = viewModel()
        var screen = backgroundScope.launch { viewModel.uiState.collect {} }
        settle()
        assertEquals(clock.now(), viewModel.content.time)

        // The timers of the phone stand still while it sleeps, so only two seconds pass for them.
        for (slept in listOf(50.minutes, (-20).minutes)) {
            screen.cancel()
            advanceTimeBy(2.seconds)
            clock.advanceBy(slept)
            clock.onAppVisible()
            screen = backgroundScope.launch { viewModel.uiState.collect {} }
            settle()
            assertEquals(clock.now(), viewModel.content.time)
        }
    }

    private val PlanUiState.Content.time: Instant
        get() = rows.filterIsInstance<PlanRow.Now>().single().time

    @Test
    fun day_selected_survivesProcessDeath() = runTest {
        given(session("a"))
        open().selectDay(CongressDay.Day3)

        assertEquals(CongressDay.Day3, open().content.day)
    }

    @Test
    fun selectDay_currentDay_goesOnWithTheDate() = runTest {
        given(session("a"))
        val viewModel = open()
        viewModel.selectDay(CongressDay.Day1)
        settle()
        assertEquals(CongressDay.Day1, viewModel.content.day)

        waitUntil("28T06:00")
        assertEquals(CongressDay.Day2, viewModel.content.day)
        assertEquals(CongressDay.Day2, open().content.day)
    }

    @Test
    fun selectDay_anotherDay_countsUntilTheCurrentOneIsOver() = runTest {
        given(session("a"))
        val viewModel = open()
        viewModel.selectDay(CongressDay.Day3)

        waitUntil("28T05:59")
        assertEquals(CongressDay.Day3, viewModel.content.day)
        assertEquals(CongressDay.Day3, open().content.day)

        waitUntil("28T06:00")
        assertEquals(CongressDay.Day2, viewModel.content.day)
        assertEquals(CongressDay.Day2, open().content.day)
    }

    private fun TestScope.waitUntil(time: String) {
        clock.advanceBy(berlin(time) - clock.now())
        advanceTimeBy(1.minutes)
        settle()
    }

    @Test
    fun rooms_mainStagesComeFirst() = runTest {
        given(session("a"), rooms = listOf(lab, fork, Room(RoomId("bar"), "Bar", lab.hall, point = null)))

        assertEquals(listOf("fork", "Bar", "Quantum Lab"), open().content.rooms.map { it.name })
    }

    @Test
    fun watchLater_allDays_areApartAndSorted() = runTest {
        given(session("tuesday", "29T10:00", "29T11:00"), session("sunday"), session("going"))
        pick(PickState.WatchLater, "tuesday", "sunday")
        pick(PickState.Going, "going")

        val content = open().content
        assertEquals(listOf("sunday", "tuesday"), content.watchLater.map { it.event.session.id.value })
        assertEquals(listOf("going"), content.rows.filterIsInstance<PlanRow.Entry>().map { it.key })
    }

    @Test
    fun watchLater_plannedWithRecording_isIncluded() = runTest {
        given(session("attended"), session("unrecorded"), session("open"), session("later", "29T10:00", "29T11:00"))
        pick(PickState.Going, "attended", "unrecorded")
        pick(PickState.WatchLater, "later")
        val page = "https://media.ccc.de/v/40c3-attended"
        media.serve(Media(emptyMap(), null, mapOf(SessionId("attended") to page, SessionId("open") to page)))
        val viewModel = open()
        assertEquals(listOf("later"), viewModel.content.watchLater.map { it.event.session.id.value })

        media.refreshRecordings()
        settle()

        val watchLater = viewModel.content.watchLater
        assertEquals(listOf("attended", "later"), watchLater.map { it.event.session.id.value })
        assertEquals(listOf(MediaState.Recorded(page), MediaState.None), watchLater.map { it.media })
        assertEquals(PickState.Going, watchLater.first().event.pick)
    }

    @Test
    fun changes_seen_goAway() = runTest {
        given(session("moved"), session("later", "29T10:00", "29T11:00"))
        pick(PickState.Going, "moved")
        pick(PickState.WatchLater, "later")
        val changes = listOf("moved", "later").map { UnseenChange(PlanChange.Cancelled(SessionId(it), it), oldRoom = null) }
        news.report(changes)
        val viewModel = open()
        assertEquals(changes, viewModel.content.changes.map { it.change })
        assertEquals(changes[0], viewModel.content.rows.firstNotNullOf { (it as? PlanRow.Entry)?.entry?.change })
        assertEquals(changes[1], viewModel.content.watchLater.single().event.change)

        news.failing = true
        viewModel.onChangesSeen(changes)
        settle()
        assertEquals(2, viewModel.content.changes.size)
        assertTrue(viewModel.content.lastChange is PickChange.Failed)

        news.failing = false
        viewModel.onChangesSeen(changes)
        settle()
        assertTrue(viewModel.content.changes.isEmpty())
    }

    @Test
    fun uiState_firstStartFailed_saysWhyAndCanBeRetried() = runTest {
        given()
        val viewModel = open()
        assertEquals(NoSchedule.Loading, viewModel.content.noSchedule)

        schedule.syncError = SyncError.Offline
        schedule.sync()
        settle()
        assertEquals(NoSchedule.Failed(SyncError.Offline, retrying = false), viewModel.content.noSchedule)

        schedule.syncError = null
        schedule.syncDuration = 1.seconds
        schedule.serve(listOf(session("a")))
        viewModel.retry()
        settle()
        assertEquals(NoSchedule.Failed(SyncError.Offline, retrying = true), viewModel.content.noSchedule)

        advanceTimeBy(1.seconds)
        settle()
        assertNull(viewModel.content.noSchedule)
        assertEquals(1, viewModel.content.openCount)
    }

    @Test
    fun uiState_ownEntryBeforeTheFirstSchedule_isShown() = runTest {
        given()
        plan.saveOwn(PlanItem.Own(0, "Shift", berlin("27T18:00"), berlin("27T20:00")))

        val content = open().content
        assertEquals(1, content.rows.filterIsInstance<PlanRow.Entry>().size)
        assertEquals(NoSchedule.Loading, content.noSchedule)
    }

    @Test
    fun setRoom_overlapNeedsTheEarlierDeparture_changesWhatIsNext() = runTest {
        given(session("near", "27T14:00"), session("far", "27T14:05").copy(roomId = lab.id), rooms = listOf(fork, lab))
        pick(PickState.Going, "near", "far")
        val viewModel = open()
        fun next() = viewModel.content.rows.filterIsInstance<PlanRow.Conflict>().single().entries.single { it.isNext }.key
        assertEquals("near", next())

        position.setRoom(fork.id)
        settle()

        assertEquals("far", next())
    }

    @Test
    fun plannedDays_allDays_areMarked() = runTest {
        given(session("sunday"), session("tuesday", "29T10:00", "29T11:00"), session("later", "30T10:00", "30T11:00"))
        pick(PickState.Maybe, "sunday", "tuesday")
        pick(PickState.WatchLater, "later")

        assertEquals(setOf(CongressDay.Day1, CongressDay.Day3), open().content.plannedDays)
    }

    @Test
    fun uiState_cancelledPick_staysAndIsMarked() = runTest {
        given(session("gone"), session("other"))
        pick(PickState.Going, "gone")
        schedule.serve(listOf(session("other")))
        schedule.sync()

        val entry = open().content.rows.filterIsInstance<PlanRow.Entry>().single().entry
        assertTrue((entry.item as PlanItem.Picked).session.cancelled)
    }

    @Test
    fun planViewModel_applySuggestion_resolvesConflict() = runTest {
        val viewModel = openWithConflict()
        assertEquals(1, viewModel.content.conflictCount)

        viewModel.applySuggestion(viewModel.suggestion())
        settle()

        assertEquals(0, viewModel.content.conflictCount)
        assertEquals(mapOf("live" to PickState.Going, "recorded" to PickState.WatchLater), states())
        assertEquals(listOf("recorded"), viewModel.content.watchLater.map { it.event.session.id.value })
        assertEquals(PlanEdit.Resolved, (viewModel.content.lastChange as PickChange.Edited).edit)
    }

    @Test
    fun planViewModel_undo_restoresPlan() = runTest {
        val viewModel = openWithConflict()
        val before = states()
        viewModel.applySuggestion(viewModel.suggestion())
        settle()

        viewModel.undo()
        settle()

        assertEquals(before, states())
        assertEquals(1, viewModel.content.conflictCount)
        assertNull(viewModel.content.lastChange)
    }

    @Test
    fun applySuggestion_twiceBeforeThePlanArrives_isOneChange() = runTest {
        val viewModel = openWithConflict()
        val before = states()
        val suggestion = viewModel.suggestion()
        viewModel.applySuggestion(suggestion)
        viewModel.applySuggestion(suggestion)
        settle()

        viewModel.undo()
        settle()
        assertEquals(before, states())
        assertEquals(1, viewModel.content.conflictCount)
    }

    @Test
    fun removePick_thenUndo_bringsItBack() = runTest {
        given(session("a"))
        pick(PickState.Maybe, "a")
        val viewModel = open()
        viewModel.removePick(SessionId("a"))
        settle()
        assertTrue(viewModel.content.rows.isEmpty())

        viewModel.undo()
        settle()
        assertEquals(mapOf("a" to PickState.Maybe), states())
    }

    @Test
    fun setPick_sessionOfAGap_fillsItAndCanBeUndone() = runTest {
        val fits = session("fits", "27T14:10", "27T14:50")
        given(session("before", "27T13:00", "27T14:00"), fits, session("after", "27T15:00", "27T16:00"))
        pick(PickState.Going, "before", "after")
        val viewModel = open()
        assertEquals(listOf("fits"), viewModel.content.rows.filterIsInstance<PlanRow.Gap>().single().events.map { it.session.id.value })

        viewModel.setPick(fits, PickState.Going)
        settle()
        assertEquals(PickState.Going, states()["fits"])

        viewModel.undo()
        settle()
        assertNull(states()["fits"])
    }

    @Test
    fun turnDown_sessionOfAGap_leavesItEmpty() = runTest {
        val fits = session("fits", "27T14:10", "27T14:50")
        given(session("before", "27T13:00", "27T14:00"), fits, session("after", "27T15:00", "27T16:00"))
        pick(PickState.Going, "before", "after")
        val viewModel = open()

        viewModel.turnDown(fits)
        settle()

        assertTrue(viewModel.content.rows.filterIsInstance<PlanRow.Gap>().single().events.isEmpty())
        assertNull(states()["fits"])
    }

    @Test
    fun ownEntry_addedChangedAndDeleted_canBeUndone() = runTest {
        given(session("a"))
        val viewModel = open()
        viewModel.saveOwn(PlanItem.Own(0, "Dinner", berlin("27T18:00"), berlin("27T19:00"), fork.id))
        settle()
        val entry = viewModel.content.rows.filterIsInstance<PlanRow.Entry>().single().entry
        assertEquals(fork, entry.room)

        viewModel.deleteOwn((entry.item as PlanItem.Own).id)
        settle()
        assertTrue(viewModel.content.rows.isEmpty())

        viewModel.undo()
        settle()
        assertEquals(listOf(entry.item), plan.plan.first().own)
    }

    @Test
    fun everyChange_storageFails_isReportedAndChangesNothing() = runTest {
        val viewModel = openWithConflict()
        val before = plan.plan.first()
        val changes = listOf<PlanViewModel.() -> Unit>(
            { removePick(SessionId("live")) },
            { setPick(session("other"), PickState.Going) },
            { turnDown(session("other")) },
            { applySuggestion(suggestion()) },
            { saveOwn(PlanItem.Own(0, "Dinner", berlin("27T18:00"), berlin("27T19:00"))) },
            { deleteOwn(1) },
        )
        plan.failing = true
        changes.forEach { change ->
            viewModel.change()
            settle()
            val failure = viewModel.content.lastChange as PickChange.Failed
            viewModel.onChangeShown(failure)
            settle()
            assertNull(viewModel.content.lastChange)
        }
        assertEquals(before, plan.plan.first())
    }

    private suspend fun TestScope.openWithConflict(): PlanViewModel {
        given(
            session("recorded", "27T14:00", "27T15:00", SessionKind.MainStage).copy(recordingPlanned = true),
            session("live", "27T14:30", "27T15:30", SessionKind.MainStage),
            session("other", "27T18:00", "27T19:00"),
        )
        pick(PickState.Going, "recorded", "live")
        return open()
    }

    private fun PlanViewModel.suggestion() =
        (content.rows.firstNotNullOf { (it as? PlanRow.Conflict)?.resolution } as Resolution.Suggested).suggestion

    private fun given(vararg sessions: Session, rooms: List<Room> = listOf(fork)) {
        schedule = FakeScheduleRepository(sessions.toList(), rooms.associateBy { it.id }, clock)
        plan = FakePlanRepository(schedule)
    }

    private suspend fun pick(state: PickState, vararg ids: String) = ids.forEach { plan.setPick(SessionId(it), state) }

    private suspend fun states() = plan.plan.first().picks.entries.associate { (id, pick) -> id.value to pick.state }

    private fun viewModel(): PlanViewModel {
        val plan = LatePlanRepository(plan)
        val walks = MeasuredWalks(mapOf(fork.id to mapOf(lab.id to 9)))
        val whatsNext = WhatsNext(plan, schedule, position, clock, dispatcher) { walks }
        return PlanViewModel(savedState, schedule, plan, FakeSettingsRepository(), media, news, whatsNext, clock, dispatcher)
    }

    private fun TestScope.open(): PlanViewModel {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        settle()
        return viewModel
    }

    private val PlanViewModel.content get() = uiState.value as PlanUiState.Content
}
