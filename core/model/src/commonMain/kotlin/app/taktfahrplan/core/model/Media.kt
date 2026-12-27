package app.taktfahrplan.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** How long the word of the streaming server counts. After that the times of the schedule decide alone. */
private val streamsCountFor = 10.minutes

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
    /** What was streamed when this was loaded, or `null` during a break or without a permission to record. */
    val onAir: SessionId?,
)

/** How a session can be watched from elsewhere. */
public sealed interface MediaState {
    /** It will be streamed from its [start]. */
    public data class StreamFrom(val start: Instant) : MediaState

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
        now < session.start && stream != null && session.recordingPlanned -> MediaState.StreamFrom(session.start)
        now < session.start -> MediaState.None
        now < session.end && stream != null && isLive(session, stream, now) -> MediaState.Live(stream.url)
        session.recordingPlanned -> MediaState.RecordingPending
        else -> MediaState.None
    }
}

/** Only for a [session] that takes place at [now] in the room of [stream]. */
private fun Media.isLive(session: Session, stream: StreamRoom, now: Instant): Boolean {
    // What was loaded before the start says nothing about this session.
    val heard = streamsLoaded != null && streamsLoaded >= session.start && now - streamsLoaded in Duration.ZERO..streamsCountFor
    return when {
        !session.recordingPlanned -> heard && stream.onAir == session.id
        // The two servers can differ for a moment about what is on, so any session will do.
        heard -> stream.onAir != null
        else -> true
    }
}
