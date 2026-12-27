package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.RoomPlaces
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.IOException
import java.io.InterruptedIOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal val scheduleFeedUrl: HttpUrl =
    "https://fahrplan.events.ccc.de/congress/2026/schedules/schedule.v2.json".toHttpUrl()

/** A client that says nothing about the visitor except the app [version]. */
internal fun feedClient(version: String): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15.seconds)
    // While everybody loads the schedule, the server has needed most of a minute for the first byte.
    .readTimeout(90.seconds)
    // Finds out sooner than that if the network is gone.
    .pingInterval(15.seconds)
    // The feed has several megabytes, and the network at the congress is busy. The first schedule has no such limit.
    .callTimeout(2.minutes)
    .addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", "Taktfahrplan/$version").build())
    }
    .build()

/** The official schedule at [url]. */
internal class ScheduleFeed(private val client: OkHttpClient, private val url: HttpUrl) {
    /**
     * Loads the schedule unless it is still the one that came with [etag]. Without one the visitor has nothing to look at
     * until it is here, so then it may take as long as something arrives.
     */
    suspend fun fetch(etag: String?): FeedResult {
        val call = client.newCall(requestFor(url, etag))
        if (etag == null) call.timeout().clearTimeout()
        val connection = ConnectionListener()
        call.addEventListener(connection)
        return try {
            call.await { it.toFeedResult() }
        } catch (_: InterruptedIOException) {
            // Any timeout.
            FeedResult.Failed(if (connection.isMade) FeedError.Slow else FeedError.Offline)
        } catch (_: IOException) {
            FeedResult.Failed(FeedError.Offline)
        }
    }

    private fun Response.toFeedResult(): FeedResult = when {
        code == HTTP_NOT_MODIFIED -> FeedResult.NotModified
        !isSuccessful -> FeedResult.Failed(FeedError.Server)
        else -> try {
            val programme = textOrNull(MAX_SCHEDULE_BYTES)?.let { parseSchedule(it).toProgramme(RoomPlaces.bundled) }
            if (programme == null) {
                FeedResult.Failed(FeedError.Format)
            } else {
                programme.toFresh(header("ETag"))
            }
        } catch (_: SerializationException) {
            FeedResult.Failed(FeedError.Format)
        } catch (_: VirtualMachineError) {
            // Too deeply nested for the stack, or too large for the memory.
            FeedResult.Failed(FeedError.Format)
        }
    }
}

internal fun Programme.toFresh(etag: String?): FeedResult.Fresh = FeedResult.Fresh(sessions, rooms, skipped, unlistedRooms, etag)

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

    /** There was a connection, but the answer took too long. */
    Slow,

    /** The server answered with an error. */
    Server,

    /** The answer is not a schedule. */
    Format,
}
