package app.taktfahrplan.core.update

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GithubReleasesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val foreign = MockWebServer()
    private val client = releaseClient(version = "1.2.3") { it.port == server.port }
    private val target: File by lazy { folder.root.resolve("update.apk") }

    @Before
    fun startServers() {
        server.start()
        foreign.start()
    }

    @After
    fun closeServers() {
        server.close()
        foreign.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun releases(url: HttpUrl = server.url("/owner/repo/releases")) =
        GithubReleases({ client }, url, server.url("/api/releases?per_page=30"), Dispatchers.IO)

    private fun latest() = runBlocking { releases().latest() }

    private fun download(release: Release = release()) = runBlocking { releases().download(release, target) {} }

    private fun sentRequest(): RecordedRequest =
        checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "The server got no request" }

    private fun apk(bytes: ByteArray = apkBytes) = MockResponse.Builder().body(Buffer().write(bytes))

    private fun assertFailsWithoutFile(expected: UpdateFailure) {
        assertEquals(expected, download())
        assertFalse(target.exists())
    }

    @Test
    fun isGithub_onlyHttpsHostsOfGithub() {
        listOf(
            "https://github.com/owner/repo/releases/latest/download/latest.json",
            releasesApiUrl("owner/repo").toString(),
            "https://release-assets.githubusercontent.com/asset?sig=1",
            "https://objects.githubusercontent.com/asset",
        ).forEach { assertTrue(it, isGithub(it.toHttpUrl())) }
        listOf(
            "http://github.com/owner/repo",
            "https://github.com:8443/owner/repo",
            "https://github.com.example.org/",
            "https://example.org/github.com",
            "https://notgithub.com/",
            "https://evilgithubusercontent.com/",
            "https://owner.github.io/",
            "https://github.com@example.org/",
        ).forEach { assertFalse(it, isGithub(it.toHttpUrl())) }
    }

    @Test
    fun releaseClient_withoutOtherRules_refusesForeignAddress() {
        val strict = releaseClient("1.2.3")

        val result = runBlocking { GithubReleases({ strict }, server.url("/releases"), server.url("/api"), Dispatchers.IO).latest() }

        assertEquals(LatestResult.Unreachable, result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun latest_release_isFoundWithTheVersionAsOnlyDetail() {
        server.enqueue(MockResponse(body = manifest()))

        assertEquals(LatestResult.Found(manifest(), release()), latest())
        val request = sentRequest()
        assertEquals("/owner/repo/releases/latest/download/latest.json", request.url.encodedPath)
        assertEquals("Taktfahrplan/1.2.3", request.headers["User-Agent"])
        assertEquals(setOf("Host", "Connection", "Accept-Encoding", "User-Agent"), request.headers.names())
    }

    @Test
    fun latest_redirectWithinGithub_isFollowed() {
        server.enqueue(MockResponse(302, headersOf("Location", "/storage/latest.json")))
        server.enqueue(MockResponse(body = manifest()))

        assertEquals(LatestResult.Found(manifest(), release()), latest())
        assertEquals("Taktfahrplan/1.2.3", run { sentRequest(); sentRequest() }.headers["User-Agent"])
    }

    @Test
    fun latest_redirectElsewhere_isNotFollowed() {
        foreign.enqueue(MockResponse(body = manifest()))
        server.enqueue(MockResponse(302, headersOf("Location", foreign.url("/login").toString())))

        assertEquals(LatestResult.Unreachable, latest())
        assertEquals(0, foreign.requestCount)
    }

    @Test
    fun latest_redirectWithoutEnd_stops() {
        repeat(20) { server.enqueue(MockResponse(302, headersOf("Location", "/again"))) }

        assertEquals(LatestResult.Unreachable, latest())
        assertEquals(6, server.requestCount)
    }

    @Test
    fun latest_testVersionWithoutItsMark_isNothing() {
        server.enqueue(MockResponse(body = manifest("7", "0.0.7-beta.1")))

        assertEquals(LatestResult.Nothing, latest())
    }

    @Test
    fun latest_noRepositoryOrRelease_isNothing() {
        server.enqueue(MockResponse(404))

        assertEquals(LatestResult.Nothing, latest())
    }

    @Test
    fun latest_githubCannotAnswerNow_isUnreachable() {
        listOf(429, 500, 503).forEach {
            server.enqueue(MockResponse(it))
            assertEquals(LatestResult.Unreachable, latest())
        }
    }

    @Test
    fun latest_notAManifest_isNothing() {
        server.enqueue(MockResponse(body = "<html>Please log in</html>"))
        server.enqueue(MockResponse(body = manifest() + " ".repeat(70_000)))

        repeat(2) { assertEquals(LatestResult.Nothing, latest()) }
    }

    @Test
    fun latest_noConnection_isUnreachable() {
        val url = server.url("/releases")
        server.close()

        assertEquals(LatestResult.Unreachable, runBlocking { releases(url).latest() })
    }

    @Test
    fun latestTest_severalReleases_isTheHighestTestVersion() {
        val test = manifest("50010", "0.5.0-beta.10")
        server.enqueue(MockResponse(body = releaseList("v0.5.0-beta.9", "v0.5.0-beta.10", "v0.4.9-beta.12")))
        server.enqueue(MockResponse(body = test))

        val result = runBlocking { releases().latestTest() }

        assertEquals(LatestResult.Found(test, release("50010", "0.5.0-beta.10")), result)
        assertEquals("/api/releases?per_page=30", sentRequest().target)
        assertEquals("/owner/repo/releases/download/v0.5.0-beta.10/latest.json", sentRequest().url.encodedPath)
    }

    @Test
    fun latestTest_noTestVersion_isNothing() {
        server.enqueue(MockResponse(body = releaseList()))

        assertEquals(LatestResult.Nothing, runBlocking { releases().latestTest() })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun latestTest_tooManyRequestsOrNoList_isUnreachable() {
        listOf(MockResponse(403, body = "{}"), MockResponse(429), MockResponse(404), MockResponse(body = "<html>Please log in</html>")).forEach {
            server.enqueue(it)
            assertEquals(LatestResult.Unreachable, runBlocking { releases().latestTest() })
        }
    }

    @Test
    fun download_announcedFile_isSavedWithProgress() {
        server.enqueue(apk().build())
        val progress = mutableListOf<Long>()

        val failure = runBlocking { releases().download(release(), target, progress::add) }

        assertEquals(null, failure)
        assertArrayEquals(apkBytes, target.readBytes())
        assertEquals("/owner/repo/releases/download/v0.0.6/taktfahrplan.apk", sentRequest().url.encodedPath)
        assertEquals(progress.sorted(), progress)
        assertEquals(apkBytes.size.toLong(), progress.last())
        assertTrue("${progress.size} steps", progress.size <= 101)
    }

    @Test
    fun download_otherContent_isDamaged() {
        server.enqueue(apk(apkBytes.copyOf().also { it[1000]++ }).build())

        assertFailsWithoutFile(UpdateFailure.Damaged)
    }

    @Test
    fun download_otherSize_isDamaged() {
        server.enqueue(apk(apkBytes + 0).build())
        server.enqueue(apk(apkBytes.copyOf(apkBytes.size - 1)).build())

        repeat(2) { assertFailsWithoutFile(UpdateFailure.Damaged) }
    }

    @Test
    fun download_loginPage_isIntercepted() {
        server.enqueue(MockResponse(headers = headersOf("Content-Type", "text/html; charset=utf-8"), body = "<html/>"))
        server.enqueue(MockResponse(302, headersOf("Location", foreign.url("/login").toString())))

        repeat(2) { assertFailsWithoutFile(UpdateFailure.Intercepted) }
    }

    @Test
    fun download_githubHasNoFile_isServer() {
        server.enqueue(MockResponse(404))
        server.enqueue(MockResponse(500))

        repeat(2) { assertFailsWithoutFile(UpdateFailure.Server) }
    }

    @Test
    fun download_connectionBreaks_isOffline() {
        server.enqueue(apk().onResponseBody(SocketEffect.CloseSocket()).build())

        assertFailsWithoutFile(UpdateFailure.Offline)
    }

    @Test
    fun download_cannotWrite_isStorage() {
        server.enqueue(apk().build())
        val missingFolder = folder.root.resolve("missing/update.apk")

        val failure = runBlocking { releases().download(release(), missingFolder) {} }

        assertEquals(UpdateFailure.Storage, failure)
    }

    @Test
    fun download_cancelled_leavesNoFile() = runBlocking {
        server.enqueue(apk().throttleBody(100_000, 1, TimeUnit.HOURS).build())
        val started = CompletableDeferred<Unit>()

        val downloading = launch { releases().download(release(), target) { started.complete(Unit) } }
        started.await()
        downloading.cancelAndJoin()

        assertFalse(target.exists())
    }
}
