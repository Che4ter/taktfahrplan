package app.taktfahrplan.core.update

import java.io.File
import java.security.MessageDigest
import javax.net.ssl.SSLException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.IOException

private const val HTTPS_PORT = 443
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_INTERNAL_ERROR = 500
private const val MAX_REDIRECTS = 5
private const val MAX_MANIFEST_SIZE = 64L * 1024
private const val MAX_LIST_SIZE = 1024L * 1024
private const val BUFFER_SIZE = 64 * 1024

internal fun releasesUrl(repository: String): HttpUrl = "https://github.com/$repository/releases".toHttpUrl()

/** The same releases for programs, as a list that also has the test versions. */
internal fun releasesApiUrl(repository: String): HttpUrl =
    "https://api.github.com/repos/$repository/releases?per_page=30".toHttpUrl()

/** Whether [url] is where GitHub keeps releases. Its own host sends on to its storage, whose name changes at times. */
internal fun isGithub(url: HttpUrl): Boolean = url.isHttps &&
    url.port == HTTPS_PORT &&
    (url.host == "github.com" || url.host == "api.github.com" || url.host.endsWith(".githubusercontent.com"))

/**
 * A client that only talks to [allowed] addresses, also when it is sent on, and says nothing about the visitor except
 * the app [version].
 */
internal fun releaseClient(version: String, allowed: (HttpUrl) -> Boolean = ::isGithub): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(15.seconds)
        .readTimeout(30.seconds)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(AllowedRedirects(allowed))
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "Taktfahrplan/$version").build())
        }
        .build()

/** Follows redirects, but asks before every request whether its address is [allowed]. */
private class AllowedRedirects(private val allowed: (HttpUrl) -> Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        repeat(MAX_REDIRECTS + 1) {
            if (!allowed(request.url)) throw InterceptedException("Not an address of GitHub")
            val response = chain.proceed(request)
            if (!response.isRedirect) return response
            val next = response.use { it.header("Location") }?.let(request.url::resolve)
                ?: throw InterceptedException("A redirect without a usable address")
            request = request.newBuilder().url(next).build()
        }
        throw InterceptedException("Too many redirects")
    }
}

/** The answer is not from GitHub. */
private class InterceptedException(message: String) : IOException(message)

/** The device failed, not the network. */
private class StorageFailureException(cause: IOException) : IOException("The device storage failed", cause)

/** The releases at [url], which is the address of a repository followed by `/releases`, and as a list at [api]. */
internal class GithubReleases(
    client: () -> OkHttpClient,
    private val url: HttpUrl,
    private val api: HttpUrl,
    private val io: CoroutineDispatcher,
) {
    /** Slow to build, and the application starts on the main thread. */
    private val client by lazy(client)

    /** Asks for the newest release that is no test version. */
    suspend fun latest(): LatestResult = answer {
        val result = get(url.child("latest", "download", "latest.json")) { it.toLatestResult() }
        // GitHub takes a test version for the newest release if its mark is missing.
        if (result is LatestResult.Found && result.release.isTest) LatestResult.Nothing else result
    }

    /** Asks for the newest test version. */
    suspend fun latestTest(): LatestResult = answer {
        val name = get(api) { it.toNewestTest() } ?: return@answer LatestResult.Unreachable
        if (name.isEmpty()) LatestResult.Nothing else get(url.child("download", "v$name", "latest.json")) { it.toLatestResult() }
    }

    private suspend fun answer(ask: suspend () -> LatestResult): LatestResult = try {
        ask()
    } catch (_: IOException) {
        currentCoroutineContext().ensureActive()
        LatestResult.Unreachable
    }

    /** `null` is no usable answer, for example because GitHub had too many requests from this network. */
    private fun Response.toNewestTest(): String? {
        val source = body.source()
        return if (!isSuccessful || source.request(MAX_LIST_SIZE + 1)) null else parseNewestTest(source.readUtf8())
    }

    private fun Response.toLatestResult(): LatestResult {
        // GitHub is overloaded or wants fewer requests, which says nothing about releases.
        if (code == HTTP_TOO_MANY_REQUESTS || code >= HTTP_INTERNAL_ERROR) return LatestResult.Unreachable
        val source = body.source()
        if (!isSuccessful || source.request(MAX_MANIFEST_SIZE + 1)) return LatestResult.Nothing
        val text = source.readUtf8()
        return parseRelease(text)?.let { LatestResult.Found(text, it) } ?: LatestResult.Nothing
    }

    /**
     * Writes the APK of [release] to [target], which is deleted again if it is not exactly the announced file.
     * Returns why that failed, or `null` if it did not.
     */
    suspend fun download(release: Release, target: File, onProgress: (received: Long) -> Unit): UpdateFailure? = try {
        // The address with the version, because the newest release can be another one by now.
        get(url.child("download", "v${release.versionName}", "taktfahrplan.apk")) { response ->
            when {
                !response.isSuccessful -> UpdateFailure.Server
                response.body.contentType()?.subtype == "html" -> UpdateFailure.Intercepted
                else -> response.saveTo(target, release, onProgress)
            }
        }
    } catch (e: IOException) {
        currentCoroutineContext().ensureActive()
        when (e) {
            is StorageFailureException -> UpdateFailure.Storage
            // A login page cannot prove to be GitHub.
            is InterceptedException, is SSLException -> UpdateFailure.Intercepted
            else -> UpdateFailure.Offline
        }
    }

    private fun Response.saveTo(target: File, release: Release, onProgress: (Long) -> Unit): UpdateFailure? {
        var isAnnounced = false
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val source = body.source()
            val buffer = ByteArray(BUFFER_SIZE)
            var received = 0L
            var reported = 0L
            storage { target.outputStream() }.use { file ->
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    received += count
                    if (received > release.size) return UpdateFailure.Damaged
                    digest.update(buffer, 0, count)
                    storage { file.write(buffer, 0, count) }
                    // One step per percent is as much as anyone sees.
                    if (received == release.size || received - reported >= release.size / 100) {
                        reported = received
                        onProgress(received)
                    }
                }
            }
            isAnnounced = received == release.size && digest.digest().toHexString() == release.sha256
            return if (isAnnounced) null else UpdateFailure.Damaged
        } finally {
            if (!isAnnounced) target.delete()
        }
    }

    private inline fun <T> storage(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw StorageFailureException(e)
    }

    /** Runs the request and [read] off the main thread. Cancelling closes the connection, so nothing blocks for long. */
    private suspend fun <T> get(url: HttpUrl, read: (Response) -> T): T = withContext(io) {
        val call = client.newCall(Request.Builder().url(url).build())
        val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use(read)
        } finally {
            canceller.cancel()
        }
    }

    private fun HttpUrl.child(vararg segments: String): HttpUrl =
        newBuilder().apply { segments.forEach(::addPathSegment) }.build()
}

/** The outcome of one search for a new version. */
internal sealed interface LatestResult {
    /** [manifest] is the `latest.json` of [release]. */
    data class Found(val manifest: String, val release: Release) : LatestResult

    /** GitHub answered, but there is no release that this version of the app understands. */
    data object Nothing : LatestResult

    /** No answer from GitHub, or only that it cannot answer now. */
    data object Unreachable : LatestResult
}
