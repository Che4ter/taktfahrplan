package app.taktfahrplan.feature.now

import app.taktfahrplan.core.data.Place
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.Way
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal sealed interface NowUiState {
    data object Loading : NowUiState

    /** There has never been a schedule on this device, and loading it failed. */
    data class Offline(val error: SyncError, val retrying: Boolean) : NowUiState

    data class Content(
        /** The current minute. */
        val now: Instant,
        val phase: Phase,
        /** What to leave for next, or `null` if today has nothing left. */
        val next: NextEvent?,
        /** The first thing planned after today, if today has nothing left. */
        val later: LaterEvent?,
        /** What the visitor may go to today, if nothing firm is left today. */
        val maybes: MaybesLeft?,
        /** The day to sort through, because nothing is planned for it yet although it has something to offer. */
        val dayToSort: CongressDay?,
        /** `null` outside the congress. */
        val spontaneous: Spontaneous?,
        val colorMode: ColorMode,
        /** What else is on in the plan and can be watched from elsewhere. */
        val streams: List<LiveStream> = emptyList(),
        val lastChange: PickChange? = null,
        /** Whether the device could not store the room that was chosen last. */
        val roomNotSaved: Boolean = false,
    ) : NowUiState
}

internal enum class Phase { Before, During, After }

/** The session or own entry at the top. */
internal data class NextEvent(
    /** `null` for an own entry. */
    val id: SessionId?,
    val title: String,
    val speakers: String?,
    val start: Instant,
    val room: Room?,
    val locationText: String?,
    val departure: Departure,
    /** Walking time, or `null` if unknown. */
    val walk: Duration?,
    /** Whether [walk] is an estimate, and with it when to leave. */
    val isWalkEstimate: Boolean,
    /** Titles of what is planned at the same time. */
    val overlapping: List<String>,
    /** How to watch it from elsewhere. */
    val media: MediaState = MediaState.None,
    /** The way there, or `null` if nobody knows where to. */
    val way: Way? = null,
    val languages: List<String> = emptyList(),
    /** What the visitor does not know yet about it. */
    val change: UnseenChange? = null,
)

internal data class LaterEvent(val title: String, val start: Instant)

/** How many events are left that the visitor marked as Maybe, and the first of them. */
internal data class MaybesLeft(val count: Int, val title: String, val start: Instant)

/** What the visitor can join without having planned it. */
internal data class Spontaneous(
    /** Where the visitor is, or `null` if unknown. */
    val place: Place?,
    val rooms: RoomChoice,
    val freeTime: FreeTime,
    val kinds: Set<SessionKind>,
    val startingSoon: NowList,
    val running: NowList,
    /** What is on or about to start with a stream, however far away it is and however little is left. Can be in a list too. */
    val live: List<NowRow>,
) {
    /** The part of [live] that the lists do not show, as far as they are open. */
    fun otherStreams(showsAllSoon: Boolean, showsAllRunning: Boolean): List<NowRow> {
        val shown = (startingSoon.shown(showsAllSoon) + running.shown(showsAllRunning)).mapTo(HashSet()) { it.id }
        return live.filter { it.id !in shown }
    }
}

/** The rooms the visitor can be in. */
internal data class RoomChoice(
    val recent: List<Room>,
    val halls: List<RoomsInHall>,
    /** The pages of the streams, for the rooms that have one. */
    val streams: Map<RoomId, String> = emptyMap(),
)

internal data class RoomsInHall(val hall: Hall, val rooms: List<Room>)

/** How long the visitor has time. */
internal enum class FreeTime(val duration: Duration) {
    HalfHour(30.minutes),
    Hour(1.hours),
    TwoHours(2.hours),

    /** Only the plan limits it. */
    UntilNext(Duration.INFINITE),
}

/** Sessions, or the reason why there are none. */
internal data class NowList(val rows: List<NowRow>, val emptyBecause: EmptyReason?) {
    /** The best ones, or all after the visitor asked for more. */
    fun shown(showsAll: Boolean): List<NowRow> = if (showsAll) rows else rows.take(SHOWN_AT_FIRST)
}

private const val SHOWN_AT_FIRST = 5

internal sealed interface EmptyReason {
    /** There are only sessions of other kinds. */
    data object Kinds : EmptyReason

    /** Everything takes longer than the visitor has time. */
    data object FreeTime : EmptyReason

    /** The next thing in the plan leaves no time. */
    data object Plan : EmptyReason

    /** Everything starts before the visitor could be there. */
    data object TooFar : EmptyReason

    /** Nothing is on. The next session starts at [next], or never if that is `null`. */
    data class NothingOn(val next: Instant?) : EmptyReason
}

/** One session in a list. It does not change with the time, so that a passing minute leaves the list alone. */
internal data class NowRow(
    val id: SessionId,
    val title: String,
    val speakers: String?,
    val start: Instant,
    val end: Instant,
    val room: Room?,
    val locationText: String?,
    /** Walking time, or `null` if unknown. */
    val walk: Duration?,
    /** Whether [walk] is an estimate, and with it when to leave. */
    val isWalkEstimate: Boolean,
    val languages: List<String>,
    val kind: SessionKind,
    val track: Track?,
    val pick: PickState?,
    val recordingPlanned: Boolean,
    /** What the visitor does not know yet about it. */
    val change: UnseenChange? = null,
    val way: Way? = null,
    /** How to watch it from elsewhere. */
    val media: MediaState = MediaState.None,
)
