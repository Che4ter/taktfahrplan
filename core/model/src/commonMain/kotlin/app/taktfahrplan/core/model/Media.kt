package app.taktfahrplan.core.model

import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** How long the word of the streaming server counts. After that the times of the schedule decide alone. */
private val streamsCountFor = 10.minutes

/** Screens know the time only to the minute, so what was just loaded looks as if it came from the future. */
private val screenClockLag = 90.seconds

/** For so long after the start another session on air can be the one before, or the servers disagree. */
private val changeoverTakes = 10.minutes

/**
 * For so long after the start the word of a break does not count, because it can be the one before. Long enough for the
 * app to ask a second time, which it does up to 7 minutes after the start.
 */
private val breakMayLast = 8.minutes

/** For so long before the start the page of the stream is already worth opening. */
private val streamOpensBefore = 10.minutes

/** Recordings that take longer than until 15 January are not waited for. */
public val recordingsExpectedUntil: Instant = CongressDay.entries.last().end + 16.days

/** What can be watched, as last loaded. */
public data class Media(
    /** The rooms with a stream. */
    val streams: Map<RoomId, StreamRoom>,
    /** When [streams] were loaded, or `null` before the first time. */
    val streamsLoaded: Instant?,
    /** The pages of the recordings that are out. */
    val recordings: Map<SessionId, String>,
) {
    public companion object {
        /** Before anything was loaded. */
        public val Empty: Media = Media(emptyMap(), streamsLoaded = null, emptyMap())
    }
}

/** A room that is streamed, on a page of its own that stays the same for the whole congress. */
public data class StreamRoom(
    val url: String,
    /** Whether the congress was streaming at all when this was loaded. */
    val isStreaming: Boolean,
    /** What was streamed at that time, or `null` during a break or without a permission to record. */
    val onAir: SessionId?,
)

/** How a session can be watched from elsewhere. */
public sealed interface MediaState {
    /** It will be streamed from its [start]. Shortly before that there is already the [url] of the stream. */
    public data class StreamFrom(val start: Instant, val url: String? = null) : MediaState

    /** The stream at [url] shows it now. */
    public data class Live(val url: String) : MediaState

    /** It is or was recorded, and the recording is not out yet. */
    public data object RecordingPending : MediaState

    /** The recording is at [url]. */
    public data class Recorded(val url: String) : MediaState

    /** There is nothing to watch, or nothing is known. */
    public data object None : MediaState
}

/**
 * How [session] can be watched at [now].
 *
 * A session that must not be recorded is not streamed either as a rule, although it is in a room with a stream. So it is
 * not announced, and it only counts as live if the streaming server names it.
 */
public fun Media.stateOf(session: Session, now: Instant): MediaState {
    recordings[session.id]?.let { return MediaState.Recorded(it) }
    if (session.cancelled) return MediaState.None

    val stream = session.roomId?.let(streams::get)
    return when {
        now < session.start && stream != null && session.recordingPlanned -> {
            val url = if (session.start - now <= streamOpensBefore) streamOf(session.roomId, now) else null
            MediaState.StreamFrom(session.start, url)
        }
        now < session.start -> MediaState.None
        now < session.end && stream != null && isLive(session, stream, now) -> MediaState.Live(stream.url)
        session.recordingPlanned && now < recordingsExpectedUntil -> MediaState.RecordingPending
        else -> MediaState.None
    }
}

/** Whether a session with this pick is among what to watch later. */
public fun PickState?.isToWatch(media: MediaState): Boolean =
    this == PickState.WatchLater || this != null && media is MediaState.Recorded

/**
 * Whether the visitor can mark [session] as watched at [now], or take the mark off again. Before it begins there is nothing
 * to have seen, nor if it was cancelled and there is no recording either.
 */
public fun PlannedSession.canBeWatched(session: Session, media: MediaState, now: Instant): Boolean {
    val tookPlace = session.start <= now && (!session.cancelled || media is MediaState.Recorded)
    return state.isToWatch(media) && (isWatched || tookPlace)
}

/** The page of the stream from [room], whatever it shows at [now], or `null` if there is none. */
public fun Media.streamOf(room: RoomId, now: Instant): String? =
    streams[room]?.takeIf { it.isStreaming || !isFresh(now) }?.url

/** Whether what the streaming server said still counts. */
private fun Media.isFresh(now: Instant): Boolean = streamsLoaded != null && now - streamsLoaded in -screenClockLag..streamsCountFor

/** Only for a [session] that takes place at [now] in the room of [stream]. */
private fun Media.isLive(session: Session, stream: StreamRoom, now: Instant): Boolean {
    if (streamsLoaded == null || !isFresh(now)) return session.recordingPlanned
    return when {
        !stream.isStreaming -> false
        // What was on air before the start says nothing about this session.
        streamsLoaded < session.start -> session.recordingPlanned
        stream.onAir == session.id -> true
        else -> session.recordingPlanned && now - session.start < if (stream.onAir == null) breakMayLast else changeoverTakes
    }
}
