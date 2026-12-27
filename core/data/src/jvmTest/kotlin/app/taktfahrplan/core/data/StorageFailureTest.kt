package app.taktfahrplan.core.data

import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.sqlite.throwSQLiteException
import app.cash.turbine.test
import app.taktfahrplan.core.data.db.DismissedEntity
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.RebuildingSQLiteDriver
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.setPick
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** A full device, a damaged file or a database of another version must not end the app. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
class StorageFailureTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()
    private val clock = FakeClock()
    private val copying = Mutex()
    private val a = session("a")
    private val b = session("b")
    private var answer: FeedResult = fresh(listOf(a, b))

    @AfterTest
    fun closeDatabases() = databases.close()

    private fun fresh(sessions: List<Session>) =
        FeedResult.Fresh(sessions, mapOf(fork.id to fork), skipped = emptySet(), unlistedRooms = emptySet(), etag = "one")

    private fun TestScope.repository(
        dao: ScheduleDao,
        plan: PlanDatabase = with(databases) { planDatabase() },
        scope: CoroutineScope = backgroundScope,
    ) = OfflineFirstScheduleRepository(
        fetch = { answer },
        scheduleDao = dao,
        planDao = plan.dao(),
        copying = copying,
        seen = SeenSessions(folder.newFolder().let { preferencesStore(scope) { it.resolve("seen.preferences_pb").toOkioPath() } }, clock),
        scope = scope,
        clock = clock,
        appVersion = 1,
        mapping = StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.failingDao() = FailingScheduleDao(with(databases) { scheduleDatabase() }.dao())

    /** Fails as if the device was broken, for reads and writes on their own. */
    private class FailingScheduleDao(private val dao: ScheduleDao) : ScheduleDao by dao {
        var readsFail = false
        var writesFail = false

        override fun observeState(): Flow<ScheduleStateEntity?> = flow {
            failIf(readsFail)
            emitAll(dao.observeState())
        }

        override suspend fun read(): ScheduleRows = failIf(readsFail).let { dao.read() }

        override suspend fun state(): ScheduleStateEntity? = failIf(readsFail).let { dao.state() }

        override suspend fun copiesOf(ids: List<String>): List<SessionCopy> =
            failIf(readsFail).let { dao.copiesOf(ids) }

        override suspend fun titlesOf(repeatKeys: List<String>): List<DismissedEntity> =
            failIf(readsFail).let { dao.titlesOf(repeatKeys) }

        override suspend fun setLastSuccess(lastSuccess: Instant) =
            failIf(writesFail).let { dao.setLastSuccess(lastSuccess) }

        override suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) =
            failIf(writesFail).let { dao.replace(rows, state) }

        private fun failIf(failing: Boolean) {
            if (failing) throwSQLiteException(13, "database or disk is full")
        }
    }

    @Test
    fun sync_storageFailure_reportsStorage() = runTest {
        val dao = failingDao()
        val schedule = repository(dao)
        schedule.sync()
        val loadedAt = clock.now()
        clock.advanceBy(1.hours)
        dao.writesFail = true

        for (next in listOf(fresh(listOf(a)), FeedResult.NotModified)) {
            answer = next
            assertEquals(SyncResult.Failed(SyncError.Storage), schedule.sync())
            assertEquals(SyncState(loadedAt, running = false, SyncError.Storage), schedule.syncState.first())
            assertEquals(listOf(a, b), schedule.sessions.first())
        }

        dao.writesFail = false
        dao.readsFail = true
        assertEquals(SyncResult.Failed(SyncError.Storage), schedule.sync())

        dao.readsFail = false
        answer = fresh(listOf(a))
        assertEquals(SyncResult.Updated, schedule.sync())
        assertEquals(SyncState(clock.now(), running = false, error = null), schedule.syncState.first())
        assertEquals(listOf(a), schedule.sessions.first())
    }

    @Test
    fun start_storageFailure_doesNotCrash() = runTest {
        val dao = failingDao().apply {
            readsFail = true
            writesFail = true
        }
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(
            StandardTestDispatcher(testScheduler) + Job() + CoroutineExceptionHandler { _, e -> uncaught += e },
        )
        val schedule = repository(dao, scope = scope)

        ScheduleSync(schedule, scope, clock).start()
        runCurrent()

        assertEquals(SyncError.Storage, schedule.syncState.first().error)
        assertEquals(emptyList(), schedule.sessions.first())
        assertEquals(emptyMap(), schedule.rooms.first())
        assertEquals(emptyList(), uncaught)
        scope.coroutineContext[Job]?.cancelAndJoin()
    }

    @Test
    fun sessions_readFailure_recoversWithoutSync() = runTest {
        val dao = failingDao()
        repository(dao).sync()
        dao.readsFail = true

        val restarted = repository(dao)
        restarted.sessions.test {
            assertEquals(emptyList(), awaitItem())
            dao.readsFail = false
            assertEquals(listOf(a, b), awaitItem())
        }
        assertEquals(clock.now(), restarted.syncState.first().lastSuccess)
    }

    @Test
    fun sync_readFailedBefore_showsScheduleAtOnce() = runTest {
        val dao = failingDao()
        repository(dao).sync()
        dao.readsFail = true
        val restarted = repository(dao)
        assertEquals(emptyList(), restarted.sessions.first())
        dao.readsFail = false
        answer = FeedResult.NotModified

        assertEquals(SyncResult.Unchanged, restarted.sync())

        assertEquals(listOf(a, b), restarted.sessions.first())
    }

    @Test
    fun planChanges_scheduleUnreadable_useTheKnownCopy() = runTest {
        val dao = failingDao()
        val planDatabase = with(databases) { planDatabase() }
        repository(dao, planDatabase).sync()
        val plan = LocalPlanRepository(planDatabase, dao, copying, backgroundScope)
        plan.setPick(a.id, PickState.Going)
        dao.readsFail = true

        plan.setPick(a.id, PickState.Maybe)
        assertEquals(mapOf(a.id to PickState.Maybe), plan.plan.first().picks.mapValues { it.value.state })
        assertEquals(a.start, plan.plan.first().picks[a.id]?.start)

        val before = plan.plan.first()
        val removal = plan.setPick(a.id, null)
        val dismissal = plan.dismiss("lego")
        assertEquals(setOf("lego"), plan.plan.first().dismissed)
        plan.undo(dismissal)
        plan.undo(removal)
        assertEquals(before, plan.plan.first())

        // Nothing knows the time of a new pick, so it must not vanish in silence.
        assertFailsWith<StorageException> { plan.setPick(b.id, PickState.Going) }
        assertEquals(before, plan.plan.first())
    }

    @Test
    fun change_onePickFails_plansNone() = runTest {
        val dao = failingDao()
        val planDatabase = with(databases) { planDatabase() }
        repository(dao, planDatabase).sync()
        val plan = LocalPlanRepository(planDatabase, dao, copying, backgroundScope)
        val both = listOf(a, b)

        dao.readsFail = true
        assertFailsWith<StorageException> { plan.change { it.withNewPicks(both, PickState.Maybe) } }
        dao.readsFail = false

        planDatabase.useWriterConnection { connection ->
            connection.usePrepared(
                "CREATE TEMP TRIGGER full BEFORE INSERT ON pick WHEN (SELECT COUNT(*) FROM pick) = 1 " +
                    "BEGIN SELECT RAISE(ABORT, 'full'); END",
            ) { it.step() }
        }
        assertFailsWith<StorageException> { plan.change { it.withNewPicks(both, PickState.Maybe) } }

        assertEquals(emptyMap(), plan.plan.first().picks)
    }

    @Test
    fun scheduleCache_corruptedFile_isRebuilt() = runTest {
        val damages = mapOf<String, (File) -> Unit>(
            "no database" to { it.writeText("This is not a database. ".repeat(1000)) },
            "damaged pages" to { file ->
                val bytes = file.readBytes()
                bytes.fill(0x5A, fromIndex = 4096)
                file.writeBytes(bytes)
            },
            "cut off" to { file -> file.writeBytes(file.readBytes().copyOf(5000)) },
        )
        for ((name, damage) in damages) {
            val file = folder.newFolder().resolve("schedule.db")
            val rows = ScheduleRows(List(200) { session("$it").toEntity(position = it) }, emptyList())
            with(databases) { scheduleDatabase(file) }.dao().replace(rows, ScheduleStateEntity("old", clock.now()))
            databases.close()
            damage(file)
            File("${file.path}-wal").writeText("left over")
            File("${file.path}-shm").writeText("left over")

            val schedule = repository(with(databases) { scheduleDatabase(file) }.dao())

            assertEquals(emptyList(), schedule.sessions.first(), name)
            assertEquals(null, schedule.syncState.first().lastSuccess, name)
            assertEquals(SyncResult.Updated, schedule.sync(), name)
            assertEquals(listOf(a, b), schedule.sessions.first(), name)
        }
    }

    @Test
    fun rebuildingDriver_secondDamage_leavesFile() {
        val file = folder.root.resolve("schedule.db")
        val driver = RebuildingSQLiteDriver(BundledSQLiteDriver())
        file.writeText("This is not a database. ".repeat(1000))
        driver.open(file.path).use { it.execSQL("CREATE TABLE one (id INTEGER)") }

        file.writeText("Broken again. ".repeat(1000))
        val broken = file.readBytes()
        driver.open(file.path).close()

        assertContentEquals(broken, file.readBytes())
    }

    @Test
    fun planDatabase_corruptedFile_scheduleStillWorks() = runTest {
        val file = folder.root.resolve("plan.db")
        file.writeText("This is not a database. ".repeat(1000))
        val before = file.readBytes()

        checkScheduleWorksWithoutPlan(file, PlanState.Unreadable)

        assertContentEquals(before, file.readBytes())
    }

    @Test
    fun planDatabase_unknownVersion_scheduleStillWorks() = runTest {
        val file = folder.root.resolve("plan.db")
        BundledSQLiteDriver().open(file.path).use {
            it.execSQL("CREATE TABLE pick (title TEXT)")
            it.execSQL("INSERT INTO pick VALUES ('From a newer app')")
            it.execSQL("PRAGMA user_version = 99")
        }

        checkScheduleWorksWithoutPlan(file, PlanState.FromNewerApp)

        BundledSQLiteDriver().open(file.path).use { connection ->
            connection.prepare("SELECT title FROM pick").use {
                it.step()
                assertEquals("From a newer app", it.getText(0))
            }
        }
    }

    private suspend fun TestScope.checkScheduleWorksWithoutPlan(planFile: File, expected: PlanState) {
        val planDatabase = with(databases) { planDatabase(planFile) }
        val scheduleDao = with(databases) { scheduleDatabase() }.dao()
        val schedule = repository(scheduleDao, planDatabase)
        val plan = LocalPlanRepository(planDatabase, scheduleDao, copying, backgroundScope)

        assertEquals(SyncResult.Updated, schedule.sync())
        assertEquals(listOf(a, b), schedule.sessions.first())
        assertEquals(null, schedule.syncState.first().error)
        assertEquals(Plan(emptyMap(), emptyList(), emptySet()), plan.plan.first())
        assertEquals(expected, plan.planState.first())
        assertFailsWith<StorageException> { plan.setPick(a.id, PickState.Going) }
        assertFailsWith<StorageException> { plan.dismiss("lego") }
        assertFailsWith<StorageException> { plan.change { it } }
        databases.close()
    }
}
