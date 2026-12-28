package app.taktfahrplan.core.data

import app.cash.turbine.test
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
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
import app.taktfahrplan.core.testing.deleteOwn
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.testing.setWatched
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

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
        assertIsNot<SyncResult.Failed>(schedule.sync())
    }

    private fun Session.planned(state: PickState) = PlannedSession(id, state, title, start, end, "fork")

    @Test
    fun planState_emptyPlanAndAfterAChange_isReadable() = runTest {
        val subject = loaded(a)
        assertEquals(PlanState.Readable(Plan(emptyMap(), emptyList(), emptySet())), subject.plan.planState.first())

        subject.plan.setPick(a.id, PickState.Going)

        assertEquals(PlanState.Readable(subject.plan.plan.first()), subject.plan.planState.first())
        assertEquals(setOf(a.id), subject.plan.plan.first().picks.keys)
    }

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

        assertEquals(SessionWithRoom(b, fork), subject.schedule.knownSession(b.id))
        assertNull(subject.schedule.knownSession(SessionId("unknown")))
    }

    @Test
    fun knownSession_nobodyReads_isUnknown() = runTest {
        val schedule = loaded(a).schedule

        // The sync itself has just read, and what it read is dropped on another thread. Fails with the limit of runTest.
        while (schedule.knownSession(a.id) != null) yield()
    }

    @Test
    fun sync_plannedSessionRemoved_staysAsCancelled() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.Going)

        subject.load(a, c)

        assertEquals(listOf(a, c, b.copy(cancelled = true)), subject.schedule.sessions.first())
        assertEquals(mapOf(b.id to b.planned(PickState.Going)), subject.plan.plan.first().picks)

        val removal = subject.plan.setPick(b.id, null)
        assertEquals(listOf(a, c), subject.schedule.sessions.first())

        subject.plan.undo(removal)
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
    fun sync_dismissedSessionGetsANote_staysDismissed() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.dismiss(b.repeatKey)

        for (title in listOf("${b.title} (FULL)", "(moved event)", "${b.title} (AUSGEBUCHT)", b.title)) {
            subject.load(a, session(b.id.value, title), c)

            val key = subject.schedule.sessions.first().single { it.id == b.id }.repeatKey
            assertEquals(subject.plan.plan.first().dismissed, setOf(key), title)
        }
    }

    @Test
    fun sync_plannedSessionEnteredAgain_movesThePick() = runTest {
        for (state in PickState.entries) {
            val subject = loaded(a, b, c)
            subject.plan.setPick(b.id, state)
            val again = b.copy(id = SessionId("b again"), title = b.title.uppercase(), hubUrl = "https://example.org/again")

            subject.load(a, again, c)

            assertEquals(listOf(a, again, c), subject.schedule.sessions.first())
            assertEquals(mapOf(again.id to again.planned(state).copy(previousId = b.id)), subject.plan.plan.first().picks)
            assertEquals(emptySet(), subject.schedule.newSessions.first())
        }
    }

    @Test
    fun sync_plannedSessionEnteredAgainTwice_staysAsCancelled() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.Going)
        val again = listOf(b.copy(id = SessionId("one")), b.copy(id = SessionId("two")))

        subject.load(a, c, *again.toTypedArray())

        assertEquals(mapOf(b.id to b.planned(PickState.Going)), subject.plan.plan.first().picks)
        assertEquals(listOf(b.copy(cancelled = true)), subject.schedule.sessions.first().filter { it.cancelled })
    }

    @Test
    fun sync_plannedSessionGoneButNotItsTwin_movesThePick() = runTest {
        val twin = b.copy(id = SessionId("twin"))
        val subject = loaded(a, b, twin, c)
        subject.plan.setPick(b.id, PickState.Going)

        subject.load(a, twin, c)

        assertEquals(mapOf(twin.id to twin.planned(PickState.Going).copy(previousId = b.id)), subject.plan.plan.first().picks)
        assertEquals(listOf(a, twin, c), subject.schedule.sessions.first())
    }

    @Test
    fun sync_plannedSessionGoneAndTwinPlanned_keepsTheStrongerState() = runTest {
        for (state in PickState.entries) for (twinState in PickState.entries) {
            val twin = b.copy(id = SessionId("twin"))
            val subject = loaded(a, b, twin, c)
            subject.plan.setPick(b.id, state)
            subject.plan.setPick(twin.id, twinState)

            subject.load(a, twin, c)

            val expected = twin.planned(minOf(state, twinState)).copy(previousId = b.id)
            assertEquals(mapOf(twin.id to expected), subject.plan.plan.first().picks, "$state, $twinState")
        }
    }

    /** What the visitor picked firmly weighs more than what they turned down. */
    @Test
    fun sync_plannedSessionGoneAndTwinDismissed_movesThePick() = runTest {
        val twin = b.copy(id = SessionId("twin"))
        val subject = loaded(a, b, twin, c)
        subject.plan.dismiss(b.repeatKey)
        subject.plan.setPick(b.id, PickState.Maybe)

        subject.load(a, twin, c)

        assertEquals(mapOf(twin.id to PickState.Maybe), subject.plan.plan.first().picks.mapValues { it.value.state })
    }

    @Test
    fun sync_bothPlannedTwinsEnteredAgainAsOne_keepsTheStrongerState() = runTest {
        val twin = b.copy(id = SessionId("twin"))
        val subject = loaded(a, b, twin, c)
        subject.plan.setPick(b.id, PickState.Maybe)
        subject.plan.setPick(twin.id, PickState.Going)
        val again = b.copy(id = SessionId("b again"))

        subject.load(a, again, c)

        assertEquals(mapOf(again.id to again.planned(PickState.Going).copy(previousId = twin.id)), subject.plan.plan.first().picks)
    }

    @Test
    fun sync_plannedSessionGoneWithTwinAndNewOne_staysAsCancelled() = runTest {
        val twin = b.copy(id = SessionId("twin"))
        val subject = loaded(a, b, twin, c)
        subject.plan.setPick(b.id, PickState.Going)

        subject.load(a, twin, b.copy(id = SessionId("b again")), c)

        assertEquals(mapOf(b.id to b.planned(PickState.Going)), subject.plan.plan.first().picks)
        assertEquals(listOf(b.copy(cancelled = true)), subject.schedule.sessions.first().filter { it.cancelled })
    }

    /** The first one is back at another time, so it is not the one that the visitor picked. */
    @Test
    fun sync_enteredAgainThenGoneWhileTheFirstIsBack_showsBoth() = runTest {
        val again = b.copy(id = SessionId("b again"))
        val back = b.copy(start = b.start + 3.hours, end = b.end + 3.hours)
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.Going)
        subject.load(a, again, c)
        subject.load(a, again, back, c)

        subject.load(a, back, c)

        assertEquals(setOf(a, back, c, again.copy(cancelled = true)), subject.schedule.sessions.first().toSet())
        assertEquals(setOf(again.id), subject.plan.plan.first().picks.keys)
    }

    @Test
    fun setPick_enteredAgainBefore_keepsThePreviousId() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.Maybe)
        val again = b.copy(id = SessionId("b again"))
        subject.load(a, again, c)

        subject.plan.setPick(again.id, PickState.Going)

        assertEquals(again.planned(PickState.Going).copy(previousId = b.id), subject.plan.plan.first().picks[again.id])
    }

    @Test
    fun setWatched_thenOtherStateAndUpdate_staysWatched() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(a.id, PickState.WatchLater)
        subject.plan.setPick(b.id, PickState.Going)

        subject.plan.setWatched(a.id, true)
        assertEquals(
            listOf(a.planned(PickState.WatchLater).copy(isWatched = true), b.planned(PickState.Going)),
            subject.plan.plan.first().picks.values.sortedBy { it.start },
        )

        subject.plan.setPick(a.id, PickState.Going)
        subject.load(a.copy(title = "New"), b, c)
        assertEquals(a.planned(PickState.Going).copy(title = "New", isWatched = true), subject.plan.plan.first().picks[a.id])

        subject.plan.setWatched(a.id, false)
        assertEquals(false, subject.plan.plan.first().picks.getValue(a.id).isWatched)
    }

    @Test
    fun setWatched_sessionEnteredAgain_staysWatched() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(b.id, PickState.WatchLater)
        subject.plan.setWatched(b.id, true)
        val again = b.copy(id = SessionId("b again"))

        subject.load(a, again, c)

        assertEquals(true, subject.plan.plan.first().picks.getValue(again.id).isWatched)
    }

    @Test
    fun setPick_removedAndPlannedAgain_isNotWatched() = runTest {
        val subject = loaded(a)
        subject.plan.setPick(a.id, PickState.Going)
        subject.plan.setWatched(a.id, true)

        subject.plan.setPick(a.id, null)
        subject.plan.setPick(a.id, PickState.Going)

        assertEquals(a.planned(PickState.Going), subject.plan.plan.first().picks[a.id])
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
        val lounge = fork.copy(id = RoomId("lounge"), name = "Lounge", slug = null)
        subject.serve(listOf(a, b.copy(roomId = lounge.id)), rooms = listOf(fork, lounge))
        subject.schedule.sync()
        subject.plan.setPick(b.id, PickState.Going)

        subject.load(a)

        assertEquals(mapOf(fork.id to fork, lounge.id to lounge), subject.schedule.rooms.first())
        assertEquals("Lounge", subject.plan.plan.first().picks[b.id]?.place)
    }

    @Test
    fun sync_roomLeavesWithOwnEntry_staysWithItsPlace() = runTest {
        val subject = newInstallation()
        val dome = Room(RoomId("dome"), "Dome", Hall.B3, point = null, floor = 1)
        subject.serve(listOf(a, b), rooms = listOf(fork, dome))
        subject.schedule.sync()
        subject.plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours, dome.id))

        subject.load(a, b)
        assertEquals(mapOf(fork.id to fork, dome.id to dome), subject.schedule.rooms.first())

        subject.plan.deleteOwn(subject.plan.plan.first().own.single().id)
        subject.load(a, b)
        assertEquals(mapOf(fork.id to fork), subject.schedule.rooms.first())
    }

    @Test
    fun sync_roomGetsNewNameAndPlace_replacesTheOld() = runTest {
        val subject = newInstallation()
        val dome = Room(RoomId("dome"), "Dome", Hall.B3, point = null, floor = 1)
        val inDome = b.copy(roomId = dome.id)
        subject.serve(listOf(a, inDome), rooms = listOf(fork, dome))
        subject.schedule.sync()
        subject.plan.setPick(b.id, PickState.Going)
        val moved = dome.copy(name = "Big Dome", hall = Hall.A1, floor = null)

        subject.serve(listOf(a, inDome), rooms = listOf(fork, moved))
        subject.schedule.sync()

        assertEquals(mapOf(fork.id to fork, dome.id to moved), subject.schedule.rooms.first())
        assertEquals("Big Dome", subject.plan.plan.first().picks[b.id]?.place)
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
    fun newSessions_onlyThoseAfterTheFirstSchedule() = runTest {
        val subject = loaded(a, b)
        assertEquals(emptySet(), subject.schedule.newSessions.first())

        subject.load(a, b, c)
        assertEquals(setOf(c.id), subject.schedule.newSessions.first())

        subject.schedule.sync()
        assertEquals(setOf(c.id), subject.schedule.newSessions.first())
    }

    @Test
    fun newSessions_openedOne_isNoLongerNew() = runTest {
        val subject = loaded(a)
        subject.load(a, b, c)

        subject.schedule.markOpened(b.id)
        subject.schedule.markOpened(a.id)

        assertEquals(setOf(c.id), subject.schedule.newSessions.first())
        clock.advanceBy(1.hours)
        subject.schedule.sync()
        assertEquals(setOf(c.id), subject.schedule.newSessions.first())
    }

    @Test
    fun newSessions_afterADay_areNoLongerNew() = runTest {
        val subject = loaded(a)
        subject.load(a, b)
        clock.advanceBy(23.hours + 59.minutes)
        subject.load(a, b, c)
        assertEquals(setOf(b.id, c.id), subject.schedule.newSessions.first())

        clock.advanceBy(1.minutes)
        assertEquals(setOf(c.id), subject.schedule.newSessions.first())
    }

    @Test
    fun newSessions_returningSession_isNotNew() = runTest {
        val subject = loaded(a, b, c)
        subject.load(a, b)
        subject.load(a, b, c)

        assertEquals(emptySet(), subject.schedule.newSessions.first())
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
    fun change_newPicksSomeAlreadyPlanned_addsOnlyTheOthers() = runTest {
        val subject = loaded(a, b, c)
        subject.plan.setPick(a.id, PickState.Going)

        val sessions = listOf(a, b, c, session("unknown"))
        val change = subject.plan.change { it.withNewPicks(sessions, PickState.Maybe) }

        assertEquals(setOf(b.id, c.id), change.after.picks.keys - change.before.picks.keys)
        assertEquals(
            mapOf(a.id to a.planned(PickState.Going), b.id to b.planned(PickState.Maybe), c.id to c.planned(PickState.Maybe)),
            subject.plan.plan.first().picks,
        )
        assertTrue(subject.plan.change { it.withNewPicks(listOf(b), PickState.Going) }.isEmpty)
        assertTrue(subject.plan.change { it.withNewPicks(emptyList(), PickState.Going) }.isEmpty)
    }

    @Test
    fun change_newPicksToWatchLater_becomeMaybeWithoutARecording() = runTest {
        val unrecorded = b.copy(recordingPlanned = false)
        val subject = loaded(a, unrecorded)

        subject.plan.change { it.withNewPicks(listOf(a, unrecorded), PickState.WatchLater) }

        val expected = mapOf(a.id to PickState.WatchLater, b.id to PickState.Maybe)
        assertEquals(expected, subject.plan.plan.first().picks.mapValues { it.value.state })
    }

    @Test
    fun change_nextFails_changesNothingAndIsNoStorageFailure() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(a.id, PickState.Going)

        val failure = assertFailsWith<IllegalStateException> { subject.plan.change { error("wrong") } }

        assertEquals("wrong", failure.message)
        assertEquals(setOf(a.id), subject.plan.plan.first().picks.keys)
        subject.plan.setPick(b.id, PickState.Going)
        assertEquals(setOf(a.id, b.id), subject.plan.plan.first().picks.keys)
    }

    @Test
    fun dismiss_repeatedSession_hidesAllRepeatsExceptPicked() = runTest {
        val repeats = listOf(1, 2, 3).map { session("lego-$it", title = "Lego #$it", start = noon + it.hours) }
        val subject = loaded(a, *repeats.toTypedArray())
        val key = repeats.first().repeatKey
        subject.plan.setPick(repeats[1].id, PickState.Going)

        val dismissal = subject.plan.dismiss(key)
        assertTrue(subject.plan.dismiss(key).isEmpty)

        val plan = subject.plan.plan.first()
        assertEquals(setOf(key), plan.dismissed)
        assertEquals(setOf(repeats[1].id), plan.picks.keys)
        val sessions = subject.schedule.sessions.first()
        assertEquals(listOf(a, repeats[1]), sessions.filteredBy(ScheduleFilter(), plan, emptyMap()))

        subject.plan.undo(dismissal)
        assertEquals(emptySet(), subject.plan.plan.first().dismissed)
    }

    @Test
    fun undo_everyKindOfChange_returnsPreviousPlan() = runTest {
        val subject = loaded(a, b, c)
        listOf(a, b, c).forEach { subject.plan.setPick(it.id, PickState.Going) }
        subject.plan.dismiss("lego")
        subject.plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours, fork.id))
        val before = subject.plan.plan.first()

        val changes = listOf(
            subject.plan.change { it.withPick(b.id, PickState.WatchLater).withPick(c.id, null) },
            subject.plan.change { it.copy(dismissed = it.dismissed - "lego") },
            subject.plan.dismiss("knitting"),
            subject.plan.saveOwn(before.own.single().copy(title = "Lunch")),
            subject.plan.deleteOwn(before.own.single().id),
            subject.plan.saveOwn(PlanItem.Own(0, "Shift", noon, noon + 1.hours)),
        )
        assertEquals(changes.map { it.after }.dropLast(1), changes.map { it.before }.drop(1))
        changes.reversed().forEach { subject.plan.undo(it) }

        assertEquals(before, subject.plan.plan.first())
    }

    @Test
    fun removePick_plannedOrNot_leavesTheRest() = runTest {
        val subject = loaded(a, b)
        listOf(a, b).forEach { subject.plan.setPick(it.id, PickState.Going) }

        repeat(2) { subject.plan.removePick(a.id) }

        assertEquals(setOf(b.id), subject.plan.plan.first().picks.keys)
    }

    @Test
    fun plan_changed_reachesWhoeverCollectsIt() = runTest {
        val subject = loaded(a)
        subject.plan.plan.test {
            assertEquals(emptySet(), awaitItem().picks.keys)
            subject.plan.setPick(a.id, PickState.Going)
            assertEquals(setOf(a.id), awaitItem().picks.keys)
        }
    }

    @Test
    fun change_returned_everyReaderHasTheNewPlan() = runTest {
        val subject = loaded(a, b)
        val shown = shownPlan(subject.plan)

        val changes = listOf<suspend () -> PlanChange>(
            { subject.plan.setPick(a.id, PickState.Going) },
            { subject.plan.dismiss("lego") },
            { subject.plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours, fork.id)) },
            { subject.plan.setPick(a.id, null).let { subject.plan.undo(it) } },
        )
        for (change in changes) {
            val after = change().after
            assertEquals(listOf(after, after), listOf(shown.plan, shown.readable))
            assertEquals(after, subject.plan.plan.first())
        }
    }

    @Test
    fun sync_returned_everyReaderHasTheNewTimeOfAPick() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(a.id, PickState.Going)
        val shown = shownPlan(subject.plan)
        val moved = a.copy(start = b.start, end = b.end)

        subject.load(moved, b)

        assertEquals(listOf(moved.start, moved.start), listOf(shown.plan, shown.readable).map { it?.picks?.get(a.id)?.start })
    }

    /** What two readers have got so far, without the wait for a thread of their own. */
    private class ShownPlan(var plan: Plan? = null, var readable: Plan? = null)

    private fun TestScope.shownPlan(repository: PlanRepository): ShownPlan {
        val shown = ShownPlan()
        val atOnce = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(atOnce) { repository.plan.collect { shown.plan = it } }
        backgroundScope.launch(atOnce) { repository.planState.collect { shown.readable = (it as? PlanState.Readable)?.plan } }
        runCurrent()
        return shown
    }

    @Test
    fun undo_sessionMovedSince_keepsCurrentTime() = runTest {
        val subject = loaded(a, b)
        subject.plan.setPick(a.id, PickState.Going)
        val removal = subject.plan.setPick(a.id, null)
        val moved = a.copy(start = b.start, end = b.end)
        subject.load(moved, b)

        subject.plan.undo(removal)

        assertEquals(mapOf(a.id to moved.planned(PickState.Going)), subject.plan.plan.first().picks)
    }

    @Test
    fun undo_changesBeforeAnImport_keepTheImportedOnes() = runTest {
        val subject = loaded(a, b, c)
        val editor = PickEditor(subject.plan)
        val planImport = PlanImport(subject.plan)
        editor.set(a, PickState.Going)
        editor.set(b, PickState.Going)
        editor.remove(b.id)

        planImport.add(listOf(a, b, c), PickState.Maybe)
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

        planImport.add(listOf(a, b), PickState.Maybe)
        editor.set(a, PickState.Going)
        editor.set(c, PickState.Going)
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
        val before = subject.plan.plan.first()

        planImport.add(listOf(a, b), PickState.Maybe)
        editor.set(a, PickState.Going)
        editor.remove(c.id)
        repeat(2) { editor.undo() }
        planImport.undo()

        assertEquals(before, subject.plan.plan.first())
    }

    @Test
    fun undo_anotherWriterAtTheSameTime_losesNothing() = runTest {
        val subject = loaded(a, b, c)
        val editor = PickEditor(subject.plan)
        editor.set(a, PickState.Going)

        launch { editor.undo() }
        launch { subject.plan.setPick(b.id, PickState.Going) }
        launch { subject.plan.dismiss("lego") }
        advanceUntilIdle()

        assertEquals(mapOf(b.id to PickState.Going), subject.states())
        assertEquals(setOf("lego"), subject.plan.plan.first().dismissed)
    }

    @Test
    fun undo_sameSessionChangedAtTheSameTime_keepsThatChange() = runTest {
        val subject = loaded(a, b)
        val editor = PickEditor(subject.plan)
        editor.set(a, PickState.Going)

        launch { editor.undo() }
        launch { subject.plan.setPick(a.id, PickState.Maybe) }
        advanceUntilIdle()

        assertEquals(mapOf(a.id to PickState.Maybe), subject.states())
    }

    @Test
    fun toggle_twoScreensAtTheSameTime_seeEachOther() = runTest {
        val subject = loaded(a, b)

        repeat(2) { launch { PickEditor(subject.plan).toggle(a, PickState.Going) } }
        advanceUntilIdle()

        assertEquals(emptyMap(), subject.states())
    }

    @Test
    fun add_duringAVote_staysWhenTheVoteIsUndone() = runTest {
        for (isVoteFirst in listOf(true, false)) {
            val subject = loaded(a, b, c)
            val editor = PickEditor(subject.plan)
            val planImport = PlanImport(subject.plan)
            val writers = listOf<suspend () -> Unit>(
                { editor.set(a, PickState.Going) },
                { planImport.add(listOf(b, c), PickState.Maybe) },
            )
            (if (isVoteFirst) writers else writers.reversed()).forEach { launch { it() } }
            advanceUntilIdle()

            editor.undo()
            assertEquals(mapOf(b.id to PickState.Maybe, c.id to PickState.Maybe), subject.states())
        }
    }

    @Test
    fun undo_importAndAVoteAtTheSameTime_keepsTheVote() = runTest {
        for (isVoteFirst in listOf(true, false)) {
            val subject = loaded(a, b, c)
            val planImport = PlanImport(subject.plan)
            planImport.add(listOf(b, c), PickState.Maybe)
            val writers = listOf<suspend () -> Unit>(
                { subject.plan.setPick(b.id, PickState.Going) },
                { planImport.undo() },
            )
            (if (isVoteFirst) writers else writers.reversed()).forEach { launch { it() } }
            advanceUntilIdle()

            assertEquals(PickState.Going, subject.states()[b.id])
        }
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
