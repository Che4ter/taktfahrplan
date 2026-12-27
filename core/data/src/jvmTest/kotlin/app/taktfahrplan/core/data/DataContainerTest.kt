package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.network.HttpMediaFeed
import app.taktfahrplan.core.data.network.ScheduleFeed
import app.taktfahrplan.core.data.network.feedClient
import app.taktfahrplan.core.data.network.realFeed
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** The container as the app builds it, with files, a local server and the real feed. */
class DataContainerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()
    private val server = MockWebServer()
    private val client = feedClient(version = "1.2.3")
    private val job = Job()

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun close() {
        databases.close()
        server.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun TestScope.container(): DataContainer = with(databases) {
        val scope = CoroutineScope(Dispatchers.Default + job)
        StoredDataContainer(
            scheduleDatabase = scheduleDatabase(folder.root.resolve("schedule.db")),
            planDatabase = planDatabase(folder.root.resolve("plan.db")),
            settingsStore = preferencesStore(scope) { folder.root.resolve("settings.preferences_pb").toOkioPath() },
            positionStore = preferencesStore(scope) { folder.root.resolve("position.preferences_pb").toOkioPath() },
            seenStore = preferencesStore(scope) { folder.root.resolve("seen.preferences_pb").toOkioPath() },
            newsStore = preferencesStore(scope) { folder.root.resolve("news.preferences_pb").toOkioPath() },
            fetchSchedule = ScheduleFeed(client, server.url("/"))::fetch,
            mediaFeed = HttpMediaFeed({ client }, server.url("/streams"), server.url("/recordings")),
            isMetered = { false },
            readNavi = { null },
            scope = scope,
            clock = FakeClock(),
            appVersion = 1,
            bundledSchedule = { null },
        )
    }

    @Test
    fun container_repositories_areSingletons() = runTest {
        val container = container()

        assertSame(container.scheduleRepository, container.scheduleRepository)
        assertSame(container.planRepository, container.planRepository)
        assertSame(container.settingsRepository, container.settingsRepository)
        assertSame(container.positionRepository, container.positionRepository)
        assertSame(container.mediaRepository, container.mediaRepository)
        assertSame(container.planNews, container.planNews)
        assertSame(container.scheduleSync, container.scheduleSync)
        assertSame(container.whatsNext, container.whatsNext)
        job.cancelAndJoin()
    }

    @Test
    fun container_startSync_downloadReachesSessions() = runTest {
        server.enqueue(MockResponse(headers = headersOf("ETag", "\"one\""), body = realFeed))
        val container = container()

        container.scheduleSync.start()

        assertEquals(congressSessions(), container.scheduleRepository.sessions.first { it.isNotEmpty() })
        assertEquals(congressRooms(), container.scheduleRepository.rooms.first())

        val keynote = congressSessions().first()
        container.planRepository.setPick(keynote.id, PickState.Going)
        val pick = container.planRepository.plan.first().picks.getValue(keynote.id)
        assertEquals(keynote.title to congressRooms()[keynote.roomId]?.name, pick.title to pick.place)
        val outlook = container.whatsNext.outlook.first { it.plan.picks.isNotEmpty() }
        val (access, inFork) = listOf("access", "fork").map { name -> outlook.rooms.values.first { it.name == name } }
        assertEquals(false, outlook.walking.between(access.id, inFork.id)?.isEstimate)
        job.cancelAndJoin()
    }

    /** The voc also records what the schedule did not announce. */
    @Test
    fun container_recordingPublished_sessionCountsAsRecorded() = runTest {
        val session = congressSessions().first { !it.recordingPlanned }
        server.enqueue(MockResponse(body = realFeed))
        val published = """{ "guid": "${session.id.value}", "frontend_link": "https://media.ccc.de/v/40c3-a" }"""
        server.enqueue(MockResponse(body = """{ "events": [ $published ] }"""))
        val container = container()
        container.scheduleRepository.sync()
        val before = container.scheduleRepository.sessions.first()

        container.mediaRepository.refreshRecordings(maxAge = Duration.ZERO)

        val shown = withContext(Dispatchers.Default) {
            withTimeoutOrNull(5.seconds) { container.scheduleRepository.sessions.first { it != before } }
        }
        assertEquals(congressSessions().map { if (it.id == session.id) it.copy(recordingPlanned = true) else it }, shown)
        job.cancelAndJoin()
    }
}
