package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.data.network.MediaFeed
import app.taktfahrplan.core.data.network.MediaResult
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.testing.setWatched
import kotlin.test.assertFailsWith
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/** From the answer of the server to what the visitor is told, on real databases and a real file. */
class StoredRecordingNewsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()
    private val clock = FakeClock()
    private val sessions = listOf("a", "b", "c").mapIndexed { index, id -> session(id, start = noon + index.hours) }

    @AfterTest
    fun closeDatabases() = databases.close()

    private inner class App(test: TestScope) {
        private val scheduleDatabase = with(databases) { test.scheduleDatabase(folder.root.resolve("schedule.db")) }
        private val planDatabase = with(databases) { test.planDatabase(folder.root.resolve("plan.db")) }
        private val file = preferencesStore(test.backgroundScope) { folder.root.resolve("news.preferences_pb").toOkioPath() }
        private var out = emptySet<String>()
        private val feed = object : MediaFeed {
            override suspend fun streams() = MediaResult.Failed()

            override suspend fun recordings(etag: String?) =
                MediaResult.Fresh(out.associate { SessionId(it) to "https://media.ccc.de/v/$it" }, etag = null)
        }
        val plan = LocalPlanRepository(planDatabase, scheduleDatabase.dao(), Mutex(), test.backgroundScope)
        val news = StoredRecordingNews(file, planDatabase.dao(), clock)
        private val media = CachedMediaRepository(feed, scheduleDatabase.mediaDao(), clock, news::add)
        private val schedule = OfflineFirstScheduleRepository(
            fetch = { FeedResult.Fresh(sessions, mapOf(fork.id to fork), skipped = emptySet(), unlistedRooms = emptySet(), etag = null) },
            scheduleDao = scheduleDatabase.dao(),
            planDao = planDatabase.dao(),
            copying = Mutex(),
            seen = SeenSessions(
                preferencesStore(test.backgroundScope) { folder.root.resolve("seen.preferences_pb").toOkioPath() }, clock,
            ),
            scope = test.backgroundScope,
            clock = clock,
            appVersion = 1,
        )

        /** Everything but "c" is planned. */
        suspend fun plan() {
            schedule.sync()
            plan.setPick(SessionId("a"), PickState.WatchLater)
            plan.setPick(SessionId("b"), PickState.Going)
        }

        suspend fun release(vararg ids: String) {
            out = out + ids
            assertTrue(media.refreshRecordings())
        }

        suspend fun take(): List<String> {
            var told = emptyList<String>()
            news.tellNew { out -> told = out.map { it.id.value } }
            return told
        }
    }

    private suspend fun TestScope.app() = App(this).apply { plan() }

    @Test
    fun tellNew_recordingOfThePlan_isToldOnce() = runTest {
        val app = app()
        app.release()

        app.release("b", "c", "a")

        assertEquals(listOf("a", "b"), app.take())
        clock.advanceBy(1.days)
        assertEquals(emptyList(), app.take())
    }

    @Test
    fun tellNew_moreOnTheSameDay_waitForTheNext() = runTest {
        val app = app()
        app.release()
        app.release("b")
        assertEquals(listOf("b"), app.take())

        app.release("a")
        clock.advanceBy(3.hours)
        assertEquals(emptyList(), app.take())

        clock.advanceBy(1.days)
        assertEquals(listOf("a"), app.take())
    }

    @Test
    fun tellNew_sessionThatIsWatched_isNoNews() = runTest {
        val app = app()
        app.release()
        app.plan.setWatched(SessionId("a"), true)

        app.release("a", "b")

        assertEquals(listOf("b"), app.take())
    }

    @Test
    fun tellNew_firstAnswerOfTheServer_isNoNews() = runTest {
        val app = app()

        app.release("a", "b")

        assertEquals(emptyList(), app.take())
    }

    @Test
    fun tellNew_plannedAfterTheRecording_isNoNews() = runTest {
        val app = app()
        app.release()
        app.release("c")
        assertEquals(emptyList(), app.take())

        app.plan.setPick(SessionId("c"), PickState.WatchLater)

        assertEquals(emptyList(), app.take())
    }

    @Test
    fun tellNew_twoAtOnce_onlyOneGetsThem() = runTest {
        val app = app()
        app.release()
        app.release("a")

        val taken = List(2) { async { app.take() } }.awaitAll()

        assertEquals(setOf(emptyList(), listOf("a")), taken.toSet())
    }

    @Test
    fun tellNew_endsWhileShowing_showsThemAgain() = runTest {
        val app = app()
        app.release()
        app.release("a")

        assertFailsWith<IllegalStateException> { app.news.tellNew { error("The process ended") } }

        assertEquals(listOf("a"), app.take())
        assertEquals(emptyList(), app.take())
    }
}
