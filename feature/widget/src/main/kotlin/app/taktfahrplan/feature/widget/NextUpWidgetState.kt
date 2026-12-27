package app.taktfahrplan.feature.widget

import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.TimelineEntry
import app.taktfahrplan.core.model.buildTimeline
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.departureAt
import app.taktfahrplan.core.model.end
import app.taktfahrplan.core.model.justStarted
import app.taktfahrplan.core.model.roomId
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.title
import kotlin.time.Duration
import kotlin.time.Instant

/** What the widget shows. All times in it are times of the clock, so it stays right without being drawn every minute. */
internal sealed interface NextUpWidgetState {
    data class Next(
        val event: WidgetEvent,
        val lead: Lead,
        /** The rest of the day in order, with the [event], with what is running and with what is marked as Maybe. */
        val today: List<WidgetRow>,
    ) : NextUpWidgetState

    /** Nothing is firmly planned any more today. */
    data class NothingNext(
        val reason: Reason,
        /** What is planned next on another day. */
        val later: WidgetEvent? = null,
        /** The events marked as Maybe that could still be next, in order. */
        val maybes: List<WidgetEvent> = emptyList(),
    ) : NextUpWidgetState

    enum class Reason { NothingLeft, EmptyPlan, BeforeCongress, AfterCongress, NoSchedule, Unreadable }
}

/** The time that matters now for the next event. */
internal sealed interface Lead {
    val time: Instant
    val isEstimate: Boolean get() = false

    data class LeaveAt(override val time: Instant, override val isEstimate: Boolean) : Lead

    /** There is no way to it, or none that is known. */
    data class StartsAt(override val time: Instant) : Lead

    data class RunningSince(override val time: Instant) : Lead
}

internal data class WidgetEvent(
    /** `null` for an own entry. */
    val id: SessionId?,
    val title: String,
    val start: Instant,
    val end: Instant,
    val room: Room?,
    val locationText: String?,
)

internal sealed interface WidgetRow {
    data class Event(
        val event: WidgetEvent,
        val isNext: Boolean = false,
        val isRunning: Boolean = false,
        val isMaybe: Boolean = false,
    ) : WidgetRow

    data class Free(val time: Duration) : WidgetRow
}

/** What to show at this [moment]. Goes through the whole schedule, so call it off the main thread. */
internal fun nextUpWidgetState(moment: Moment): NextUpWidgetState {
    val outlook = moment.outlook
    val now = moment.now
    val next = moment.next
    val today = congressDayOf(now)
    return when {
        !outlook.isComplete -> NextUpWidgetState.NothingNext(NextUpWidgetState.Reason.Unreadable)
        next != null -> NextUpWidgetState.Next(
            event = next.item.toEvent(outlook.rooms),
            lead = next.leadAt(now),
            today = outlook.restOfDay(now, next.item),
        )
        else -> NextUpWidgetState.NothingNext(
            reason = when {
                now >= CongressDay.entries.last().end -> NextUpWidgetState.Reason.AfterCongress
                outlook.sessions.isEmpty() -> NextUpWidgetState.Reason.NoSchedule
                !outlook.hasAnythingPlanned -> NextUpWidgetState.Reason.EmptyPlan
                today == null -> NextUpWidgetState.Reason.BeforeCongress
                else -> NextUpWidgetState.Reason.NothingLeft
            },
            later = moment.later?.item?.toEvent(outlook.rooms),
            maybes = outlook.maybesBetween(now, today?.end ?: CongressDay.entries.last().end),
        )
    }
}

/**
 * When the widget looks different after [now] if no data changes until then, or `null` if it never does. It is one of the
 * moments at which something is left for, begins or ends, a position stops to count or a day begins.
 */
internal fun Outlook.nextChangeAfter(now: Instant): Instant? {
    val current = nextUpWidgetState(Moment(now, this))
    // Then something else says where the visitor is, or nothing. This outlook goes on with its position, so it cannot tell.
    val placeEnds = staysAt(now).map { it.countsUntil }
    val planned = plannedAhead(now).flatMap {
        listOf(it.leaveAt, it.item.start, it.item.start + justStarted, it.item.end)
    }
    val maybes = sessions.filter { plan.picks[it.id]?.state == PickState.Maybe }.map { it.start }
    val days = CongressDay.entries.flatMap { listOf(it.start, it.end) }
    return (planned + maybes + days + placeEnds)
        .filter { it > now }
        .distinct()
        .sorted()
        .firstOrNull { it in placeEnds || nextUpWidgetState(Moment(it, this)) != current }
}

/** A schedule that does not list a pick could not be read: it has every pick, also those that were cancelled. */
internal val Outlook.isComplete: Boolean
    get() = isPlanRead && (sessions.isNotEmpty() || plan.picks.isEmpty())

private val Outlook.hasAnythingPlanned: Boolean
    get() = plan.own.isNotEmpty() || plan.picks.values.any { it.state != PickState.WatchLater }

private fun Outlook.maybesBetween(now: Instant, end: Instant): List<WidgetEvent> = sessions
    .filter { !it.cancelled && it.start > now && it.start < end && plan.picks[it.id]?.state == PickState.Maybe }
    .sortedWith(compareBy({ it.start }, { it.end }, { it.id.value }))
    .map { PlanItem.Picked(it, PickState.Maybe).toEvent(rooms) }

private fun NextUp.leadAt(now: Instant): Lead = when (departureAt(now)) {
    is Departure.LeaveIn, Departure.LeaveNow -> Lead.LeaveAt(leaveAt, isWalkEstimate)
    is Departure.StartsIn -> Lead.StartsAt(item.start)
    is Departure.Running -> Lead.RunningSince(item.start)
}

private fun Outlook.restOfDay(now: Instant, next: PlanItem): List<WidgetRow> {
    val day = congressDayOf(now)
    // Early in the morning it can be time to leave for the next day while this one is not over yet.
    val items = plannedAhead(now).map { it.item }.filter { it == next || congressDayOf(it.start) == day }
    fun rowOf(item: PlanItem) = WidgetRow.Event(item.toEvent(rooms), isNext = item == next, isRunning = item.start <= now)
    val planned = buildTimeline(items, candidates = emptyList(), walking, now = null).flatMap { entry ->
        when (entry) {
            is TimelineEntry.Single -> listOf(entry.item.start to rowOf(entry.item))
            is TimelineEntry.Conflict -> entry.items.map { it.start to rowOf(it) }
            is TimelineEntry.Gap -> listOf(entry.from to WidgetRow.Free(entry.until - entry.from))
            is TimelineEntry.Walk -> emptyList()
        }
    }
    val maybes = day?.let { maybesBetween(now, it.end) }.orEmpty().map { it.start to WidgetRow.Event(it, isMaybe = true) }
    // The sort is stable, so what is firmly planned comes before a Maybe at the same time.
    return (planned + maybes).sortedBy { (time, _) -> time }.map { (_, row) -> row }
}

private fun PlanItem.toEvent(rooms: Map<RoomId, Room>): WidgetEvent {
    val session = (this as? PlanItem.Picked)?.session
    return WidgetEvent(
        id = session?.id,
        title = title,
        start = start,
        end = end,
        room = rooms[roomId],
        locationText = session?.locationText,
    )
}
