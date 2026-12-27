package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.network.dto.RecordingDto
import app.taktfahrplan.core.data.network.dto.RecordingsDto
import app.taktfahrplan.core.data.network.dto.StreamConferenceDto
import app.taktfahrplan.core.data.network.dto.StreamGroupDto
import app.taktfahrplan.core.data.network.dto.StreamRoomDto
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.StreamRoom
import java.io.InterruptedIOException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.IOException

internal val streamFeedUrl: HttpUrl = "https://streaming.media.ccc.de/streams/v2.json".toHttpUrl()

internal val recordingFeedUrl: HttpUrl = "https://api.media.ccc.de/public/conferences/40c3".toHttpUrl()

private const val MEDIA_HOST = "media.ccc.de"

/** Loads what can be watched, live or recorded. */
internal interface MediaFeed {
    suspend fun streams(): MediaResult<Map<RoomId, StreamRoom>>

    /** The pages of all recordings that are out, unless they are still those that came with [etag]. */
    suspend fun recordings(etag: String?): MediaResult<Map<SessionId, String>>
}

/** The outcome of one request for streams or recordings. */
internal sealed interface MediaResult<out T> {
    data class Fresh<T>(
        val content: T,
        /** To send with the next request. */
        val etag: String?,
    ) : MediaResult<T>

    data object NotModified : MediaResult<Nothing>

    /** No answer, or the connection broke. */
    data object Offline : MediaResult<Nothing>

    /** The server answered with an error or with something else. */
    data class Failed(
        /** How long the server wants to be left alone, if it says so. */
        val retryAfter: Duration? = null,
    ) : MediaResult<Nothing>
}

/** The servers of the video team of the congress. */
internal class HttpMediaFeed(
    /** Asked for at the first request, because a client is slow to build. */
    private val client: () -> OkHttpClient,
    private val streamsUrl: HttpUrl,
    private val recordingsUrl: HttpUrl,
    private val clock: Clock = Clock.System,
) : MediaFeed {
    override suspend fun streams(): MediaResult<Map<RoomId, StreamRoom>> = load(streamsUrl, etag = null, ::parseStreams)

    override suspend fun recordings(etag: String?): MediaResult<Map<SessionId, String>> =
        load(recordingsUrl, etag, ::parseRecordings)

    private suspend fun <T> load(url: HttpUrl, etag: String?, parse: (String) -> T): MediaResult<T> {
        val call = client().newCall(requestFor(url, etag))
        val connection = ConnectionListener()
        call.addEventListener(connection)
        return try {
            call.await { it.toResult(parse) }
        } catch (_: InterruptedIOException) {
            // Any timeout. Until there is a connection the network is to blame, and after that a server under load.
            if (connection.isMade) MediaResult.Failed() else MediaResult.Offline
        } catch (_: IOException) {
            MediaResult.Offline
        } catch (_: SerializationException) {
            MediaResult.Failed()
        } catch (_: VirtualMachineError) {
            // Too deeply nested for the stack, or too large for the memory.
            MediaResult.Failed()
        }
    }

    private fun <T> Response.toResult(parse: (String) -> T): MediaResult<T> = when {
        code == HTTP_NOT_MODIFIED -> MediaResult.NotModified
        !isSuccessful -> MediaResult.Failed(retryAfter(clock.now()))
        else -> textOrNull(MAX_MEDIA_BYTES)?.let { MediaResult.Fresh(parse(it), header("ETag")) } ?: MediaResult.Failed()
    }
}

private class ConnectionListener : EventListener() {
    @Volatile
    var isMade = false
        private set

    override fun connectionAcquired(call: Call, connection: Connection) {
        isMade = true
    }
}

/**
 * Reads the rooms with a stream from [json], of all events that are listed at the moment. If two have the same room, the
 * one that is on air counts, then the one that is streaming.
 *
 * @throws SerializationException if it is no list of events
 */
internal fun parseStreams(json: String): Map<RoomId, StreamRoom> {
    val streams = mutableMapOf<RoomId, StreamRoom>()
    feedJson.decodeFromString<List<JsonElement>>(json)
        .mapNotNull { it.decodeOrNull(StreamConferenceDto.serializer()) }
        .forEach { conference ->
            conference.groups.orEmpty()
                .mapNotNull { it.decodeOrNull(StreamGroupDto.serializer()) }
                .flatMap { it.rooms.orEmpty() }
                .mapNotNull { it.decodeOrNull(StreamRoomDto.serializer()) }
                .forEach { room ->
                    val stream = room.toStream(isStreaming = conference.isCurrentlyStreaming == true)
                    val other = streams[RoomId(room.guid)]
                    if (stream != null && (other == null || stream.rank > other.rank)) streams[RoomId(room.guid)] = stream
                }
        }
    return streams
}

private val StreamRoom.rank: Int
    get() = if (onAir != null) 2 else if (isStreaming) 1 else 0

private fun StreamRoomDto.toStream(isStreaming: Boolean): StreamRoom? {
    val current = talks?.current?.takeIf { isStreaming && it.special == null && it.optout != true }
    return StreamRoom(url = mediaUrl(link) ?: return null, isStreaming, onAir = current?.guid?.let(::SessionId))
}

/**
 * Reads the pages of the recordings from [json].
 *
 * @throws SerializationException if it is no answer about recordings
 */
internal fun parseRecordings(json: String): Map<SessionId, String> =
    feedJson.decodeFromString<RecordingsDto>(json).events.orEmpty()
        .mapNotNull { it.decodeOrNull(RecordingDto.serializer()) }
        .mapNotNull { recording -> mediaUrl(recording.frontendLink)?.let { SessionId(recording.guid) to it } }
        .toMap()

/**
 * The address in [text] if it belongs to the video servers of the CCC, otherwise `null`. Another app opens it, so it must
 * not lead anywhere else. The result is what was checked, not the original text, which others could read differently.
 */
internal fun mediaUrl(text: String): String? {
    val url = text.toHttpUrlOrNull() ?: return null
    val isMediaHost = url.host == MEDIA_HOST || url.host.endsWith(".$MEDIA_HOST")
    val isPlain = url.port == HttpUrl.defaultPort("https") && url.username.isEmpty() && url.password.isEmpty()
    return url.toString().takeIf { url.isHttps && isMediaHost && isPlain }
}
