package app.taktfahrplan.core.data.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.datetime.format.DateTimeComponents
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import okio.IOException

internal const val HTTP_NOT_MODIFIED = 304

/** Asks for the content of [url] unless it is still the one that came with [etag]. */
internal fun requestFor(url: HttpUrl, etag: String?): Request {
    val request = Request.Builder().url(url)
    try {
        if (etag != null) request.header("If-None-Match", etag)
    } catch (_: IllegalArgumentException) {
        // OkHttp reads headers it does not send, such as those with umlauts. Without the ETag the feed comes in full.
    }
    return request.build()
}

/** How long the server wants to be left alone, or `null` if it does not say. */
internal fun Response.retryAfter(now: Instant): Duration? {
    val text = header("Retry-After") ?: return null
    text.toLongOrNull()?.let { return it.seconds }
    return try {
        DateTimeComponents.Formats.RFC_1123.parse(text).toInstantUsingOffset() - now
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** The whole body, unless it has more than [maxBytes], which no answer of a sound server does. */
internal fun Response.text(maxBytes: Long): String {
    if (body.source().request(maxBytes + 1)) throw IOException("The answer is too large")
    return body.string()
}

/** Runs the call and [read] on a thread of the client, and cancels the call together with the coroutine. */
internal suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                // Every failure of read reaches the caller, otherwise it would wait forever.
                continuation.resumeWith(runCatching { response.use(read) })
            }
        },
    )
}
