package app.taktfahrplan.core.model

import kotlin.time.Instant

/** Where a session takes place, as the schedule names it. */
public data class SessionPlace(val roomId: RoomId?, val locationText: String?)

/** A session got another room or, without rooms, another location text. */
public data class PlaceChange(val old: SessionPlace, val new: SessionPlace)

/** A change of the schedule that affects a planned session. */
public sealed interface PlanChange {
    public val id: SessionId

    /** The title as the plan remembers it. */
    public val title: String

    /** Another time, possibly together with another place. */
    public data class Moved(
        override val id: SessionId,
        override val title: String,
        val oldStart: Instant,
        val oldEnd: Instant,
        val newStart: Instant,
        val newEnd: Instant,
        /** `null` if the place stayed the same. */
        val place: PlaceChange?,
    ) : PlanChange

    /** Another place at the same time. */
    public data class RoomChanged(
        override val id: SessionId,
        override val title: String,
        val place: PlaceChange,
    ) : PlanChange

    /** Cancelled or gone from the schedule. */
    public data class Cancelled(override val id: SessionId, override val title: String) : PlanChange

    /** No longer cancelled. Time and place are the current ones, which may differ from the earlier ones. */
    public data class Reinstated(
        override val id: SessionId,
        override val title: String,
        val start: Instant,
        val end: Instant,
        val place: SessionPlace,
    ) : PlanChange

    /** Only the title is another one, see [isAnotherTitle]. */
    public data class Renamed(override val id: SessionId, override val title: String) : PlanChange

    /** The host has deleted it and entered it again, and nothing else changed. The pick has moved to the new session. */
    public data class EnteredAgain(override val id: SessionId, override val title: String) : PlanChange
}

/** A change that the visitor has not seen yet. */
public data class UnseenChange(
    val change: PlanChange,
    /** The room before, if it changed and is known. */
    val oldRoom: Room?,
    /** Where the session is now, by the name of the room or else as the schedule says it, or `null` if it does not. */
    val place: String? = null,
    /** Whether the schedule went back to what the visitor knew before they heard of another time or place. */
    val isTakenBack: Boolean = false,
    /** Whether the host entered the session again, apart from what else has changed. */
    val isEnteredAgain: Boolean = false,
    /** The title before, if it is another one now, apart from what else has changed. */
    val oldTitle: String? = null,
) {
    /** The changed session. */
    val id: SessionId get() = change.id
}

/** Where the session was before, or `null` if that did not change. */
public val PlanChange.oldPlace: SessionPlace?
    get() = when (this) {
        is PlanChange.Moved -> place?.old
        is PlanChange.RoomChanged -> place.old
        is PlanChange.Cancelled, is PlanChange.Reinstated, is PlanChange.Renamed, is PlanChange.EnteredAgain -> null
    }

/**
 * What changed for the picked sessions between two states of the schedule, ordered by new start and ID.
 *
 * A session that is missing in [after] counts as cancelled. One that is missing in [before] is not reported.
 *
 * @param enteredAgain the sessions that are to be reported even if nothing about them changed
 */
public fun planChanges(
    before: List<Session>,
    after: List<Session>,
    plan: Plan,
    enteredAgain: Set<SessionId> = emptySet(),
): List<PlanChange> {
    val old = before.filter { it.id in plan.picks }.associateBy { it.id }
    val new = after.filter { it.id in plan.picks }.associateBy { it.id }
    return old.values
        // A session that left the schedule keeps its old start.
        .sortedWith(compareBy<Session> { (new[it.id] ?: it).start }.thenBy { it.id.value })
        .mapNotNull { session ->
            val title = plan.picks.getValue(session.id).title
            changeOf(session, new[session.id], title)
                ?: PlanChange.EnteredAgain(session.id, title).takeIf { session.id in enteredAgain && !session.cancelled }
        }
}

private fun changeOf(old: Session, new: Session?, title: String): PlanChange? {
    val id = old.id
    if (new == null || new.cancelled) {
        return if (old.cancelled) null else PlanChange.Cancelled(id, title)
    }
    if (old.cancelled) return PlanChange.Reinstated(id, title, new.start, new.end, new.place)

    val place = placeChange(old, new)
    return when {
        old.start != new.start || old.end != new.end ->
            PlanChange.Moved(id, title, old.start, old.end, new.start, new.end, place)
        place != null -> PlanChange.RoomChanged(id, title, place)
        isAnotherTitle(old.title, new.title) -> PlanChange.Renamed(id, new.title)
        else -> null
    }
}

private fun placeChange(old: Session, new: Session): PlaceChange? {
    val same = old.roomId == new.roomId &&
        (old.roomId != null || old.locationText.orEmpty().trim() == new.locationText.orEmpty().trim())
    return if (same) null else PlaceChange(old.place, new.place)
}

private val Session.place: SessionPlace
    get() = SessionPlace(roomId, locationText)
