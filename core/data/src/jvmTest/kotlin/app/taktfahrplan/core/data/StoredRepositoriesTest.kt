package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.network.FeedError
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** The repositories on real databases, with a made-up feed. */
class StoredRepositoriesTest : RepositoryContract() {
    private val databases = TestDatabases()

    @AfterTest
    fun closeDatabases() = databases.close()

    override fun TestScope.newInstallation(): Subject = stored()

    private fun TestScope.stored(
        scheduleDatabase: ScheduleDatabase = with(databases) { scheduleDatabase() },
        planDatabase: PlanDatabase = with(databases) { planDatabase() },
    ) = Stored(this, scheduleDatabase, planDatabase)

    private inner class Stored(
        scope: TestScope,
        val scheduleDatabase: ScheduleDatabase,
        val planDatabase: PlanDatabase,
        scheduleDao: ScheduleDao = scheduleDatabase.dao(),
    ) : Subject {
        var answer: FeedResult = FeedResult.Failed(FeedError.Offline)
        var answerAfter = Duration.ZERO
        val sentEtags = mutableListOf<String?>()

        override val schedule = OfflineFirstScheduleRepository(
            fetch = { etag ->
                sentEtags += etag
                delay(answerAfter)
                answer
            },
            scheduleDao = scheduleDao,
            planDao = planDatabase.dao(),
            scope = scope.backgroundScope,
            clock = clock,
            mapping = StandardTestDispatcher(scope.testScheduler),
        )
        override val plan = LocalPlanRepository(planDatabase, scheduleDatabase.dao())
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
        etag: String? = null,
    ) = FeedResult.Fresh(sessions, rooms.associateBy { it.id }, skipped, etag)

    private val a = session("a")
    private val b = session("b", start = noon + 1.hours)
    private val plannedB = PlannedSession(b.id, PickState.Going, b.title, b.start, b.end, "fork")

    private suspend fun Stored.sync(answer: FeedResult): SyncResult {
        this.answer = answer
        return schedule.sync()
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
    fun sync_roomLeavesWithPlannedSession_keepsItsName() = runTest {
        val stored = stored()
        val elsewhere = b.copy(roomId = RoomId("lounge"))
        val lounge = fork.copy(id = RoomId("lounge"), name = "Lounge")
        stored.sync(fresh(listOf(a, elsewhere), rooms = listOf(fork, lounge)))
        stored.plan.setPick(b.id, PickState.Going)

        stored.sync(fresh(listOf(a), rooms = listOf(fork)))

        assertEquals("Lounge", stored.schedule.rooms.first()[lounge.id]?.name)
        assertEquals("Lounge", stored.plan.plan.first().picks[b.id]?.place)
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

    @Test
    fun sync_notModifiedWithoutSchedule_isServerError() = runTest {
        assertEquals(SyncResult.Failed(SyncError.Server), stored().sync(FeedResult.NotModified))
    }

    @Test
    fun sync_planBehindSchedule_catchesUpWithoutChange() = runTest {
        val stored = stored()
        stored.sync(fresh(listOf(a, b), etag = "one"))
        stored.plan.setPick(b.id, PickState.Going)
        // As if the app was closed after the schedule was stored and before the plan was.
        val pick = stored.planDatabase.dao().picks().single()
        stored.planDatabase.dao().upsertPick(pick.copy(title = "Old"))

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

        rebuilt.plan.setPick(b.id, PickState.Maybe)
        assertEquals(mapOf(b.id to plannedB.copy(state = PickState.Maybe)), rebuilt.plan.plan.first().picks)
    }

    @Test
    fun sync_scheduleCacheRebuilt_planUntouched() = runTest {
        val old = stored()
        old.sync(fresh(listOf(a, b), etag = "one"))
        old.plan.setPick(b.id, PickState.Going)
        old.plan.dismiss("lego")
        val plan = old.plan.snapshot()
        val rebuilt = stored(planDatabase = old.planDatabase)

        rebuilt.sync(fresh(listOf(a, b), etag = "one"))

        assertEquals(null, rebuilt.sentEtags.single())
        assertEquals(plan, rebuilt.plan.snapshot())
        assertEquals(listOf(a, b), rebuilt.schedule.sessions.first())

        rebuilt.sync(fresh(listOf(a)))
        assertEquals(b.copy(cancelled = true), rebuilt.schedule.session(b.id).first())
    }
}
