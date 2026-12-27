package app.taktfahrplan.core.data

import app.cash.turbine.test
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.filteredBy
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the interfaces promise. The real repositories and the fakes both have to keep it. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
abstract class RepositoryContract {
    protected interface Subject {
        val schedule: ScheduleRepository
        val plan: PlanRepository

        /** How many updates have asked the server. */
        val requests: Int

        /** Makes this the schedule of the server, and every update take [duration]. */
        fun serve(sessions: List<Session>, rooms: List<Room> = listOf(fork), duration: Duration = Duration.ZERO)

        fun failWith(error: SyncError, duration: Duration = Duration.ZERO)
    }

    protected val clock = FakeClock()

    protected abstract fun TestScope.newInstallation(): Subject

    private val a = session("a")
    private val b = session("b", start = noon + 1.hours)
    private val c = session("c", start = noon + 2.hours)

    /** A subject that has loaded [sessions]. */
    private suspend fun TestScope.loaded(vararg sessions: Session): Subject =
        newInstallation().also { it.load(*sessions) }

    private suspend fun Subject.load(vararg sessions: Session) {
        serve(sessions.toList())
        assertEquals(SyncResult.Updated, schedule.sync())
    }

    private fun Session.planned(state: PickState) = PlannedSession(id, state, title, start, end, "fork")

    @Test
    fun repositories_newInstallation_areEmpty() = runTest {
        val subject = newInstallation()

        assertEquals(emptyList(), subject.schedule.sessions.first())
        assertEquals(emptyMap(), subject.schedule.rooms.first())
        assertEquals(SyncState(lastSuccess = null, running = false, error = null), subject.schedule.syncState.first())
        assertEquals(Plan(emptyMap(), emptyList(), emptySet()), subject.plan.plan.first())
    }

    @Test
    fun sync_newSchedule_isStoredCompletely() = runTest {
        val subject = loaded(c, a, b)

        assertEquals(listOf(c, a, b), subject.schedule.sessions.first())
        assertEquals(mapOf(fork.id to fork), subject.schedule.rooms.first())
        assertEquals(a, subject.schedule.session(a.id).first())
        assertNull(subject.schedule.session(SessionId("unknown")).first())
        assertEquals(SyncState(clock.now(), running = false, error = null), subject.schedule.syncState.first())
    }

    @Test
    fun knownSession_whileSomebodyReads_isThereWithoutWaiting() = runTest {
        val subject = loaded(a, b)
        backgroundScope.launch { subject.schedule.sessions.collect {} }
        subject.schedule.sessions.first()

        assertEquals(KnownSession(b, fork), subject.schedule.knownSession(b.id))
        assertNull(subject.schedule.knownSession(SessionId("unknown")))
    }

    @Test
    fun sync_plannedSessionRemoved_staysAsCancelled() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.Going)
        val before = subject.plan.snapshot()

        subject.load(a, c)

        assertEquals(listOf(a, c, b.copy(cancelled = true)), subject.schedule.sessions.first())
        assertEquals(mapOf(b.id to b.planned(PickState.Going)), subject.plan.plan.first().picks)

        subject.plan.setPick(b.id, null)
        assertEquals(listOf(a, c), subject.schedule.sessions.first())

        subject.plan.restore(before)
        assertEquals(listOf(a, c, b.copy(cancelled = true)), subject.schedule.sessions.first())
    }

    @Test
    fun sync_removedSessionReturns_isNoLongerCancelled() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(b.id, PickState.Going)
        subject.load(a)
        val later = b.copy(start = b.start + 1.hours, end = b.end + 1.hours)

        subject.load(a, later)

        assertEquals(listOf(a, later), subject.schedule.sessions.first())
        assertEquals(later.start, subject.plan.plan.first().picks[b.id]?.start)
    }

    @Test
    fun sync_plannedSessionChanged_updatesPlan() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(a.id, PickState.Maybe)
        val moved = a.copy(title = "New", start = b.start, end = b.end, roomId = null, locationText = "Foyer")

        subject.load(moved, b)

        assertEquals(
            mapOf(a.id to PlannedSession(a.id, PickState.Maybe, "New", b.start, b.end, "Foyer")),
            subject.plan.plan.first().picks,
        )
    }

    @Test
    fun sync_failure_keepsLastSessions() = runTest {
        val subject = loaded(a, b)
        val loadedAt = clock.now()
        clock.advanceBy(1.hours)
        subject.failWith(SyncError.Offline)

        assertEquals(SyncResult.Failed(SyncError.Offline), subject.schedule.sync())

        assertEquals(listOf(a, b), subject.schedule.sessions.first())
        assertEquals(SyncState(loadedAt, running = false, SyncError.Offline), subject.schedule.syncState.first())

        subject.load(a)
        assertEquals(SyncState(clock.now(), running = false, error = null), subject.schedule.syncState.first())
    }

    @Test
    fun sync_fewerThanHalfTheSessions_keepsLastSessions() = runTest {
        val subject = loaded(a, b, c)
        subject.serve(listOf(a))

        assertEquals(SyncResult.Failed(SyncError.Format), subject.schedule.sync())

        assertEquals(listOf(a, b, c), subject.schedule.sessions.first())
        assertEquals(SyncError.Format, subject.schedule.syncState.first().error)

        subject.load(a, b)
        subject.load(a)
    }

    @Test
    fun sync_neverLoadedAndNothingServed_fails() = runTest {
        val subject = newInstallation()

        assertTrue(subject.schedule.sync() is SyncResult.Failed)
        assertNull(subject.schedule.syncState.first().lastSuccess)
    }

    @Test
    fun sync_roomLeavesWithPlannedSession_keepsItsName() = runTest {
        val subject = newInstallation()
        val lounge = fork.copy(id = RoomId("lounge"), name = "Lounge")
        subject.serve(listOf(a, b.copy(roomId = lounge.id)), rooms = listOf(fork, lounge))
        subject.schedule.sync()
        subject.plan.setPick(b.id, PickState.Going)

        subject.load(a)

        assertEquals(mapOf(fork.id to fork, lounge.id to lounge), subject.schedule.rooms.first())
        assertEquals("Lounge", subject.plan.plan.first().picks[b.id]?.place)
    }

    @Test
    fun sync_secondCallWhileRunning_getsSameResult() = runTest {
        val subject = newInstallation()
        subject.serve(listOf(a), duration = 5.seconds)

        val results = List(3) { async { subject.schedule.sync() } }.map { it.await() }

        assertEquals(List(3) { SyncResult.Updated }, results)
        assertEquals(1, subject.requests)
        subject.schedule.sync()
        assertEquals(2, subject.requests)
    }

    @Test
    fun sync_cancelled_stopsRunning() = runTest {
        val subject = newInstallation()
        subject.serve(listOf(a), duration = 5.seconds)
        val first = launch { subject.schedule.sync() }
        runCurrent()
        val second = async { subject.schedule.sync() }
        runCurrent()

        first.cancelAndJoin()

        assertTrue(first.isCancelled)
        // The waiting call has no result to share, so it asks the server itself.
        assertEquals(SyncResult.Updated, second.await())
        assertEquals(2, subject.requests)

        val third = launch { subject.schedule.sync() }
        runCurrent()
        third.cancelAndJoin()
        assertEquals(SyncState(clock.now(), running = false, error = null), subject.schedule.syncState.first())
    }

    @Test
    fun syncState_duringSync_isRunning() = runTest {
        val subject = newInstallation()
        subject.failWith(SyncError.Server, duration = 5.seconds)

        subject.schedule.syncState.test {
            assertEquals(SyncState(lastSuccess = null, running = false, error = null), awaitItem())
            val syncing = launch { subject.schedule.sync() }
            assertEquals(SyncState(lastSuccess = null, running = true, error = null), awaitItem())
            assertEquals(SyncState(lastSuccess = null, running = false, SyncError.Server), awaitItem())
            syncing.join()
        }
    }

    @Test
    fun setPick_states_areStoredWithSessionData() = runTest {
        val subject = loaded(a, b)

        subject.plan.setPick(a.id, PickState.Going)
        subject.plan.setPick(b.id, PickState.Maybe)
        subject.plan.setPick(a.id, PickState.WatchLater)
        assertEquals(
            mapOf(a.id to a.planned(PickState.WatchLater), b.id to b.planned(PickState.Maybe)),
            subject.plan.plan.first().picks,
        )

        subject.plan.setPick(a.id, null)
        subject.plan.setPick(SessionId("unknown"), PickState.Going)
        assertEquals(setOf(b.id), subject.plan.plan.first().picks.keys)
    }

    @Test
    fun addPicks_someAlreadyPlanned_addsOnlyTheOthers() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(a.id, PickState.Going)

        val added = subject.plan.addPicks(setOf(a.id, b.id, c.id, SessionId("unknown")), PickState.Maybe)

        assertEquals(setOf(b.id, c.id), added)
        assertEquals(
            mapOf(a.id to a.planned(PickState.Going), b.id to b.planned(PickState.Maybe), c.id to c.planned(PickState.Maybe)),
            subject.plan.plan.first().picks,
        )
        assertEquals(emptySet(), subject.plan.addPicks(setOf(b.id), PickState.Going))
        assertEquals(emptySet(), subject.plan.addPicks(emptySet(), PickState.Going))
    }

    @Test
    fun dismiss_repeatedSession_hidesAllRepeatsExceptPicked() = runTest {
        val repeats = listOf(1, 2, 3).map { session("lego-$it", title = "Lego #$it", start = noon + it.hours) }
        val subject = loaded(a, *repeats.toTypedArray())
        val key = repeats.first().repeatKey
        subject.plan.setPick(repeats[1].id, PickState.Going)

        subject.plan.dismiss(key)
        subject.plan.dismiss(key)

        val plan = subject.plan.plan.first()
        assertEquals(setOf(key), plan.dismissed)
        assertEquals(setOf(repeats[1].id), plan.picks.keys)
        val sessions = subject.schedule.sessions.first()
        assertEquals(listOf(a, repeats[1]), sessions.filteredBy(ScheduleFilter(), plan, emptyMap()))

        subject.plan.undismiss(key)
        assertEquals(emptySet(), subject.plan.plan.first().dismissed)
    }

    @Test
    fun apply_suggestion_changesOnlyItsPicks() = runTest {
        val subject = loaded(a, b, c)
        listOf(a, b).forEach { subject.plan.setPick(it.id, PickState.Going) }

        // c is no longer picked, so nothing brings it back.
        subject.plan.apply(PlanSuggestion(keep = setOf(a.id), watchLater = setOf(b.id, c.id), drop = emptySet()))
        assertEquals(
            mapOf(a.id to PickState.Going, b.id to PickState.WatchLater),
            subject.plan.plan.first().picks.mapValues { it.value.state },
        )

        subject.plan.apply(PlanSuggestion(keep = setOf(b.id), watchLater = emptySet(), drop = setOf(a.id, c.id)))
        assertEquals(setOf(b.id), subject.plan.plan.first().picks.keys)
    }

    @Test
    fun restore_afterApply_returnsPreviousPlan() = runTest {
        val subject = loaded(a, b, c)
        listOf(a, b, c).forEach { subject.plan.setPick(it.id, PickState.Going) }
        subject.plan.dismiss("lego")
        subject.plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours, fork.id))
        val before = subject.plan.snapshot()

        subject.plan.apply(PlanSuggestion(keep = setOf(a.id), watchLater = setOf(b.id), drop = setOf(c.id)))
        subject.plan.undismiss("lego")
        subject.plan.dismiss("knitting")
        subject.plan.deleteOwn(before.plan.own.single().id)
        subject.plan.saveOwn(PlanItem.Own(0, "Shift", noon, noon + 1.hours))
        subject.plan.restore(before)

        assertEquals(before.plan, subject.plan.plan.first())
        assertEquals(before, subject.plan.snapshot())
    }

    @Test
    fun restore_sessionMovedSince_keepsCurrentTime() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(a.id, PickState.Going)
        val before = subject.plan.snapshot()
        val moved = a.copy(start = b.start, end = b.end)
        subject.load(moved, b)

        subject.plan.restore(before)

        assertEquals(mapOf(a.id to moved.planned(PickState.Going)), subject.plan.plan.first().picks)
    }

    @Test
    fun undo_changesBeforeAnImport_keepTheImportedOnes() = runTest {
        val subject = loaded(a, b, c)
        val editor = PickEditor(subject.plan)
        val planImport = PlanImport(subject.plan)
        editor.set(a.id, PickState.Going)
        editor.set(b.id, PickState.Going)
        editor.remove(b.id)

        planImport.add(setOf(a.id, b.id, c.id), PickState.Maybe)
        // The import has brought back what the last change had removed.
        repeat(3) { editor.undo() }

        assertEquals(mapOf(b.id to PickState.Maybe, c.id to PickState.Maybe), subject.states())
        // The plan is no longer what the import left.
        assertNull(planImport.lastImport.first())
        planImport.undo()
        assertEquals(setOf(b.id, c.id), subject.states().keys)
    }

    @Test
    fun undo_importBeforeLaterChanges_keepsThem() = runTest {
        val subject = loaded(a, b, c)
        val editor = PickEditor(subject.plan)
        val planImport = PlanImport(subject.plan)
        editor.saveOwn(PlanItem.Own(0, "Dinner", a.start, a.end, fork.id))

        planImport.add(setOf(a.id, b.id), PickState.Maybe)
        editor.set(a.id, PickState.Going)
        editor.set(c.id, PickState.Going)
        planImport.undo()

        assertEquals(
            mapOf(a.id to PickState.Going, b.id to PickState.Maybe, c.id to PickState.Going),
            subject.states(),
        )
        assertEquals(listOf("Dinner"), subject.plan.plan.first().own.map { it.title })
    }

    @Test
    fun undo_laterChangesAndThenTheImport_keepsWhatWasBefore() = runTest {
        val subject = loaded(a, b, c)
        val editor = PickEditor(subject.plan)
        val planImport = PlanImport(subject.plan)
        subject.plan.saveOwn(PlanItem.Own(0, "Dinner", a.start, a.end, fork.id))
        subject.plan.setPick(c.id, PickState.Going)
        val before = subject.plan.snapshot()

        planImport.add(setOf(a.id, b.id), PickState.Maybe)
        editor.set(a.id, PickState.Going)
        editor.remove(c.id)
        repeat(2) { editor.undo() }
        planImport.undo()

        assertEquals(before, subject.plan.snapshot())
    }

    private suspend fun Subject.states() = plan.plan.first().picks.mapValues { it.value.state }

    @Test
    fun saveOwn_newAndExisting_areToldApart() = runTest {
        val plan = newInstallation().plan
        plan.saveOwn(PlanItem.Own(0, "Shift", noon + 1.hours, noon + 2.hours))
        plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 30.minutes))

        val (dinner, shift) = plan.plan.first().own
        assertEquals(listOf("Dinner", "Shift"), listOf(dinner.title, shift.title))

        plan.saveOwn(dinner.copy(title = "Lunch"))
        assertEquals(listOf(dinner.copy(title = "Lunch"), shift), plan.plan.first().own)

        plan.deleteOwn(shift.id)
        plan.saveOwn(PlanItem.Own(0, "Late shift", noon + 3.hours, noon + 4.hours))
        val newId = plan.plan.first().own.last().id
        assertTrue(newId != shift.id && newId != dinner.id)
    }

    @Test
    fun sessions_nothingChanged_emitsNoNewList() = runTest {
        val subject = loaded(a, b)

        subject.schedule.sessions.test {
            val list = awaitItem()
            subject.plan.setPick(a.id, PickState.Going)
            subject.plan.dismiss("lego")
            runCurrent()
            assertSame(list, subject.schedule.sessions.first())

            subject.load(a, b)
            runCurrent()
            expectNoEvents()
        }
    }
}
