package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ScheduleFeedTest {
    private val server = MockWebServer()
    private val client = feedClient(version = "1.2.3")

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun closeServer() {
        server.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private suspend fun fetch(etag: String? = null, client: OkHttpClient = this.client): FeedResult =
        ScheduleFeed(client, server.url("/schedule.v2.json")).fetch(etag)

    private fun sentRequest(): RecordedRequest =
        checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "The server got no request" }

    @Test
    fun fetch_newSchedule_isFreshWithEtag() = runTest {
        server.enqueue(MockResponse(headers = headersOf("ETag", "W/\"one\""), body = feedWith(event("a"), """{ "guid": "b" }""")))

        val result = assertIs<FeedResult.Fresh>(fetch())

        assertEquals(listOf("a"), result.sessions.map { it.id.value })
        assertEquals(1, result.rooms.size)
        assertEquals(setOf(SessionId("b")), result.skipped)
        assertEquals("W/\"one\"", result.etag)
    }

    @Test
    fun fetch_sameEtag_isNotModified() = runTest {
        server.enqueue(MockResponse(code = 304))

        assertEquals(FeedResult.NotModified, fetch(etag = "W/\"one\""))
        assertEquals("W/\"one\"", sentRequest().headers["If-None-Match"])
    }

    @Test
    fun fetch_etagUnfitForHeader_isNotSent() = runTest {
        server.enqueue(MockResponse(body = feedWith(event("a"))))

        assertIs<FeedResult.Fresh>(fetch(etag = "\"zürich\""))
        assertNull(sentRequest().headers["If-None-Match"])
    }

    @Test
    fun fetch_firstTime_sendsOnlyVersion() = runTest {
        server.enqueue(MockResponse(code = 500))

        fetch()

        val headers = sentRequest().headers
        assertNull(headers["If-None-Match"])
        assertEquals("Taktfahrplan/1.2.3", headers["User-Agent"])
        assertEquals(setOf("Host", "Connection", "Accept-Encoding", "User-Agent"), headers.names())
    }

    @Test
    fun fetch_serverError_isFailed() = runTest {
        server.enqueue(MockResponse(code = 500))

        assertEquals(FeedResult.Failed(FeedError.Server), fetch())
    }

    @Test
    fun fetch_brokenJson_isFailed() = runTest {
        server.enqueue(MockResponse(body = realFeed.take(5000)))
        server.enqueue(MockResponse(body = "<html>Please log in</html>"))
        server.enqueue(MockResponse(body = feedWith()))

        repeat(3) { assertEquals(FeedResult.Failed(FeedError.Format), fetch()) }
    }

    @Test
    fun fetch_answerSize_isLimitedFarAboveTheRealFeed() = runTest {
        server.enqueue(MockResponse(body = feedWith(event("a")) + " ".repeat(15 * 1024 * 1024)))
        server.enqueue(MockResponse(body = feedWith(event("a")) + " ".repeat(16 * 1024 * 1024)))

        assertIs<FeedResult.Fresh>(fetch())
        assertEquals(FeedResult.Failed(FeedError.Format), fetch())
    }

    @Test
    fun fetch_deeplyNested_isFailed() = runTest {
        val nested = "[".repeat(100_000) + "]".repeat(100_000)
        val answers = listOf(nested, """{ "schedule": $nested }""", feedWith(event("a"), event("b", """"persons": $nested""")))
        answers.forEach { server.enqueue(MockResponse(body = it)) }

        repeat(answers.size) { assertEquals(FeedResult.Failed(FeedError.Format), fetch()) }
    }

    @Test
    fun fetch_noConnection_isOffline() = runTest {
        val url = server.url("/")
        server.close()

        assertEquals(FeedResult.Failed(FeedError.Offline), ScheduleFeed(client, url).fetch(etag = null))
    }

    @Test
    fun fetch_connectionLostInBody_isOffline() = runTest {
        server.enqueue(
            MockResponse.Builder().body(realFeed).onResponseBody(SocketEffect.CloseSocket()).build(),
        )

        assertEquals(FeedResult.Failed(FeedError.Offline), fetch())
    }

    /** Whoever has a schedule can wait for the next attempt, and whoever has none waits as long as something arrives. */
    @Test
    fun fetch_slowAnswer_isOnlyAwaitedWithoutASchedule() = runTest {
        val hurried = client.newBuilder().callTimeout(300.milliseconds).build()
        repeat(2) {
            server.enqueue(MockResponse.Builder().body(feedWith(event("a"))).bodyDelay(900, TimeUnit.MILLISECONDS).build())
        }

        assertIs<FeedResult.Fresh>(fetch(etag = null, hurried))
        assertEquals(FeedResult.Failed(FeedError.Slow), fetch(etag = "\"one\"", hurried))
    }

    @Test
    fun fetch_answerStopsArriving_isSlow() = runTest {
        val impatient = client.newBuilder().readTimeout(200.milliseconds).build()
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())

        assertEquals(FeedResult.Failed(FeedError.Slow), fetch(etag = null, impatient))
        assertEquals(90_000, client.readTimeoutMillis)
    }

    @Test
    fun fetch_cancelled_cancelsCall() = runTest {
        val sent = CompletableDeferred<Unit>()
        var cancelled = false
        val listener = object : EventListener() {
            override fun requestHeadersEnd(call: Call, request: Request) {
                sent.complete(Unit)
            }

            override fun canceled(call: Call) {
                cancelled = true
            }
        }
        val observed = client.newBuilder().eventListener(listener).build()
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())

        val fetching = launch { ScheduleFeed(observed, server.url("/")).fetch(etag = null) }
        sent.await()
        fetching.cancelAndJoin()

        assertTrue(cancelled)
    }
}
