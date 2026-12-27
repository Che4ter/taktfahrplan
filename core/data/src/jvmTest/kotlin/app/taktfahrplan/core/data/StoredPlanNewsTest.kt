package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.sqlite.throwSQLiteException
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.data.db.PlanRows
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlaceChange
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.setPick
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The changes that a sync leaves behind, on real databases and a real file. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
class StoredPlanNewsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()
    private val clock = FakeClock()
    private val dive = Room(RoomId("dive"), "dive", Hall.Unknown, point = null)
    private val a = session("a", start = noon + 2.hours)
    private val b = session("b", start = noon + 4.hours)
    private val other = session("other", start = noon + 5.hours)
    private val moved = a.copy(start = a.start + 1.hours, end = a.end + 1.hours)

    @AfterTest
    fun closeDatabases() = databases.close()

    /** Can fail as if the device was full. */
    private class FullScheduleDao(private val dao: ScheduleDao) : ScheduleDao by dao {
        var isFull = false

        override suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) {
            if (isFull) throwSQLiteException(13, "database or disk is full")
            dao.replace(rows, state)
        }
    }

    private class LockedPlanDao(private val dao: PlanDao) : PlanDao by dao {
        var isLocked = false

        override suspend fun read(): PlanRows {
            if (isLocked) throwSQLiteException(5, "database is locked")
            return dao.read()
        }
    }

    private inner class App(private val test: TestScope, private val job: Job = Job(test.backgroundScope.coroutineContext[Job])) {
        private val scope = CoroutineScope(StandardTestDispatcher(test.testScheduler) + job)
        private val scheduleDatabase = with(databases) { test.scheduleDatabase(folder.root.resolve("schedule.db")) }
        private val planDatabase = with(databases) { test.planDatabase(folder.root.resolve("plan.db")) }
        private val file: DataStore<Preferences> =
            preferencesStore(scope) { folder.root.resolve("news.preferences_pb").toOkioPath() }
        private val store = PlanNewsStore(file, clock)
        private val copying = Mutex()
        private var answer: FeedResult = FeedResult.NotModified
        val scheduleDao = FullScheduleDao(scheduleDatabase.dao())
        val planDao = LockedPlanDao(planDatabase.dao())
        val plan = LocalPlanRepository(planDatabase, scheduleDatabase.dao(), copying, scope, store::forget)
        val schedule = OfflineFirstScheduleRepository(
            fetch = { answer },
            scheduleDao = scheduleDao,
            planDao = planDao,
            copying = copying,
            seen = SeenSessions(preferencesStore(scope) { folder.root.resolve("seen.preferences_pb").toOkioPath() }, clock),
            scope = scope,
            clock = clock,
            appVersion = 1,
            mapping = StandardTestDispatcher(test.testScheduler),
            news = store,
            onPlanUpdated = plan::refresh,
        )
        val news = StoredPlanNewsRepository(store, scheduleDatabase.dao(), planDatabase.dao(), schedule, plan, clock)

        suspend fun sync(vararg sessions: Session, rooms: List<Room> = listOf(fork, dive)) {
            assertIsNot<SyncResult.Failed>(trySync(*sessions, rooms = rooms))
        }

        suspend fun trySync(vararg sessions: Session, rooms: List<Room> = listOf(fork, dive)): SyncResult {
            val known = rooms.filter { room -> sessions.any { it.roomId == room.id } }.associateBy { it.id }
            answer = FeedResult.Fresh(
                sessions.toList(), known, skipped = emptySet(), unlistedRooms = emptySet(), etag = null,
            )
            return schedule.sync()
        }

        suspend fun changes() = news.changes.first()

        suspend fun edit(change: (List<KnownSession>) -> List<KnownSession>) = store.edit(change)

        /** Tells the visitor about these. */
        suspend fun announce(): List<UnseenChange> = tell().map { it.unseen }

        /** The same with what a notification has to know about them. */
        suspend fun tell(): List<ChangeToTell> {
            var told = emptyList<ChangeToTell>()
            news.tellNew { changes ->
                told = changes
                changes.mapTo(HashSet()) { it.id }
            }
            return told
        }

        suspend fun close() {
            job.cancel()
            job.join()
            databases.close()
        }
    }

    /** An app with the three sessions, of which the visitor has picked the first two. */
    private suspend fun TestScope.app() = App(this).apply {
        sync(a, b, other)
        plan.setPick(a.id, PickState.Going)
        plan.setPick(b.id, PickState.WatchLater)
    }

    private fun Session.movedTo(new: Session) =
        UnseenChange(PlanChange.Moved(id, title, start, end, new.start, new.end, place = null), oldRoom = null, place = "fork")

    @Test
    fun changes_unplannedSession_isSilent() = runTest {
        val app = app()

        app.sync(a, b, other.copy(start = other.start + 1.hours, end = other.end + 1.hours))

        assertEquals(emptyList(), app.changes())
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun changes_moved_stayUntilSeen() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.sync(moved, b, other)
        app.close()
        val restarted = App(this)
        assertEquals(listOf(a.movedTo(moved)), restarted.changes())

        restarted.news.markSeen(restarted.changes())

        assertEquals(emptyList(), restarted.changes())
        restarted.sync(moved, b, other)
        assertEquals(emptyList(), restarted.changes())
        restarted.close()
    }

    @Test
    fun changes_roomThatIsGone_isStillNamed() = runTest {
        val app = app()

        app.sync(a.copy(roomId = dive.id), b.copy(roomId = dive.id), other.copy(roomId = dive.id))

        val change = app.changes().first()
        assertEquals(PlaceChange(SessionPlace(fork.id, a.locationText), SessionPlace(dive.id, a.locationText)), (change.change as PlanChange.RoomChanged).place)
        assertEquals("fork" to "dive", change.oldRoom?.name to change.place)
    }

    @Test
    fun changes_cancelledAndBackAgain_areBothNews() = runTest {
        val app = app()
        app.sync(b, other)
        val cancelled = app.announce()
        assertEquals(listOf(PlanChange.Cancelled(a.id, a.title)), cancelled.map { it.change })
        app.news.markSeen(cancelled)

        app.sync(a, b, other)

        assertEquals(PlanChange.Reinstated::class, app.changes().single().change::class)
        assertEquals(1, app.announce().size)
    }

    @Test
    fun changes_twoInARow_startFromWhatTheVisitorKnows() = runTest {
        val app = app()
        val last = a.copy(start = a.start + 3.hours, end = a.end + 3.hours)

        app.sync(moved, b, other)
        app.sync(last, b, other)

        assertEquals(listOf(a.movedTo(last)), app.changes())
    }

    @Test
    fun changes_takenBackUnnoticed_areGone() = runTest {
        val app = app()

        app.sync(moved, b, other)
        app.sync(a, b, other)

        assertEquals(emptyList(), app.changes())
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun changes_shownThenTakenBack_areNews() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.news.markShown(app.changes())
        assertEquals(listOf(a.movedTo(moved)), app.changes())

        app.sync(a, b, other)

        assertEquals(listOf(moved.movedTo(a).copy(isTakenBack = true)), app.changes())
        assertEquals(listOf(moved.movedTo(a).copy(isTakenBack = true)), app.announce())
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun changes_movedAgainAfterItWasTakenBack_areAMove() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.news.markShown(app.changes())
        app.sync(a, b, other)
        app.sync(a, b, other)
        assertEquals(listOf(moved.movedTo(a).copy(isTakenBack = true)), app.changes())

        val last = a.copy(start = a.start + 3.hours, end = a.end + 3.hours)
        app.sync(last, b, other)

        assertEquals(listOf(moved.movedTo(last)), app.changes())
    }

    @Test
    fun changes_cancellationShownThenTakenBack_isBackAgain() = runTest {
        val app = app()
        app.sync(b, other)
        app.news.markShown(app.changes())

        app.sync(a, b, other)

        assertEquals(PlanChange.Reinstated::class, app.changes().single().change::class)
    }

    @Test
    fun changes_shownThenUnnoticedThenTakenBack_startFromWhatWasShown() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.news.markShown(app.changes())
        app.sync(a.copy(start = a.start + 3.hours, end = a.end + 3.hours), b, other)

        app.sync(a, b, other)

        assertEquals(listOf(moved.movedTo(a).copy(isTakenBack = true)), app.changes())
    }

    @Test
    fun changes_takenBackButNotStored_stay() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.scheduleDao.isFull = true

        assertEquals(SyncResult.Failed(SyncError.Storage), app.trySync(a, b, other))

        assertEquals(listOf(a.movedTo(moved)), app.changes())
    }

    @Test
    fun changes_pickedAgain_startFromNow() = runTest {
        val app = app()
        app.sync(moved, b, other)

        app.plan.setPick(a.id, null)
        app.plan.setPick(a.id, PickState.Going)

        assertEquals(emptyList(), app.changes())
    }

    @Test
    fun changes_removalUndone_stay() = runTest {
        val app = app()
        app.sync(moved, b, other)

        val removal = app.plan.setPick(a.id, null)
        app.sync(moved, b, other)
        app.plan.undo(removal)

        assertEquals(listOf(a.movedTo(moved)), app.changes())
    }

    @Test
    fun changes_otherPickState_stay() = runTest {
        val app = app()
        app.sync(moved, b, other)

        app.plan.setPick(a.id, PickState.Maybe)

        assertEquals(listOf(a.movedTo(moved)), app.changes())
    }

    @Test
    fun sync_planUnreadable_losesNeitherChangesNorRooms() = runTest {
        val app = app()
        app.sync(a, b, other.copy(roomId = dive.id))
        app.planDao.isLocked = true
        app.sync(moved, b, other)
        app.planDao.isLocked = false

        assertEquals(listOf(a.movedTo(moved)), app.changes())
        assertEquals(setOf(fork.id, dive.id), app.schedule.rooms.first().keys)
    }

    @Test
    fun changes_takenBackAfterTheVisitorWasTold_areNews() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.announce()

        app.sync(a, b, other)

        assertEquals(listOf(moved.movedTo(a).copy(isTakenBack = true)), app.announce())
    }

    @Test
    fun markSeen_changedAgainMeanwhile_keepsTheNewPart() = runTest {
        val app = app()
        app.sync(moved, b, other)
        val shown = app.changes()
        val last = a.copy(start = a.start + 3.hours, end = a.end + 3.hours)
        app.sync(last, b, other)

        app.news.markSeen(shown)

        assertEquals(listOf(moved.movedTo(last)), app.changes())
    }

    @Test
    fun tellNew_twoAtOnce_onlyOneGetsThem() = runTest {
        val app = app()
        app.sync(moved, b, other)

        val taken = List(2) { async { app.announce() } }.awaitAll()

        assertEquals(listOf(0, 1), taken.map { it.size }.sorted())
        app.close()
        assertEquals(emptyList(), App(this).also { it.schedule.sync() }.announce())
    }

    @Test
    fun tellNew_endsWhileShowing_showsThemAgain() = runTest {
        val app = app()
        app.sync(moved, b, other)

        assertFailsWith<IllegalStateException> { app.news.tellNew { error("The process ended") } }

        assertEquals(1, app.announce().size)
        assertEquals(0, app.announce().size)
    }

    @Test
    fun tellNew_onlyOneShown_keepsTheOtherNew() = runTest {
        val app = app()
        app.sync(moved, other)

        app.news.tellNew { setOf(b.id) }

        assertEquals(listOf(a.id, b.id), app.announce().map { it.id })
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun tellNew_oneMore_returnsAll() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.announce()

        app.sync(moved, other)

        assertEquals(listOf(a.id, b.id), app.announce().map { it.id })
    }

    @Test
    fun tellNew_change_knowsThePickAndWhatTheVisitorExpects() = runTest {
        val app = app()
        app.sync(moved, other)

        val expected = listOf(
            ChangeToTell(app.changes().first(), PickState.Going, expectedStart = a.start, isNew = true),
            ChangeToTell(app.changes().last(), PickState.WatchLater, expectedStart = b.start, isNew = true),
        )
        assertEquals(expected, app.tell())
    }

    @Test
    fun tellNew_changedAgain_expectsWhatWasToldLast() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.announce()

        app.sync(b, other)

        val told = app.tell().single()
        assertEquals(PlanChange.Cancelled::class, told.unseen.change::class)
        assertEquals(moved.start to true, told.expectedStart to told.isNew)
    }

    @Test
    fun tellNew_toldBefore_isNotNew() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.announce()

        app.sync(moved, other)

        assertEquals(listOf(a.id to false, b.id to true), app.tell().map { it.id to it.isNew })
    }

    @Test
    fun tellNew_seenOnAScreen_isNotNew() = runTest {
        val app = app()
        app.sync(moved, other)
        app.news.markShown(app.changes())

        assertEquals(listOf(a.id to false, b.id to false), app.tell().map { it.id to it.isNew })
    }

    @Test
    fun changes_sessionIsOver_areGone() = runTest {
        val app = app()
        app.sync(moved, b, other)

        clock.advanceBy(moved.end - clock.now())

        assertEquals(emptyList(), app.changes())
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun changes_scheduleLoadedFromScratch_compareWithThePlan() = runTest {
        app().close()
        folder.root.listFiles().orEmpty().filter { it.name.startsWith("schedule.db") }.forEach { it.delete() }
        val app = App(this)

        app.sync(moved, b, other)

        assertEquals(listOf(a.movedTo(moved)), app.changes())
    }

    private val renamed = a.copy(title = "Another title")
    private val renaming = UnseenChange(PlanChange.Renamed(a.id, renamed.title), oldRoom = null, place = "fork", oldTitle = a.title)

    @Test
    fun newTitle_isToldOnceWithTheOldOne() = runTest {
        val app = app()

        app.sync(renamed, b, other)

        assertEquals(listOf(renaming), app.announce())
        assertEquals(emptyList(), app.announce())
        assertEquals(listOf(renaming), app.changes())
        app.news.markSeen(app.changes())
        assertEquals(emptyList(), app.changes())
    }

    @Test
    fun newTitle_onlySpelledInAnotherWay_isSilent() = runTest {
        val app = app()

        app.sync(a.copy(title = " ${a.title.uppercase()}! "), b, other)

        assertEquals(emptyList(), app.changes())
    }

    @Test
    fun newTitle_takenBackBeforeAnybodyHeard_isGone() = runTest {
        val app = app()
        app.sync(renamed, b, other)

        app.sync(a, b, other)

        assertEquals(emptyList(), app.changes())
    }

    @Test
    fun newTitle_togetherWithAnotherTime_isPartOfThatChange() = runTest {
        val app = app()
        val both = moved.copy(title = renamed.title)

        app.sync(moved, b, other)
        app.announce()
        app.sync(both, b, other)

        assertEquals(listOf(a.copy(title = both.title).movedTo(both).copy(oldTitle = a.title)), app.announce())
    }

    /** As the first releases stored it. The visitor saw the title since, but nobody wrote down which one. */
    @Test
    fun newTitle_knownStateWithoutATitle_isSilent() = runTest {
        val app = app()
        app.sync(moved, b, other)
        app.edit { known -> known.map { it.copy(title = null) } }

        app.sync(moved.copy(title = renamed.title), b, other)

        assertEquals(listOf(null), app.changes().map { it.oldTitle })
    }

    private val again = a.copy(id = SessionId("a again"))
    private val enteredAgain =
        UnseenChange(PlanChange.EnteredAgain(again.id, again.title), oldRoom = null, place = "fork", isEnteredAgain = true)

    @Test
    fun enteredAgain_samePlace_isOnlyALineUntilSeen() = runTest {
        val app = app()

        app.sync(again, b, other)

        assertEquals(listOf(enteredAgain), app.changes())
        assertEquals(emptyList(), app.announce())
        app.news.markShown(app.changes())
        app.sync(again, b, other)
        assertEquals(listOf(enteredAgain), app.changes())

        app.news.markSeen(app.changes())
        assertEquals(emptyList(), app.changes())
    }

    @Test
    fun enteredAgain_changeNotSeenYet_isToldUnderTheNewId() = runTest {
        val app = app()
        app.sync(moved, b, other)
        assertEquals(1, app.announce().size)

        app.sync(moved.copy(id = again.id), b, other)

        val change = again.movedTo(moved.copy(id = again.id)).copy(isEnteredAgain = true)
        assertEquals(listOf(change), app.changes())
        assertEquals(listOf(change), app.announce())
        assertEquals(emptyList(), app.announce())
    }

    @Test
    fun enteredAgain_inAnotherRoomThenBack_isToldAsTakenBack() = runTest {
        val app = app()
        app.sync(again.copy(roomId = dive.id), b, other)
        assertEquals(listOf("dive" to false), app.announce().map { it.place to it.isTakenBack })

        app.sync(again, b, other)

        val change = app.announce().single()
        assertEquals(PlanChange.RoomChanged::class, change.change::class)
        assertEquals(Triple("dive", "fork", true), Triple(change.oldRoom?.name, change.place, change.isTakenBack))
        assertTrue(change.isEnteredAgain)
        app.sync(again, b, other.copy(title = "Other"))
        assertEquals(listOf(change), app.changes())
        assertEquals(emptyList(), app.announce())
        app.news.markSeen(app.changes())
        assertEquals(emptyList(), app.changes())
    }

    /** The schedule still has the first one as cancelled then. */
    @Test
    fun enteredAgain_underTheFirstIdAgain_isNoReturn() = runTest {
        val app = app()
        app.sync(again, b, other)
        app.news.markSeen(app.changes())
        app.sync(again, b, other.copy(title = "Other"))

        app.sync(a, b, other)

        assertEquals(listOf(PlanChange.EnteredAgain(a.id, a.title)), app.changes().map { it.change })
        assertEquals(emptyList(), app.announce())
    }

    private val twin = a.copy(id = SessionId("twin"), roomId = dive.id)

    /** The picked one of two sessions with the same title and start is deleted. */
    private suspend fun TestScope.leftWithTwin(
        state: PickState,
        twinState: PickState?,
        twin: Session = this@StoredPlanNewsTest.twin,
    ): App {
        val app = App(this)
        app.sync(a, twin, b, other)
        app.plan.setPick(a.id, state)
        app.plan.setPick(twin.id, twinState)
        app.sync(twin, b, other)
        return app
    }

    private fun UnseenChange.rooms() = oldRoom?.name to place

    @Test
    fun twinLeft_notPicked_isEnteredAgain() = runTest {
        val change = leftWithTwin(PickState.Maybe, twinState = null).announce().single()

        assertEquals(PlanChange.RoomChanged::class, change.change::class)
        assertEquals("fork" to "dive", change.rooms())
        assertTrue(change.isEnteredAgain)
    }

    @Test
    fun twinLeft_pickedToo_tellsOnlyTheOtherRoom() = runTest {
        val change = leftWithTwin(PickState.Going, PickState.Maybe).announce().single()

        assertEquals(PlanChange.RoomChanged::class, change.change::class)
        assertEquals("fork" to "dive", change.rooms())
        assertEquals(false, change.isEnteredAgain)
    }

    @Test
    fun twinLeft_pickedInTheSameRoom_isSilent() = runTest {
        val app = leftWithTwin(PickState.Going, PickState.Maybe, twin.copy(roomId = a.roomId, end = a.end + 1.hours))

        assertEquals(emptyList(), app.changes())
    }

    /** The visitor goes by that one already. */
    @Test
    fun twinLeft_pickedMoreFirmly_isSilent() = runTest {
        assertEquals(emptyList(), leftWithTwin(PickState.Maybe, PickState.Going).changes())
    }

    @Test
    fun twinLeft_roomChangesBack_isGone() = runTest {
        val app = leftWithTwin(PickState.Going, PickState.Maybe)

        app.sync(twin.copy(roomId = a.roomId), b, other)

        assertEquals(emptyList(), app.changes())
    }

    private val copyOfA = PickEntity(a.id.value, PickState.Going, a.title, a.start, a.end, place = "fork")

    /** A backup has the plan, but not the schedule. */
    private suspend fun TestScope.restored(): App = App(this).also { it.planDao.upsertPicks(listOf(copyOfA)) }

    @Test
    fun restored_enteredAgainSince_followsIt() = runTest {
        val app = restored()

        app.sync(again, b, other)

        assertEquals(setOf(again.id), app.plan.plan.first().picks.keys)
        assertEquals(listOf(again, b, other), app.schedule.sessions.first())
        assertEquals(listOf(enteredAgain), app.changes())
        assertEquals(emptyList(), app.announce())
    }

    /** The new phone loaded the schedule before the plan came. */
    @Test
    fun restored_enteredAgainInTheStoredSchedule_followsIt() = runTest {
        val app = App(this)
        app.sync(again, b, other)
        app.planDao.upsertPicks(listOf(copyOfA))

        app.sync(again, b, other)

        assertEquals(setOf(again.id), app.plan.plan.first().picks.keys)
        assertEquals(listOf(enteredAgain), app.changes())
    }

    @Test
    fun restored_enteredAgainInAnotherRoom_isTold() = runTest {
        val app = restored()

        app.sync(again.copy(roomId = dive.id), b, other)

        val change = app.announce().single()
        assertEquals(PlanChange.RoomChanged::class, change.change::class)
        assertEquals("dive" to true, change.place to change.isEnteredAgain)
    }

    @Test
    fun enteredAgain_thenCancelled_isCancelled() = runTest {
        val app = app()
        app.sync(again, b, other)

        app.sync(b, other)

        assertEquals(listOf(PlanChange.Cancelled(again.id, again.title)), app.announce().map { it.change })
    }

    /** Whoever sees one moment of it would take back the reminder and say that the session is cancelled. */
    @Test
    fun enteredAgain_atNoTime_looksCancelled() = runTest {
        val app = app()
        val seen = mutableListOf<List<Session>>()
        val changes = mutableListOf<UnseenChange>()
        backgroundScope.launch { app.schedule.sessions.collect { seen += it } }
        backgroundScope.launch { app.news.changes.collect { changes += it } }
        runCurrent()

        app.sync(again, b, other)
        runCurrent()

        assertEquals(setOf(again.id, b.id, other.id), seen.last().mapTo(HashSet()) { it.id })
        assertEquals(emptyList(), seen.flatten().filter { it.cancelled })
        assertEquals(setOf(enteredAgain), changes.toSet())
    }

    @Test
    fun enteredAgain_scheduleNotStored_waitsForTheNextUpdate() = runTest {
        val app = app()
        app.scheduleDao.isFull = true

        assertEquals(SyncResult.Failed(SyncError.Storage), app.trySync(again, b, other))
        assertEquals(setOf(again.id, b.id), app.plan.plan.first().picks.keys)
        assertEquals(setOf(again, b, other), app.schedule.sessions.first().toSet())

        app.scheduleDao.isFull = false
        app.sync(again, b, other)
        assertEquals(listOf(enteredAgain), app.changes())
        assertEquals(setOf(again, b, other), app.schedule.sessions.first().toSet())
    }

    /** What really happened between two versions of the schedule. */
    @Test
    fun enteredAgain_threeRealSessions_keepTheirPicks() = runTest {
        val space = Room(RoomId("32ff56eb-36ab-4377-8325-ca1b29b8dd0b"), "KliMathematik Augsburg space", Hall.Unknown, point = null)
        fun listed(id: String, title: String, start: String, room: Room? = null, text: String? = null) =
            session(id, title, Instant.parse("2026-12-$start:00+01:00")).copy(roomId = room?.id, locationText = text)
        val before = listOf(
            listed("e1c59430-5749-46b0-a9d3-38101518c990", "Emacs helpdesk", "27T12:00", text = "Emacs assembly table"),
            listed("f2c51a51-3330-49c9-a6bc-270c9a748a68", "Remembering Kanji and Hangul", "30T10:00"),
            listed("de8c963b-a2ea-4864-804e-20d29c9a2007", "Stories from the PGOM LD AD LD CD", "30T15:40", text = "KliMathematik Augsburg Assembly"),
        )
        val after = listOf(
            listed("7a84c92b-b089-49c1-92a4-68784d2aba6a", "Emacs helpdesk", "27T12:00"),
            listed("a104fd55-ba29-4bf6-8ae0-665d408820b2", "Remembering Kanji and Hangul", "30T10:00", space),
            listed("74b1a285-4557-4fe9-a620-560f739c37ba", "Stories from the PGOM LD AD LD CD", "30T15:40", space),
        )
        val app = App(this)
        app.sync(*before.toTypedArray(), other)
        before.zip(PickState.entries).forEach { (session, state) -> app.plan.setPick(session.id, state) }

        app.sync(other, *after.toTypedArray(), rooms = listOf(fork, space))

        val picks = app.plan.plan.first().picks
        assertEquals(after.map { it.id }.zip(PickState.entries).toMap(), picks.mapValues { it.value.state })
        assertEquals(before.map { it.id }, after.map { picks.getValue(it.id).previousId })
        assertEquals(after.toSet() + other, app.schedule.sessions.first().toSet())
        val changes = app.announce()
        assertEquals(changes, app.changes())
        assertEquals(after.map { it.id }, changes.map { it.id })
        assertEquals(listOf(null, space.name, space.name), changes.map { it.place })
        assertTrue(changes.all { it.change is PlanChange.RoomChanged && it.isEnteredAgain })
    }

    @Test
    fun changes_unplannedLater_areGone() = runTest {
        val app = app()
        app.sync(moved, b, other)

        app.plan.setPick(a.id, null)

        assertEquals(emptyList(), app.changes())
    }
}
