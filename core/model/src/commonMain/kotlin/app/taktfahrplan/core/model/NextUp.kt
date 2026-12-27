package app.taktfahrplan.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** How long an item that has begun is still the next one, for those who are late. */
public val justStarted: Duration = 5.minutes

/** The planned item to leave for next. */
public data class NextUp(
    val item: PlanItem,
    /** Walking time to it, or `null` if unknown. */
    val walk: Duration?,
    /** What else is planned at the same time and not over yet, ordered by start. */
    val overlapping: List<PlanItem>,
    /** Whether [walk] is an estimate, see [WalkingTime.isEstimate]. Then [leaveAt] is one too. */
    val isWalkEstimate: Boolean = false,
) {
    /** When to leave to arrive at the start. Without a known walk this is the start itself. */
    val leaveAt: Instant
        get() = item.start - (walk ?: Duration.ZERO)
}

/** What a visitor has to do about the next item at one moment. */
public sealed interface Departure {
    /** There is time left before leaving. */
    public data class LeaveIn(val time: Duration) : Departure

    /** It is time to leave, or already too late to be there at the start. */
    public data object LeaveNow : Departure

    /** The item is yet to start, and there is no walk or none that is known. */
    public data class StartsIn(val time: Duration) : Departure

    /** The item has begun. */
    public data class Running(val since: Duration) : Departure
}

/** What to do about this item at [now]. Counts whole minutes, so that it is the same for all of a minute. */
public fun NextUp.departureAt(now: Instant): Departure {
    val minute = Instant.fromEpochSeconds(now.epochSeconds - now.epochSeconds.mod(60))
    return when {
        item.start <= minute -> Departure.Running(minute - item.start)
        walk == null || walk == Duration.ZERO -> Departure.StartsIn(item.start - minute)
        leaveAt <= minute -> Departure.LeaveNow
        else -> Departure.LeaveIn(leaveAt - minute)
    }
}

/**
 * Every own entry and Going pick that is not over yet, with the way to it, ordered by start. Cancelled sessions do not
 * count.
 *
 * @param sessions the whole schedule, which has the current times and rooms of the picks
 * @param from where the visitor is, or `null` if unknown
 */
public fun plannedAhead(
    sessions: List<Session>,
    now: Instant,
    from: RoomId?,
    plan: Plan,
    walking: WalkingTimes,
): List<NextUp> {
    val going = sessions
        .filter { !it.cancelled && plan.picks[it.id]?.state == PickState.Going }
        .map { PlanItem.Picked(it, PickState.Going) }
    val planned = (going + plan.own).filter { it.end > now }.sortedWith(itemOrder)
    return planned.map { item ->
        val walk = walking.between(from, item.roomId)
        NextUp(
            item = item,
            walk = walk?.minutes?.minutes,
            overlapping = planned.filter { it != item && it.start < item.end && it.end > item.start },
            isWalkEstimate = walk?.isEstimate == true,
        )
    }
}

/**
 * The one of [plannedAhead] to leave for next, or `null` if none is left.
 *
 * Of items at the same time it is the one to leave for first. An item stays the next one for a few minutes after its
 * start, unless it is time to leave for another one.
 *
 * @param sessions the whole schedule, which has the current times and rooms of the picks
 * @param from where the visitor is, or `null` if unknown
 */
public fun nextUp(sessions: List<Session>, now: Instant, from: RoomId?, plan: Plan, walking: WalkingTimes): NextUp? {
    val options = plannedAhead(sessions, now, from, plan, walking).filter { it.item.start + justStarted > now }

    val (started, upcoming) = options.partition { it.item.start <= now }
    val first = upcoming.firstOrNull() ?: return started.lastOrNull()
    val next = upcoming.filter { it == first || it.item in first.overlapping }.minBy { it.leaveAt }
    return if (next.leaveAt <= now) next else started.lastOrNull() ?: next
}
