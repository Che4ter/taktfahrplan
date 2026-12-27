package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange
import kotlin.time.Instant

/** What [PlanScreen] shows. */
internal sealed interface PlanUiState {
    data object Loading : PlanUiState

    data class Content(
        val day: CongressDay,
        /** The days with something at a fixed time. */
        val plannedDays: Set<CongressDay>,
        /** What changed about the plan since the visitor looked at it, from all days, ordered by start. */
        val changes: List<PlannedEvent>,
        /** How many sessions of the day the visitor has not decided about, without repetitions. */
        val openCount: Int,
        /** How many overlaps are still ahead. */
        val conflictCount: Int,
        /** The timeline of [day], ordered by time. */
        val rows: List<PlanRow>,
        /** What to watch later and what has a recording, from all days, ordered by start. */
        val watchLater: List<WatchLaterEvent>,
        /** The places an own entry can have, the main stages first. */
        val rooms: List<Room>,
        /** When a new own entry starts unless the visitor says otherwise. */
        val newEntryStart: Instant,
        val colorMode: ColorMode,
        val lastChange: PickChange?,
        /** Set as long as there has never been a schedule on this device. */
        val noSchedule: NoSchedule? = null,
        /** The plan is there, but only an update of the app can show it. */
        val isPlanFromNewerApp: Boolean = false,
    ) : PlanUiState
}

/** How far the first schedule is. */
internal sealed interface NoSchedule {
    data object Loading : NoSchedule

    data class Failed(val error: SyncError, val retrying: Boolean) : NoSchedule
}

/** [pick] is `null` for a session that could be planned. */
internal data class PlannedEvent(
    val session: Session,
    val room: Room?,
    val pick: PickState?,
    /** What the visitor does not know yet about it. */
    val change: UnseenChange? = null,
)

/** An event of the plan and how it can be watched. */
internal data class WatchLaterEvent(val event: PlannedEvent, val media: MediaState)

/** One row of the timeline. */
internal sealed interface PlanRow {
    /** Unique in the timeline of a day. */
    val key: String

    data class Entry(val entry: PlanEntry) : PlanRow {
        override val key = entry.key
    }

    /** Entries that form a chain of overlaps, ordered by start. */
    data class Conflict(
        val entries: List<PlanEntry>,
        /** `null` once nothing ahead overlaps any more. */
        val resolution: Resolution?,
    ) : PlanRow {
        override val key = entries.joinToString(prefix = "conflict ") { it.key }
    }

    /** The way to the next entry. */
    data class Walk(
        val minutes: Int,
        /** Whether only the halls are known, not the way between the rooms. */
        val isEstimate: Boolean,
        /** The minutes there are, if they are not enough. */
        val available: Int?,
        /** Where it goes, if that is another building. */
        val to: Room?,
        val isOver: Boolean,
        override val key: String,
    ) : PlanRow

    data class Gap(
        val from: Instant,
        val until: Instant,
        /** What can be attended from start to end. The main stage comes first, and what has no place last. */
        val events: List<PlannedEvent>,
    ) : PlanRow {
        override val key = "gap ${until.epochSeconds}"
    }

    data class Now(val time: Instant) : PlanRow {
        override val key = "now"
    }
}

internal data class PlanEntry(
    val item: PlanItem,
    val room: Room?,
    val isOver: Boolean,
    /** What to do about it if this is where the visitor has to be next, else `null`. */
    val departure: Departure?,
    /** What the visitor does not know yet about it. */
    val change: UnseenChange? = null,
    /** Whether [departure] rests on an estimate of the walk. */
    val isWalkEstimate: Boolean = false,
) {
    val isNext: Boolean get() = departure != null

    val key: String
        get() = when (item) {
            is PlanItem.Picked -> item.session.id.value
            is PlanItem.Own -> "own ${item.id}"
        }
}

/** What to do about overlapping entries. */
internal sealed interface Resolution {
    /** Only own entries overlap, and nobody but the visitor can decide about them. */
    data object MoveOwn : Resolution

    /** Titles are ordered by start. */
    data class Suggested(
        val suggestion: PlanSuggestion,
        val keep: List<String>,
        val watchLater: List<String>,
        val drop: List<String>,
        /** Those that do not stay but run again. */
        val repeats: List<LaterRepeat>,
    ) : Resolution
}

internal data class LaterRepeat(val title: String, val start: Instant)
