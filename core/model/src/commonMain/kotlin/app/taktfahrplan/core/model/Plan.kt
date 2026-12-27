package app.taktfahrplan.core.model

import kotlin.time.Instant

/** How firmly a session is planned, the firmest first. */
public enum class PickState { Going, Maybe, WatchLater }

/** An entry of the visitor's plan. */
public sealed interface PlanItem {
    /** A session from the schedule. */
    public data class Picked(val session: Session, val state: PickState) : PlanItem

    /** An appointment the visitor entered. */
    public data class Own(
        val id: Long,
        val title: String,
        val start: Instant,
        val end: Instant,
        /** Where it is, if the visitor chose a room. */
        val roomId: RoomId? = null,
    ) : PlanItem
}

/** A picked session as the plan remembers it, so that it survives leaving the schedule. */
public data class PlannedSession(
    val id: SessionId,
    val state: PickState,
    val title: String,
    val start: Instant,
    val end: Instant,
    val place: String?,
    /** Its ID before the host deleted that one and left or entered this one, or `null` if that never happened. */
    val previousId: SessionId? = null,
)

/** Everything the visitor has decided. */
public data class Plan(
    val picks: Map<SessionId, PlannedSession>,
    val own: List<PlanItem.Own>,
    /** Repeat keys of the sessions the visitor turned down. */
    val dismissed: Set<String>,
)

/** The days with something at a fixed time. What is only noted to watch later takes no time of the day. */
public fun Plan.plannedDays(): Set<CongressDay> =
    (picks.values.filter { it.state != PickState.WatchLater }.map { it.start } + own.map { it.start })
        .mapTo(HashSet()) { nearestCongressDay(it) }

/** A proposal that resolves overlaps in the plan. */
public data class PlanSuggestion(
    val keep: Set<SessionId>,
    val watchLater: Set<SessionId>,
    val drop: Set<SessionId>,
)
