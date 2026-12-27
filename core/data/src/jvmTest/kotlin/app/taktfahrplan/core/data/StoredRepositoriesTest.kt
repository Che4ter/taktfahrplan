package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.taktfahrplan.core.data.db.DismissedEntity
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.RoomEntity
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.data.network.FeedError
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.IOException
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The repositories on real databases, with a made-up feed. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
class StoredRepositoriesTest : RepositoryContract() {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()

    @AfterTest
    fun closeDatabases() = databases.close()

    override fun TestScope.newInstallation(): Subject = stored()

    private fun TestScope.stored(
        scheduleDatabase: ScheduleDatabase = with(databases) { scheduleDatabase() },
        planDatabase: PlanDatabase = with(databases) { planDatabase() },
        seenStore: DataStore<Preferences> = seenStore(),
        appVersion: Long = 1,
    ) = Stored(this, scheduleDatabase, planDatabase, seenStore = seenStore, appVersion = appVersion)

    /** Each one a file of its own. */
    private fun TestScope.seenStore(): DataStore<Preferences> {
        val file = folder.newFolder().resolve("seen.preferences_pb").toOkioPath()
        return preferencesStore(CoroutineScope(StandardTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext[Job]))) { file }
    }

    private inner class Stored(
        scope: TestScope,
        val scheduleDatabase: ScheduleDatabase,
        val planDatabase: PlanDatabase,
        scheduleDao: ScheduleDao = scheduleDatabase.dao(),
        planDao: PlanDao = planDatabase.dao(),
        seenStore: DataStore<Preferences> = with(scope) { seenStore() },
        appVersion: Long = 1,
    ) : Subject {
        var answer: FeedResult = FeedResult.Failed(FeedError.Offline)
        var answerAfter = Duration.ZERO
        val sentEtags = mutableListOf<String?>()
        var bundled: BundledSchedule? = null
        private val copying = Mutex()

        override val plan = LocalPlanRepository(planDatabase, scheduleDao, copying, scope.backgroundScope)
        override val schedule = OfflineFirstScheduleRepository(
            fetch = { etag ->
                sentEtags += etag
                delay(answerAfter)
                answer
            },
            scheduleDao = scheduleDao,
            planDao = planDao,
            copying = copying,
            seen = SeenSessions(seenStore, clock),
            scope = scope.backgroundScope,
            clock = clock,
            appVersion = appVersion,
            mapping = StandardTestDispatcher(scope.testScheduler),
            onPlanUpdated = plan::refresh,
            bundled = { bundled },
        )
        override val requests get() = sentEtags.size

        override fun serve(sessions: List<Session>, rooms: List<Room>, duration: Duration) {
            answer = fresh(sessions, rooms)
            answerAfter = duration
        }

        override fun failWith(error: SyncError, duration: Duration) {
            answer = FeedResult.Failed(FeedError.valueOf(error.name))
            answerAfter = duration
        }
    }

    private fun fresh(
        sessions: List<Session>,
        rooms: List<Room> = listOf(fork),
        skipped: Set<SessionId> = emptySet(),
        unlistedRooms: Set<RoomId> = emptySet(),
        etag: String? = null,
    ) = FeedResult.Fresh(sessions, rooms.associateBy { it.id }, skipped, unlistedRooms, etag)

    private val a = session("a")
    private val b = session("b", start = noon + 1.hours)
    private val plannedB = PlannedSession(b.id, PickState.Going, b.title, b.start, b.end, "fork")

    private suspend fun Stored.sync(answer: FeedResult): SyncResult {
        this.answer = answer
        return schedule.sync()
    }

    @Test
    fun readers_ofEveryKind_shareOneTranslation() = runTest {
        val planDatabase = with(databases) { planDatabase() }
        val planDao = CountingPlanDao(planDatabase.dao())
        val stored = Stored(this, with(databases) { scheduleDatabase() }, planDatabase, planDao = planDao)
        with(stored.schedule) {
            listOf(sessions, syncState, syncState, session(a.id)).forEach { backgroundScope.launch { it.collect {} } }
        }

        stored.sync(fresh(listOf(a, b)))
        runCurrent()

        assertEquals(1, planDao.readers)
        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    /** Whoever syncs acts on the sessions next, also while a screen already shows the old ones. */
    @Test
    fun sync_whileSomeoneReads_returnsOnceTheSessionsAreNew() = runTest {
        val database = with(databases) { scheduleDatabase() }
        // At once, because waiting for the real database would give the readers time to catch up.
        val dao = object : ScheduleDao by database.dao() {
            override suspend fun state() = ScheduleStateEntity(etag = null, lastSuccess = clock.now())
        }
        val stored = Stored(this, database, with(databases) { planDatabase() }, dao)
        stored.sync(fresh(listOf(a)))
        backgroundScope.launch { stored.schedule.sessions.collect {} }
        runCurrent()

        stored.sync(fresh(listOf(a, b)))

        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    /** Every translation of the schedule for its readers takes the picks once. */
    private class CountingPlanDao(private val dao: PlanDao) : PlanDao by dao {
        var readers = 0
            private set

        override fun observePicks(): Flow<List<PickEntity>> {
            val picks = dao.observePicks()
            return flow {
                readers++
                emitAll(picks)
            }
        }
    }

    @Test
    fun sync_plannedSessionSkipped_keepsLastVersion() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b)))
        stored.plan.setPick(b.id, PickState.Going)

        stored.sync(fresh(listOf(a), skipped = setOf(b.id)))
        assertEquals(listOf(a, b), stored.schedule.sessions.first())

        stored.sync(fresh(listOf(a)))
        assertEquals(listOf(a, b.copy(cancelled = true)), stored.schedule.sessions.first())

        stored.sync(fresh(listOf(a), skipped = setOf(b.id)))
        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    @Test
    fun sync_unplannedSessionSkipped_keepsLastVersion() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b)))

        stored.sync(fresh(listOf(a), skipped = setOf(b.id, SessionId("never seen"))))

        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    @Test
    fun sync_plannedSessionSkippedWithoutCache_isNotCancelled() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b)))
        old.plan.setPick(b.id, PickState.Going)
        val rebuilt = stored(planDatabase = old.planDatabase)

        rebuilt.sync(fresh(listOf(a), skipped = setOf(b.id)))

        val shown = rebuilt.schedule.session(b.id).first()
        assertEquals(b.title to false, shown?.title to shown?.cancelled)
        assertEquals(mapOf(b.id to plannedB), rebuilt.plan.plan.first().picks)
    }

    @Test
    fun sync_etag_isStoredOnlyWithItsSchedule() = runTest {
        val stored = stored()
        stored.sync(FeedResult.Failed(FeedError.Offline))
        stored.sync(fresh(listOf(a, b, session("c")), etag = "one"))
        stored.sync(fresh(listOf(a), etag = "too small"))
        stored.sync(FeedResult.NotModified)
        stored.sync(fresh(listOf(a, b), etag = null))
        stored.sync(FeedResult.NotModified)

        assertEquals(listOf(null, null, "one", "one", "one", null), stored.sentEtags)
    }

    @Test
    fun sync_cancelledOnceStored_showsStoredSchedule() = runTest {
        val database = with(databases) { scheduleDatabase() }
        lateinit var syncing: Job
        val cancelling = object : ScheduleDao by database.dao() {
            override suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) {
                database.dao().replace(rows, state)
                syncing.cancel()
            }
        }
        val stored = Stored(this, database, with(databases) { planDatabase() }, cancelling)
        stored.answer = fresh(listOf(a, b), etag = "one")
        assertEquals(emptyList(), stored.schedule.sessions.first())

        syncing = launch { stored.schedule.sync() }
        syncing.join()

        assertTrue(syncing.isCancelled)
        assertEquals(SyncResult.Unchanged, stored.sync(FeedResult.NotModified))
        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    private val movedB = b.copy(start = b.start + 2.hours, end = b.end + 2.hours, roomId = null, locationText = "Foyer")
    private val plannedMovedB =
        PlannedSession(b.id, PickState.Going, movedB.title, movedB.start, movedB.end, movedB.locationText)

    /** Hands out session copies only once [released], as if the reader was slow. */
    private class SlowCopies(private val dao: ScheduleDao) : ScheduleDao by dao {
        var released = CompletableDeferred(Unit)

        override suspend fun copiesOf(ids: List<String>): List<SessionCopy> {
            val release = released
            return dao.copiesOf(ids).also { release.await() }
        }
    }

    /** Runs [change] so that it has read the old schedule when the one with [movedB] is stored. */
    private fun changeDuringSync(change: suspend (PlanRepository, removal: PlanChange) -> Unit) = runTest {
        val database = with(databases) { scheduleDatabase() }
        val dao = SlowCopies(database.dao())
        val stored = Stored(this, database, with(databases) { planDatabase() }, dao)
        stored.sync(fresh(listOf(a, b)))
        stored.plan.setPick(b.id, PickState.Going)
        val removal = stored.plan.setPick(b.id, null)
        stored.answer = fresh(listOf(a, movedB))

        dao.released = CompletableDeferred()
        val changing = launch { change(stored.plan, removal) }
        runCurrent()
        val blocked = dao.released
        dao.released = CompletableDeferred(Unit)
        val syncing = launch { stored.schedule.sync() }
        runCurrent()
        blocked.complete(Unit)
        changing.join()
        syncing.join()

        assertEquals(mapOf(b.id to plannedMovedB), stored.plan.plan.first().picks)
    }

    @Test
    fun setPick_duringSync_getsNewTimeAndPlace() = changeDuringSync { plan, _ -> plan.setPick(b.id, PickState.Going) }

    @Test
    fun undo_duringSync_getsNewTimeAndPlace() = changeDuringSync { plan, removal -> plan.undo(removal) }

    @Test
    fun sync_cancelledOnceStored_updatesPlan() = runTest {
        val database = with(databases) { scheduleDatabase() }
        var syncing: Job? = null
        val cancelling = object : ScheduleDao by database.dao() {
            override suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) {
                database.dao().replace(rows, state)
                syncing?.cancel()
            }
        }
        val stored = Stored(this, database, with(databases) { planDatabase() }, cancelling)
        stored.sync(fresh(listOf(a, b)))
        stored.plan.setPick(b.id, PickState.Going)
        stored.answer = fresh(listOf(a, movedB))

        syncing = launch { stored.schedule.sync() }
        syncing.join()

        assertEquals(mapOf(b.id to plannedMovedB), stored.plan.plan.first().picks)
    }

    @Test
    fun syncState_firstSuccess_comesNotBeforeItsSessions() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b)))
        old.plan.setPick(b.id, PickState.Going)
        val database = with(databases) { scheduleDatabase() }
        val slowToRead = object : ScheduleDao by database.dao() {
            override suspend fun read(): ScheduleRows {
                delay(1.seconds)
                return database.dao().read()
            }
        }
        val rebuilt = Stored(this, database, old.planDatabase, slowToRead)
        val sessionsWithSuccess = mutableListOf<List<Session>>()
        backgroundScope.launch {
            combine(rebuilt.schedule.sessions, rebuilt.schedule.syncState, ::Pair)
                .collect { (sessions, sync) -> if (sync.lastSuccess != null) sessionsWithSuccess += sessions }
        }

        rebuilt.sync(fresh(listOf(a, b)))
        runCurrent()

        assertEquals(setOf(listOf(a, b)), sessionsWithSuccess.toSet())
    }

    @Test
    fun syncState_storedSuccessIsLater_showsIt() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b)))
        clock.advanceBy(1.hours)
        stored.scheduleDatabase.dao().setLastSuccess(clock.now())

        assertEquals(clock.now(), stored.schedule.syncState.first().lastSuccess)
    }

    /** Closing a screen can cancel its change at any step. Once stored it cannot be taken back, so everyone has to see it. */
    @Test
    fun change_cancelledAtAnyStep_showsWhatIsStored() = runTest {
        val outcomes = (0..20).map { steps ->
            val stored = stored()
            stored.sync(fresh(listOf(a, b)))
            val shown = stored.plan.plan.stateIn(backgroundScope)
            val screen = SteppedDispatcher()
            val change = launch(screen) { stored.plan.setPick(b.id, PickState.Going) }

            repeat(steps) {
                screen.runNext()
                runCurrent()
            }
            change.cancel()
            while (screen.runNext()) runCurrent()

            val inDatabase = stored.planDatabase.dao().picks().map { SessionId(it.id) }.toSet()
            assertEquals(inDatabase, shown.value.picks.keys, "cancelled after $steps steps")
            inDatabase.size
        }

        assertEquals(setOf(0, 1), outcomes.toSet())
    }

    /** A main thread that is busy until the test lets it go on, one step at a time. */
    private class SteppedDispatcher : CoroutineDispatcher() {
        private val steps = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            steps += block
        }

        /** Returns `false` if there was nothing to do. */
        fun runNext(): Boolean = steps.removeFirstOrNull()?.run() != null
    }

    @Test
    fun dismiss_title_isStoredAndStays() = runTest {
        val stored = stored()
        val lego = session("lego-1", title = "Lego #1")
        stored.sync(fresh(listOf(a, lego)))
        val dao = stored.planDatabase.dao()

        stored.plan.dismiss(lego.repeatKey)
        stored.plan.dismiss("unknown")
        val dismissed = setOf(DismissedEntity(lego.repeatKey, "Lego #1"), DismissedEntity("unknown", title = null))
        assertEquals(dismissed, dao.dismissed().toSet())

        // The schedule no longer has the session, but the plan still knows its title.
        stored.sync(fresh(listOf(a)))
        stored.scheduleDatabase.dao().deleteSessions()
        stored.plan.undo(stored.plan.dismiss("knitting"))
        assertEquals(dismissed, dao.dismissed().toSet())
    }

    @Test
    fun sync_notModified_updatesOnlyTime() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b), etag = "one"))
        clock.advanceBy(1.hours)

        assertEquals(SyncResult.Unchanged, stored.sync(FeedResult.NotModified))

        assertEquals(SyncState(clock.now(), running = false, error = null), stored.schedule.syncState.first())
        assertEquals(clock.now(), stored.scheduleDatabase.dao().state()?.lastSuccess)
        assertEquals(listOf(a, b), stored.schedule.sessions.first())
    }

    /** The server writes the same schedule in another order every few minutes. */
    @Test
    fun sync_sameScheduleInAnotherOrder_updatesOnlyTimeAndEtag() = runTest {
        val database = with(databases) { scheduleDatabase() }
        var replaced = 0
        val counting = object : ScheduleDao by database.dao() {
            override suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) {
                replaced++
                database.dao().replace(rows, state)
            }
        }
        val stored = Stored(this, database, with(databases) { planDatabase() }, counting)
        val gone = session("gone")
        val saal = fork.copy(id = RoomId("room-saal"), name = "Saal")
        stored.sync(fresh(listOf(gone, a, b), rooms = listOf(fork, saal)))
        stored.sync(fresh(listOf(a, b), rooms = listOf(fork, saal), etag = "one"))
        val emissions = mutableListOf<List<Session>>()
        backgroundScope.launch { stored.schedule.sessions.collect(emissions::add) }
        runCurrent()
        clock.advanceBy(1.hours)

        assertEquals(SyncResult.Unchanged, stored.sync(fresh(listOf(b, a), rooms = listOf(saal, fork), etag = "two")))
        runCurrent()

        assertEquals(2, replaced)
        assertEquals(listOf(listOf(a, b)), emissions)
        assertEquals(clock.now(), stored.schedule.syncState.first().lastSuccess)
        assertEquals(ScheduleStateEntity("two", clock.now(), appVersion = 1), database.dao().state())

        val moved = b.copy(start = b.start + 1.minutes)
        assertEquals(SyncResult.Updated, stored.sync(fresh(listOf(moved, a), rooms = listOf(saal, fork), etag = "three")))
        assertEquals(listOf(moved, a), stored.schedule.sessions.first())
    }

    @Test
    fun sync_afterAnAppUpdate_loadsTheUnchangedScheduleOnce() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b), etag = "one"))
        val updated = stored(old.scheduleDatabase, old.planDatabase, appVersion = 2)
        assertEquals(listOf(a, b), updated.schedule.sessions.first())

        updated.sync(FeedResult.Failed(FeedError.Offline))
        assertEquals(listOf(a, b), updated.schedule.sessions.first())
        val translatedAnew = b.copy(title = "Better")
        updated.sync(fresh(listOf(a, translatedAnew), etag = "one"))
        assertEquals(listOf(a, translatedAnew), updated.schedule.sessions.first())
        updated.sync(FeedResult.NotModified)

        assertEquals(listOf(null, null, "one"), updated.sentEtags)
    }

    @Test
    fun sync_smallScheduleForHours_isAccepted() = runTest {
        val stored = stored()
        val all = (1..7).map { session("$it") }
        stored.sync(fresh(all, etag = "one"))

        // The number of sessions changes all the time.
        assertEquals(SyncResult.Failed(SyncError.Format), stored.sync(fresh(all.take(2), etag = "two")))
        clock.advanceBy(6.hours - 1.seconds)
        assertEquals(SyncResult.Failed(SyncError.Format), stored.sync(fresh(all.take(1), etag = "three")))
        clock.advanceBy(1.seconds)

        val restarted = stored(stored.scheduleDatabase, stored.planDatabase)
        assertEquals(SyncResult.Updated, restarted.sync(fresh(all.take(3), etag = "four")))
        assertEquals(all.take(3), restarted.schedule.sessions.first())
        assertEquals(listOf<String?>("one"), restarted.sentEtags)
    }

    @Test
    fun sync_smallScheduleWithBreaks_startsOver() = runTest {
        val stored = stored()
        val all = (1..7).map { session("$it") }
        val whole = fresh(all, etag = "one")
        val small = fresh(all.take(2), etag = "two")
        stored.sync(whole)

        for (between in listOf(whole, FeedResult.NotModified)) {
            stored.sync(small)
            clock.advanceBy(4.hours)
            stored.sync(between)
            clock.advanceBy(4.hours)
            assertEquals(SyncResult.Failed(SyncError.Format), stored.sync(small))
            stored.sync(whole)
        }
        assertEquals(all, stored.schedule.sessions.first())
    }

    @Test
    fun change_cancelledWhileAnotherRuns_isStored() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b)))
        val running = launch(start = CoroutineStart.UNDISPATCHED) { stored.plan.setPick(a.id, PickState.Going) }
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) { stored.plan.setPick(b.id, PickState.Going) }

        waiting.cancel()
        joinAll(running, waiting)

        assertEquals(setOf(a.id, b.id), stored.plan.plan.first().picks.keys)
    }

    @Test
    fun change_newPick_isReportedOnceStored() = runTest {
        val planDatabase = with(databases) { planDatabase() }
        val scheduleDatabase = with(databases) { scheduleDatabase() }
        stored(scheduleDatabase, planDatabase).sync(fresh(listOf(a, b)))
        val reports = mutableListOf<Pair<Set<SessionId>, Set<String>>>()
        val plan = LocalPlanRepository(planDatabase, scheduleDatabase.dao(), Mutex(), backgroundScope) { new ->
            reports += new to planDatabase.dao().picks().map { it.id }.toSet()
        }

        plan.setPick(a.id, PickState.Going)
        plan.setPick(a.id, PickState.Maybe)

        assertEquals(listOf(setOf(a.id) to setOf("a")), reports.toList())
    }

    /** An app update also places rooms that were cached before it, whatever the feed said. */
    @Test
    fun rooms_cachedBeforeTheirPlaceWasKnown_havePlaceWithoutDownload() = runTest {
        val stored = stored()
        val lounge = RoomId("fd9d8ea5-f5df-466b-aba0-7267aeacdc8b")
        val rows = ScheduleRows(sessions = emptyList(), rooms = listOf(RoomEntity(lounge.value, "c3lounge", Hall.B1, floor = 1)))
        stored.scheduleDatabase.dao().replace(rows, ScheduleStateEntity(etag = "one", lastSuccess = clock.now(), appVersion = 1))

        assertEquals(SyncResult.Unchanged, stored.sync(FeedResult.NotModified))

        assertEquals(Hall.A2 to 0, stored.schedule.rooms.first().getValue(lounge).let { it.hall to it.floor })
        assertEquals(listOf<String?>("one"), stored.sentEtags)
    }

    @Test
    fun rooms_placeOnlyInTheFeed_isThereOfflineToo() = runTest {
        val dome = Room(RoomId("dome"), "Dome", Hall.A4Upper, point = null, floor = 2)
        val old = stored()
        old.sync(fresh(listOf(a), rooms = listOf(fork, dome)))

        val restarted = stored(old.scheduleDatabase, old.planDatabase)

        assertEquals(mapOf(fork.id to fork, dome.id to dome), restarted.schedule.rooms.first())
    }

    @Test
    fun sync_roomOnlyNamedByItsEvents_keepsItsPlace() = runTest {
        val dome = Room(RoomId("dome"), "Dome", Hall.B3, point = null, floor = 1)
        val stored = stored()
        stored.sync(fresh(listOf(a), rooms = listOf(fork, dome)))

        val withoutPlace = dome.copy(name = "New dome", hall = Hall.Unknown, floor = null)
        repeat(2) {
            stored.sync(fresh(listOf(a), rooms = listOf(fork, withoutPlace), unlistedRooms = setOf(dome.id)))

            assertEquals(dome.copy(name = "New dome"), stored.schedule.rooms.first()[dome.id])
        }
        // A list that has the room but no place takes it back.
        stored.sync(fresh(listOf(a), rooms = listOf(fork, withoutPlace)))
        assertEquals(withoutPlace, stored.schedule.rooms.first()[dome.id])
    }

    @Test
    fun sync_notModifiedWithoutSchedule_isServerError() = runTest {
        assertEquals(SyncResult.Failed(SyncError.Server), stored().sync(FeedResult.NotModified))
    }

    @Test
    fun firstSync_slowServer_showsTheBundledScheduleWithItsTime() = runTest {
        val stored = stored()
        stored.bundled = BundledSchedule(fresh(listOf(a)), from = noon - 2.hours)
        stored.serve(listOf(a, b), listOf(fork), duration = 1.minutes)

        val sync = backgroundScope.launch { stored.schedule.sync() }
        advanceTimeBy(1.seconds)

        assertEquals(listOf(a), stored.schedule.sessions.first())
        assertEquals(SyncState(noon - 2.hours, running = true, error = null), stored.schedule.syncState.first())

        sync.join()
        assertEquals(listOf(a, b), stored.schedule.sessions.first())
        assertEquals(listOf<String?>(null), stored.sentEtags)
        // The visitor did not know the bundled one, so nothing has joined it.
        assertEquals(emptySet(), stored.schedule.newSessions.first())
    }

    @Test
    fun firstSync_offline_keepsTheBundledSchedule() = runTest {
        val stored = stored()
        stored.bundled = BundledSchedule(fresh(listOf(a)), from = noon - 2.hours)

        assertEquals(SyncResult.Failed(SyncError.Offline), stored.sync(FeedResult.Failed(FeedError.Offline)))

        assertEquals(listOf(a), stored.schedule.sessions.first())
        assertEquals(SyncState(noon - 2.hours, running = false, SyncError.Offline), stored.schedule.syncState.first())
    }

    @Test
    fun sync_withASchedule_ignoresTheBundledOne() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(b)))
        stored.bundled = BundledSchedule(fresh(listOf(a)), from = noon - 2.hours)

        stored.sync(FeedResult.Failed(FeedError.Offline))

        assertEquals(listOf(b), stored.schedule.sessions.first())
    }

    /** As after a backup was restored. The plan knows newer times than an old app does. */
    @Test
    fun firstSync_planWithPicks_waitsForTheServer() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b)))
        old.plan.setPick(b.id, PickState.Going)

        val restored = stored(planDatabase = old.planDatabase)
        restored.bundled = BundledSchedule(fresh(listOf(a, b.copy(start = noon))), from = noon - 2.hours)
        restored.sync(FeedResult.Failed(FeedError.Offline))

        assertEquals(mapOf(b.id to plannedB), restored.plan.plan.first().picks)
        assertEquals(null, restored.schedule.syncState.first().lastSuccess)
    }

    @Test
    fun sync_planBehindSchedule_catchesUpWithoutChange() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b), etag = "one"))
        stored.plan.setPick(b.id, PickState.Going)
        // As if the app was closed after the schedule was stored and before the plan was.
        val pick = stored.planDatabase.dao().picks().single()
        stored.planDatabase.dao().upsertPicks(listOf(pick.copy(title = "Old")))

        stored.sync(FeedResult.NotModified)

        assertEquals(mapOf(b.id to plannedB), stored.plan.plan.first().picks)
    }

    @Test
    fun plannedSession_cacheEmpty_keepsTitleTimeAndPlace() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b)))
        old.plan.setPick(b.id, PickState.Going)

        val rebuilt = stored(planDatabase = old.planDatabase)

        assertEquals(mapOf(b.id to plannedB), rebuilt.plan.plan.first().picks)
        val shown = rebuilt.schedule.sessions.first().single()
        val copy = PlannedSession(shown.id, PickState.Going, shown.title, shown.start, shown.end, shown.locationText)
        assertEquals(plannedB, copy)
        assertEquals(false, shown.cancelled)

        assertEquals(SyncResult.Failed(SyncError.Offline), rebuilt.sync(FeedResult.Failed(FeedError.Offline)))
        assertEquals(listOf(shown), rebuilt.schedule.sessions.first())

        rebuilt.plan.setPick(b.id, PickState.Maybe)
        assertEquals(mapOf(b.id to plannedB.copy(state = PickState.Maybe)), rebuilt.plan.plan.first().picks)
    }

    @Test
    fun newSessions_scheduleCacheRebuilt_areTheSame() = runTest {
        val seenStore = seenStore()
        val old = stored(seenStore = seenStore)
        old.sync(fresh(listOf(a)))
        old.sync(fresh(listOf(a, b)))

        val rebuilt = stored(seenStore = seenStore)
        rebuilt.sync(fresh(listOf(a, b, session("c"))))

        assertEquals(setOf(b.id, SessionId("c")), rebuilt.schedule.newSessions.first())
    }

    /** As after an update from a version of the app that did not remember them. */
    @Test
    fun newSessions_nothingRememberedButASchedule_areNone() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b)))

        val updated = stored(old.scheduleDatabase, old.planDatabase)
        updated.sync(FeedResult.NotModified)
        assertEquals(emptySet(), updated.schedule.newSessions.first())

        updated.sync(fresh(listOf(a, b, session("c"))))
        assertEquals(setOf(SessionId("c")), updated.schedule.newSessions.first())
    }

    /** The app was closed after the schedule was stored, and before the sessions were remembered. */
    @Test
    fun newSessions_missedByTheLastUpdate_areFoundByTheNext() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a)))
        val other = stored(stored.scheduleDatabase, stored.planDatabase)
        other.sync(fresh(listOf(a, b)))

        stored.sync(FeedResult.NotModified)

        assertEquals(setOf(b.id), stored.schedule.newSessions.first())
    }

    @Test
    fun newSessions_whileCollected_endByThemselves() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a)))
        stored.sync(fresh(listOf(a, b)))
        val seen = mutableListOf<Set<SessionId>>()
        backgroundScope.launch { stored.schedule.newSessions.toList(seen) }
        runCurrent()

        clock.advanceBy(24.hours)
        delay(1.minutes)
        runCurrent()

        assertEquals(listOf(setOf(b.id), emptySet()), seen)
    }

    @Test
    fun sync_seenSessionsCannotBeStored_stillShowsTheSchedule() = runTest {
        val stored = stored(seenStore = BrokenStore)

        assertEquals(SyncResult.Updated, stored.sync(fresh(listOf(a))))
        stored.schedule.markOpened(a.id)

        assertEquals(listOf(a), stored.schedule.sessions.first())
        assertEquals(emptySet(), stored.schedule.newSessions.first())
    }

    @Test
    fun sync_seenSessionsTakeLongToStore_showsTheScheduleBefore() = runTest {
        val stored = stored(seenStore = SlowStore)
        val shown = mutableListOf<List<Session>>()
        backgroundScope.launch { stored.schedule.sessions.toList(shown) }
        runCurrent()
        stored.serve(listOf(a), listOf(fork), Duration.ZERO)
        val sync = backgroundScope.launch { stored.schedule.sync() }
        delay(1.minutes)

        assertEquals(listOf(a), shown.last())
        assertTrue(sync.isActive)
    }

    private object SlowStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(emptyPreferences())

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            delay(1.hours)
            return transform(emptyPreferences())
        }
    }

    private object BrokenStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("The test asked for it") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("The test asked for it")
    }

    @Test
    fun sync_scheduleCacheRebuilt_planUntouched() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b), etag = "one"))
        old.plan.setPick(b.id, PickState.Going)
        old.plan.dismiss("lego")
        val plan = old.plan.plan.first()
        val rebuilt = stored(planDatabase = old.planDatabase)

        rebuilt.sync(fresh(listOf(a, b), etag = "one"))

        assertEquals(null, rebuilt.sentEtags.single())
        assertEquals(plan, rebuilt.plan.plan.first())
        assertEquals(listOf(a, b), rebuilt.schedule.sessions.first())

        rebuilt.sync(fresh(listOf(a)))
        assertEquals(b.copy(cancelled = true), rebuilt.schedule.session(b.id).first())
    }
}
