package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.network.MediaFeed
import app.taktfahrplan.core.data.network.MediaResult
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class CachedMediaRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()
    private val clock = FakeClock()
    private val feed = TestMediaFeed()
    private val forkStream = mapOf(fork.id to StreamRoom("https://streaming.media.ccc.de/40c3/fork", isStreaming = true, SessionId("a")))
    private val recordingOfA = mapOf(SessionId("a") to "https://media.ccc.de/v/40c3-a")

    @AfterTest
    fun closeDatabases() = databases.close()

    private fun TestScope.repository() =
        CachedMediaRepository(feed, with(databases) { scheduleDatabase(folder.root.resolve("schedule.db")).mediaDao() }, clock)

    @Test
    fun media_beforeAnyRefresh_isEmpty() = runTest {
        assertEquals(Media.Empty, repository().media.first())
    }

    @Test
    fun media_refreshed_isStoredForTheNextStart() = runTest {
        feed.streams = MediaResult.Fresh(forkStream, etag = null)
        feed.recordings = MediaResult.Fresh(recordingOfA, etag = "one")
        val repository = repository()

        assertTrue(repository.refreshStreams())
        assertTrue(repository.refreshRecordings())

        val expected = Media(forkStream, clock.now(), recordingOfA)
        assertEquals(expected, repository.media.first())
        databases.close()
        assertEquals(expected, repository().media.first())
    }

    @Test
    fun refresh_serverUnreachable_changesNothing() = runTest {
        feed.streams = MediaResult.Fresh(forkStream, etag = null)
        feed.recordings = MediaResult.Fresh(recordingOfA, etag = "one")
        val repository = repository()
        repository.refreshStreams()
        repository.refreshRecordings()
        val before = repository.media.first()
        clock.advanceBy(20.minutes)
        feed.streams = MediaResult.Failed()
        feed.recordings = MediaResult.Failed()

        assertFalse(repository.refreshStreams())
        assertFalse(repository.refreshRecordings())

        assertEquals(before, repository.media.first())
    }

    @Test
    fun refreshStreams_withoutAny_removesTheOldOnes() = runTest {
        feed.streams = MediaResult.Fresh(forkStream, etag = null)
        val repository = repository()
        repository.refreshStreams()
        feed.streams = MediaResult.Fresh(emptyMap(), etag = null)

        assertTrue(repository.refreshStreams())

        assertEquals(emptyMap(), repository.media.first().streams)
    }

    @Test
    fun refreshRecordings_notModified_keepsThemAndSendsTheEtag() = runTest {
        feed.recordings = MediaResult.Fresh(recordingOfA, etag = "one")
        val repository = repository()
        repository.refreshRecordings()
        clock.advanceBy(20.minutes)
        feed.recordings = MediaResult.NotModified

        assertTrue(repository.refreshRecordings(15.minutes))
        assertTrue(repository.refreshRecordings(15.minutes))

        assertEquals(listOf(null, "one"), feed.etags)
        assertEquals(recordingOfA, repository.media.first().recordings)
    }

    @Test
    fun refreshRecordings_notModifiedWithoutAny_fails() = runTest {
        feed.recordings = MediaResult.NotModified

        assertFalse(repository().refreshRecordings())
    }

    @Test
    fun refreshRecordings_fewer_replacesThemButNeverAllAtOnce() = runTest {
        val two = recordingOfA + (SessionId("b") to "https://media.ccc.de/v/40c3-b")
        feed.recordings = MediaResult.Fresh(two, etag = null)
        val repository = repository()
        repository.refreshRecordings()

        feed.recordings = MediaResult.Fresh(recordingOfA, etag = null)
        assertTrue(repository.refreshRecordings())
        feed.recordings = MediaResult.Fresh(emptyMap(), etag = null)
        assertFalse(repository.refreshRecordings())

        assertEquals(recordingOfA, repository.media.first().recordings)
    }

    @Test
    fun refresh_youngEnough_makesNoRequest() = runTest {
        val repository = repository()
        repository.refreshStreams()
        clock.advanceBy(5.minutes)
        assertTrue(repository.refreshStreams(5.minutes))
        assertEquals(1, feed.streamRequests)

        clock.advanceBy(1.seconds)
        repository.refreshStreams(5.minutes)
        assertEquals(2, feed.streamRequests)

        clock.advanceBy((-10).minutes)
        repository.refreshStreams(5.minutes)
        assertEquals(3, feed.streamRequests)
    }

    /** Asks every minute for [minutes], and returns in which of them a request went out. */
    private suspend fun minutesWithRequest(minutes: Int, requests: () -> Int, refresh: suspend () -> Unit): List<Int> =
        (0..minutes).filter {
            val before = requests()
            refresh()
            clock.advanceBy(1.minutes)
            requests() > before
        }

    @Test
    fun refresh_failsForHours_asksLessAndLess() = runTest {
        feed.streams = MediaResult.Failed()
        feed.recordings = MediaResult.Failed()
        val repository = repository()

        val expected = listOf(0, 1, 3, 8, 23, 53, 83, 113)
        assertEquals(expected, minutesWithRequest(120, { feed.streamRequests }) { repository.refreshStreams(5.minutes) })
        assertEquals(expected, minutesWithRequest(120, { feed.etags.size }) { repository.refreshRecordings(30.minutes) })
    }

    @Test
    fun refresh_offlineForHours_keepsTryingEveryFiveMinutes() = runTest {
        feed.streams = MediaResult.Offline
        val repository = repository()

        val requests = minutesWithRequest(24, { feed.streamRequests }) { repository.refreshStreams(5.minutes) }

        assertEquals(listOf(0, 1, 3, 8, 13, 18, 23), requests)
    }

    @Test
    fun refresh_connectionLostInBetween_countsApartFromTheServer() = runTest {
        feed.streams = MediaResult.Offline
        val repository = repository()
        minutesWithRequest(8, { feed.streamRequests }) { repository.refreshStreams(5.minutes) }
        feed.streams = MediaResult.Failed()
        clock.advanceBy(5.minutes)

        assertEquals(listOf(0, 1, 3), minutesWithRequest(5, { feed.streamRequests }) { repository.refreshStreams(5.minutes) })
    }

    @Test
    fun onAppOpened_triesAtOnceOnlyAfterALostConnection() = runTest {
        feed.streams = MediaResult.Offline
        feed.recordings = MediaResult.Failed()
        val repository = repository()
        suspend fun refresh(): Pair<Int, Int> {
            repository.refreshStreams(5.minutes)
            repository.refreshRecordings(30.minutes)
            return feed.streamRequests to feed.etags.size
        }
        assertEquals(1 to 1, refresh())
        assertEquals(1 to 1, refresh())

        repository.onAppOpened()

        assertEquals(2 to 1, refresh())
    }

    @Test
    fun refreshStreams_slowAnswer_countsFromTheRequest() = runTest {
        val repository = repository()
        val asked = clock.now()
        feed.whileLoading = { clock.advanceBy(20.seconds) }

        repository.refreshStreams()
        repository.refreshRecordings()

        assertEquals(asked, repository.media.first().streamsLoaded)
    }

    @Test
    fun refresh_worksAgain_startsWithShortPauses() = runTest {
        feed.streams = MediaResult.Failed()
        val repository = repository()
        minutesWithRequest(8, { feed.streamRequests }) { repository.refreshStreams(5.minutes) }

        feed.streams = MediaResult.Fresh(forkStream, etag = null)
        assertTrue(repository.refreshStreams())
        feed.streams = MediaResult.Failed()
        clock.advanceBy(6.minutes)

        assertEquals(listOf(0, 1, 3), minutesWithRequest(5, { feed.streamRequests }) { repository.refreshStreams(5.minutes) })
    }

    @Test
    fun refresh_serverAsksForPatience_waits() = runTest {
        feed.streams = MediaResult.Failed(retryAfter = 20.minutes)
        val repository = repository()

        val requests = minutesWithRequest(45, { feed.streamRequests }) { repository.refreshStreams(5.minutes) }

        assertEquals(listOf(0, 20, 40), requests)
    }

    @Test
    fun refreshRecordings_allGone_waitsAsLongAsUsual() = runTest {
        feed.recordings = MediaResult.Fresh(recordingOfA, etag = null)
        val repository = repository()
        repository.refreshRecordings()
        clock.advanceBy(31.minutes)
        feed.recordings = MediaResult.Fresh(emptyMap(), etag = null)

        val requests = minutesWithRequest(60, { feed.etags.size }) { repository.refreshRecordings(30.minutes) }

        assertEquals(listOf(0, 30, 60), requests)
    }

    @Test
    fun refresh_twiceAtOnce_makesOneRequest() = runTest {
        val repository = repository()

        List(2) { async { repository.refreshStreams(5.minutes) } }.awaitAll()

        assertEquals(1, feed.streamRequests)
    }

    @Test
    fun fakeRepository_followsTheSameRules() = runTest {
        val fake = FakeMediaRepository(clock = clock)
        fake.serve(Media(forkStream, streamsLoaded = null, recordingOfA))

        assertTrue(fake.refreshStreams(5.minutes))
        assertTrue(fake.refreshStreams(5.minutes))
        assertTrue(fake.refreshRecordings())
        assertEquals(1, fake.streamsRequests)
        assertEquals(Media(forkStream, clock.now(), recordingOfA), fake.media.first())

        fake.failing = true
        assertFalse(fake.refreshStreams())
        assertEquals(forkStream, fake.media.first().streams)
    }
}

/** Answers with what a test sets. */
private class TestMediaFeed : MediaFeed {
    var streams: MediaResult<Map<RoomId, StreamRoom>> = MediaResult.Fresh(emptyMap(), etag = null)
    var recordings: MediaResult<Map<SessionId, String>> = MediaResult.Fresh(emptyMap(), etag = null)
    var streamRequests = 0
    val etags = mutableListOf<String?>()
    var whileLoading: () -> Unit = {}

    override suspend fun streams(): MediaResult<Map<RoomId, StreamRoom>> {
        streamRequests++
        delay(1.seconds)
        whileLoading()
        return streams
    }

    override suspend fun recordings(etag: String?): MediaResult<Map<SessionId, String>> {
        etags += etag
        return recordings
    }
}
