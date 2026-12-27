package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.model.wayTo
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val beforeLeaving = 15.minutes
private val beforeStart = 10.minutes

/** What the visitor has to know to be at a session in time. */
internal data class Reminder(
    val sessionId: SessionId,
    val title: String,
    /** The room, or what the schedule says instead. */
    val place: String?,
    val start: Instant,
    /** When to leave, the start itself for a visitor who is already there, or `null` if the way is not known. */
    val leaveAt: Instant?,
    /** Whether [leaveAt] is an estimate, because nobody has measured the way. */
    val isEstimate: Boolean = false,
    /** See [Way.target]. `null` if there is no way to go or nobody knows where to. */
    val wayTarget: String? = null,
) {
    val way: Way?
        get() = wayTarget?.let { Way(it, start) }

    val showFrom: Instant
        get() = leaveAt?.minus(beforeLeaving) ?: (start - beforeStart)

    /** Tells a reminder from one of the same session at another time or place, which is news to the visitor. */
    val appointment: String
        get() = "${start.toEpochMilliseconds()} ${sessionId.value} $place"

    fun phaseAt(now: Instant): Phase = when {
        leaveAt == null || leaveAt == start -> Phase.StartsSoon
        now < leaveAt -> Phase.LeaveLater
        else -> Phase.LeaveNow
    }
}

/** What a reminder is about at one moment. */
internal enum class Phase {
    LeaveLater,
    LeaveNow,

    /** There is no way to go, or none that is known. */
    StartsSoon,
}

/** The reminder of this item, or `null` for an own entry, which is no event the visitor has signed up for. */
internal fun NextUp.toReminder(rooms: Map<RoomId, Room>): Reminder? {
    val session = (item as? PlanItem.Picked)?.session ?: return null
    return Reminder(
        sessionId = session.id,
        title = session.title,
        place = session.roomId?.let(rooms::get)?.name ?: session.locationText?.takeIf { it.isNotBlank() },
        start = session.start,
        leaveAt = leaveAt.takeIf { walk != null },
        isEstimate = isWalkEstimate,
        wayTarget = item.wayTo(rooms[session.roomId]).takeUnless { walk == Duration.ZERO && !isWalkEstimate }?.target,
    )
}
