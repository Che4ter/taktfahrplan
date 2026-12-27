package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.testing.FakeClock
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Headers.Companion.headersOf
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

private const val PAGE = "https://streaming.media.ccc.de/40c3/fork"

class MediaFeedTest {
    private val server = MockWebServer()
    private val client = feedClient(version = "1.2.3")
    private val feed by lazy { HttpMediaFeed({ client }, server.url("/streams"), server.url("/recordings")) }

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun closeServer() {
        server.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun resource(name: String) = checkNotNull(javaClass.getResource("/$name")) { "$name is missing" }.readText()

    private fun streams(vararg rooms: String, streaming: Boolean = true) =
        """[{ "isCurrentlyStreaming": $streaming, "groups": [{ "rooms": [${rooms.joinToString()}] }] }]"""

    private fun room(guid: String, link: String = PAGE, current: String = "null") =
        """{ "guid": "$guid", "link": "$link", "talks": { "current": $current, "next": null } }"""

    @Test
    fun streams_realAnswer_hasTheRoomsOfTheSchedule() {
        val streams = parseStreams(resource("streams-2026-12-27.json"))

        // The rooms of the main stages, a stage of the podcasters, one of an assembly and one that the schedule lacks.
        assertEquals(8, streams.size)
        assertEquals(StreamRoom(PAGE, isStreaming = false, onAir = null), streams[RoomId("fa2ed1b0-f982-59b5-88c5-34f18bfca97d")])
    }

    @Test
    fun recordings_sameGuid_areLinked() {
        val recordings = parseRecordings(resource("recordings-39c3.json"))

        assertEquals(4, recordings.size)
        assertEquals(
            "https://media.ccc.de/v/39c3-sos-fafo",
            recordings[SessionId("3b75e6d8-df70-4ddf-a7de-589f1b52778d")],
        )
    }

    @Test
    fun streams_currentTalk_isOnAir() {
        val streams = parseStreams(
            streams(
                room("talk", current = """{ "guid": "a", "optout": false }"""),
                room("break", current = """{ "special": "pause", "title": "20 minutes pause" }"""),
                room("private", current = """{ "guid": "b", "optout": true }"""),
            ),
        )

        assertEquals(listOf(SessionId("a"), null, null), streams.values.map { it.onAir })
    }

    @Test
    fun streams_conferenceNotStreaming_hasNothingOnAir() {
        val streams = parseStreams(streams(room("talk", current = """{ "guid": "a" }"""), streaming = false))

        assertNull(streams.getValue(RoomId("talk")).onAir)
    }

    @Test
    fun streams_brokenEntries_areSkippedOneByOne() {
        val good = room("good")
        val json = """
            [
              7,
              { "groups": "none" },
              { "isCurrentlyStreaming": true, "groups": [
                null,
                { "group": "empty" },
                { "rooms": [ "text", { "guid": null, "link": "$PAGE" }, { "guid": "no-link" },
                             { "guid": "odd-talk", "link": "$PAGE", "talks": { "current": [] } },
                             ${room("elsewhere", link = "https://example.org/40c3/fork")}, $good ] }
              ] },
              { "isCurrentlyStreaming": false, "groups": [ { "rooms": [ ${room("other")}, ${room("good", "https://media.ccc.de/x")} ] } ] }
            ]
        """

        val streams = parseStreams(json)

        assertEquals(setOf(RoomId("good"), RoomId("other")), streams.keys)
        assertEquals(PAGE, streams.getValue(RoomId("good")).url)
    }

    @Test
    fun recordings_brokenEntries_areSkippedOneByOne() {
        val page = "https://media.ccc.de/v/40c3-a"
        val json = """
            { "events": [ null, { "guid": "no-link" }, { "frontend_link": "$page" },
              { "guid": "elsewhere", "frontend_link": "https://media.ccc.de.example.org/v/40c3-b" },
              { "guid": "a", "frontend_link": "$page" } ] }
        """

        assertEquals(mapOf(SessionId("a") to page), parseRecordings(json))
    }

    @Test
    fun mediaUrl_onlyHttpsPagesOfTheVideoServers_areAllowed() {
        val allowed = listOf("https://media.ccc.de/v/a", "https://streaming.media.ccc.de/40c3/fork", "https://MEDIA.ccc.de/v/a")
        val refused = listOf(
            "http://media.ccc.de/v/a",
            "https://ccc.de/v/a",
            "https://evilmedia.ccc.de/v/a",
            "https://media.ccc.de.example.org/v/a",
            "https://media.ccc.de@example.org/v/a",
            "https://user:secret@media.ccc.de/v/a",
            "https://media.ccc.de:8443/v/a",
            "https://example.org/?https://media.ccc.de/v/a",
            "intent://media.ccc.de/v/a#Intent;scheme=https;end",
            "javascript:alert(1)",
            "/v/a",
            "",
        )

        assertEquals(listOf("https://media.ccc.de/v/a", PAGE, "https://media.ccc.de/v/a"), allowed.map(::mediaUrl))
        assertEquals(emptyList(), refused.filter { mediaUrl(it) != null })
    }

    @Test
    fun load_success_hasContentAndEtag() = runTest {
        server.enqueue(MockResponse(body = streams(room("fork"))))
        server.enqueue(MockResponse(headers = headersOf("ETag", "W/\"one\""), body = """{ "events": [] }"""))

        assertEquals(MediaResult.Fresh(mapOf(RoomId("fork") to StreamRoom(PAGE, isStreaming = true, onAir = null)), etag = null), feed.streams())
        assertEquals(MediaResult.Fresh(emptyMap(), etag = "W/\"one\""), feed.recordings(etag = null))
    }

    @Test
    fun recordings_sameEtag_isNotModified() = runTest {
        server.enqueue(MockResponse(code = 304))

        assertEquals(MediaResult.NotModified, feed.recordings(etag = "W/\"one\""))

        val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertEquals("W/\"one\"", request.headers["If-None-Match"])
        assertEquals("Taktfahrplan/1.2.3", request.headers["User-Agent"])
    }

    @Test
    fun load_errorOrOtherContent_isFailed() = runTest {
        listOf(MockResponse(code = 500), MockResponse(body = "<html>Please log in</html>"), MockResponse(body = "7")).forEach {
            server.enqueue(it)
            assertEquals(MediaResult.Failed(), feed.streams())
            server.enqueue(it)
            assertEquals(MediaResult.Failed(), feed.recordings(etag = null))
        }
    }

    @Test
    fun recordings_noListOfEvents_areNone() {
        listOf("{}", """{ "events": null }""", """{ "events": [] }""").forEach { assertEquals(emptyMap(), parseRecordings(it)) }
    }

    @Test
    fun streams_sameRoomTwice_theOneOnAirCounts() {
        fun event(name: String, isStreaming: Boolean, current: String = "null") =
            streams(room("stage", "https://streaming.media.ccc.de/$name/stage", current), streaming = isStreaming)
                .removeSurrounding("[", "]")
        val idle = event("idle", isStreaming = false)
        val pausing = event("pausing", isStreaming = true)
        val onAir = event("on-air", isStreaming = true, current = """{ "guid": "a" }""")

        fun chosen(vararg events: String) =
            parseStreams("[${events.joinToString()}]").values.single().url.substringAfter(".de/").substringBefore("/")
        assertEquals("on-air", chosen(idle, pausing, onAir))
        assertEquals("on-air", chosen(onAir, pausing, idle))
        assertEquals("pausing", chosen(idle, pausing))
    }

    @Test
    fun load_serverAsksForPatience_saysHowLong() = runTest {
        val now = Instant.parse("2026-12-27T12:00:00Z")
        val patient = HttpMediaFeed({ client }, server.url("/streams"), server.url("/recordings"), FakeClock(now))
        val answers = mapOf("120" to 2.minutes, "Sun, 27 Dec 2026 12:10:00 GMT" to 10.minutes, "soon" to null)

        answers.forEach { (header, pause) ->
            server.enqueue(MockResponse(code = 503, headers = headersOf("Retry-After", header)))
            assertEquals(MediaResult.Failed(pause), patient.streams())
        }
    }

    @Test
    fun load_hugeAnswer_isFailed() = runTest {
        server.enqueue(MockResponse(body = "[" + " ".repeat(8 * 1024 * 1024) + "]"))

        assertEquals(MediaResult.Failed(), feed.streams())
    }

    @Test
    fun load_deeplyNested_isFailed() = runTest {
        val nested = "[".repeat(100_000) + "]".repeat(100_000)
        repeat(2) { server.enqueue(MockResponse(body = nested)) }

        assertEquals(MediaResult.Failed(), feed.streams())
        assertEquals(MediaResult.Failed(), feed.recordings(etag = null))
    }

    @Test
    fun load_noConnection_isOffline() = runTest {
        val offline = feed
        server.close()

        assertEquals(MediaResult.Offline, offline.streams())
    }

    private suspend fun streams(url: HttpUrl, limits: OkHttpClient.Builder.() -> Unit): MediaResult<*> {
        val impatient = client.newBuilder().apply(limits).build()
        return HttpMediaFeed({ impatient }, url, url).streams()
    }

    @Test
    fun load_noAnswerInTime_isFailed() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())

        assertEquals(MediaResult.Failed(), streams(server.url("/")) { readTimeout(100.milliseconds) })
    }

    @Test
    fun load_totalLimit_isFailed() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())

        assertEquals(MediaResult.Failed(), streams(server.url("/")) { callTimeout(500.milliseconds) })
    }

    @Test
    fun load_noConnectionInTime_isOffline() = runTest {
        // Nobody accepts, so the system lets further connections wait once the queue is full.
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { busy ->
            val waiting = fill(busy)
            try {
                val url = "http://127.0.0.1:${busy.localPort}/".toHttpUrl()
                assertEquals(MediaResult.Offline, streams(url) { connectTimeout(100.milliseconds) })
            } finally {
                waiting.forEach(Socket::close)
            }
        }
    }

    private fun fill(server: ServerSocket): List<Socket> {
        val waiting = mutableListOf<Socket>()
        while (true) {
            val socket = Socket()
            try {
                socket.connect(server.localSocketAddress, 100)
            } catch (_: SocketTimeoutException) {
                socket.close()
                return waiting
            }
            waiting += socket
        }
    }
}
