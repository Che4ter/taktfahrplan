package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.RoomPlaces
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.IOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val HTTP_NOT_MODIFIED = 304

internal val scheduleFeedUrl: HttpUrl =
    "https://fahrplan.events.ccc.de/congress/2026/schedules/schedule.v2.json".toHttpUrl()

/** A client that says nothing about the visitor except the app [version]. */
internal fun feedClient(version: String): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15.seconds)
    .readTimeout(30.seconds)
    // The feed has several megabytes, and the network at the congress is busy.
    .callTimeout(2.minutes)
    .addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", "Taktfahrplan/$version").build())
    }
    .build()

/** The official schedule at [url]. */
internal class ScheduleFeed(private val client: OkHttpClient, private val url: HttpUrl) {
    /** Loads the schedule unless it is still the one that came with [etag]. */
    suspend fun fetch(etag: String?): FeedResult {
        val request = Request.Builder().url(url)
        if (etag != null) request.ifNoneMatch(etag)
        return try {
            client.newCall(request.build()).await { it.toFeedResult() }
        } catch (_: IOException) {
            FeedResult.Failed(FeedError.Offline)
        }
    }

    private fun Request.Builder.ifNoneMatch(etag: String) {
        try {
            header("If-None-Match", etag)
        } catch (_: IllegalArgumentException) {
            // OkHttp reads headers it does not send, such as those with umlauts. Without the ETag the feed comes in full.
        }
    }

    private fun Response.toFeedResult(): FeedResult = when {
        code == HTTP_NOT_MODIFIED -> FeedResult.NotModified
        !isSuccessful -> FeedResult.Failed(FeedError.Server)
        else -> try {
            val programme = parseSchedule(body.string()).toProgramme(RoomPlaces.bundled)
            FeedResult.Fresh(programme.sessions, programme.rooms, programme.skipped, programme.unlistedRooms, header("ETag"))
        } catch (_: SerializationException) {
            FeedResult.Failed(FeedError.Format)
        }
    }
}

/** Runs the call and [read] on a thread of the client, and cancels the call together with the coroutine. */
private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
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

/** The outcome of one request for the schedule. */
internal sealed interface FeedResult {
    /** The current schedule. */
    data class Fresh(
        /** Each session once, in feed order. */
        val sessions: List<Session>,
        val rooms: Map<RoomId, Room>,
        /** Events that are still in the schedule, but cannot be read. */
        val skipped: Set<SessionId>,
        /** Those of the [rooms] that only an event names, so that nothing says where they are. */
        val unlistedRooms: Set<RoomId>,
        /** To send with the next request. */
        val etag: String?,
    ) : FeedResult

    /** The schedule has not changed. */
    data object NotModified : FeedResult

    data class Failed(val cause: FeedError) : FeedResult
}

internal enum class FeedError {
    /** No answer, or the connection broke. */
    Offline,

    /** The server answered with an error. */
    Server,

    /** The answer is not a schedule. */
    Format,
}
