package app.taktfahrplan.feature.schedule.calendar

import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.CalendarLayout
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.HourCell
import app.taktfahrplan.core.model.KindCount
import app.taktfahrplan.core.model.PlacedSession
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.layoutCalendar
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.feature.schedule.timedPicks
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.DurationUnit
import kotlin.time.Instant

internal const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

/** Shorter sessions are drawn as long as this, if there is room below them. */
private const val SHORTEST_BLOCK = 15f

/** One congress day in the calendar. All times are minutes since the start of [day], so they mean the same on every day. */
internal data class CalendarDay(
    val day: CongressDay,
    /** The first full hour to show. It does not depend on the filter. */
    val first: Int,
    /** The full hour after the last session. */
    val last: Int,
    val layout: CalendarLayout,
    /** The rooms of [layout]. */
    val rooms: Map<RoomId, Room>,
    /** What is drawn in the columns: room by room, and within a room in the order of time. */
    val items: List<CalendarItem>,
    val strip: DayStrip,
) {
    val minutes: Int
        get() = last - first

    fun minuteAt(instant: Instant): Float = (instant - day.start).inMinutes()

    /** The minute of [now], or the closest one that is shown. `null` if [day] is another day. */
    fun closestTo(now: Instant): Float? =
        if (now >= day.start && now < day.end) minuteAt(now).coerceIn(first.toFloat(), last.toFloat()) else null

    /** This day made of the equal parts of [old], because the screen draws only what is another instance again. */
    fun reusing(old: CalendarDay?): CalendarDay {
        if (old == null || old.day != day) return this
        if (this == old) return old
        val known = old.items.associateBy { it.key }
        return copy(items = items.map { item -> known[item.key]?.takeIf { it == item } ?: item })
    }

    fun instantAt(minute: Float): Instant = Instant.fromEpochSeconds(day.start.epochSeconds + (minute * SECONDS_PER_MINUTE).toLong())
}

private const val SECONDS_PER_MINUTE = 60

/** Something to draw in a column, from one minute until another. */
internal sealed interface CalendarItem {
    val key: String
    val column: Int
    val from: Float
    val until: Float

    /** Whether it is over. */
    val isPast: Boolean
}

internal data class SessionItem(
    val row: ScheduleRow,
    override val column: Int,
    override val from: Float,
    override val until: Float,
    override val isPast: Boolean,
    /** Set if this is a pick on top of its folded hall. */
    val overlay: Overlay? = null,
    /** Whether the visitor goes there next. */
    val isNext: Boolean = false,
) : CalendarItem {
    override val key: String
        get() = row.id.value
}

/** Which of [lanes] equal parts a pick takes, because picks in the same hall can overlap. */
internal data class Overlay(val lane: Int, val lanes: Int)

/** What starts within one hour in a folded hall. */
internal data class HourItem(
    val group: CalendarGroup,
    val start: Instant,
    override val column: Int,
    override val from: Float,
    override val until: Float,
    override val isPast: Boolean,
    val starting: List<ScheduleRow>,
    /** What started earlier and is still on. */
    val running: List<ScheduleRow>,
    val kinds: List<KindCount>,
    /** How many picks lie side by side on top of its hall, or 0 if there is none on top of this hour. */
    val pickLanes: Int,
) : CalendarItem {
    /** Those of [starting] that take place. */
    val onSchedule: List<ScheduleRow> = starting.filter { !it.cancelled }

    /** Without the picks, which lie on top of the hour with their own title. */
    val titled: List<ScheduleRow>
        get() = onSchedule.filter { it.pick !in timedPicks }

    /** How many of [starting] take place. */
    val count: Int
        get() = onSchedule.size

    val mainKind: SessionKind
        get() = kinds.firstOrNull()?.kind ?: starting.first().kind

    /** The most frequent track, or `null` if most sessions have none. */
    val mainTrack: Track? = onSchedule.groupingBy { it.track }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<Track?, Int>> { it.value }.thenBy(nullsLast()) { it.key })
        .firstOrNull()?.key

    override val key: String
        get() = "$group ${start.epochSeconds}"
}

/** Arranges the sessions of [day] that pass the filter. */
internal class CalendarBuilder(
    private val day: CongressDay,
    private val rooms: Map<RoomId, Room>,
    private val plan: Plan,
    private val now: Instant,
    private val next: SessionId?,
    private val colorMode: ColorMode,
    private val rowOf: (Session) -> ScheduleRow,
) {
    /** @param all every session of the day, so that the filter does not change which hours there are */
    fun build(all: List<Session>, shown: List<Session>, unfolded: Set<CalendarGroup>): CalendarDay {
        val first = floorToHour(all.minOfOrNull { minuteOf(it.start) } ?: 0f)
        val last = ceilToHour(all.maxOfOrNull { minuteOf(it.end) } ?: MINUTES_PER_DAY.toFloat()).coerceAtLeast(first + MINUTES_PER_HOUR)
        val layout = layoutCalendar(shown, rooms, unfolded)
        return CalendarDay(
            day = day,
            first = first,
            last = last,
            layout = layout,
            rooms = shown.mapNotNullTo(HashSet()) { it.roomId }.mapNotNull { id -> rooms[id]?.let { id to it } }.toMap(),
            items = layout.groups.flatMap { group ->
                when (group) {
                    is HallGroup.Expanded -> group.rooms.flatMap { blocks(it.sessions) }
                    is HallGroup.Collapsed -> picksOn(group).let { picks -> cells(group, picks) + picks }
                }
            },
            strip = stripOf(shown, first, last),
        )
    }

    private fun minuteOf(instant: Instant) = (instant - day.start).inMinutes().coerceIn(0f, MINUTES_PER_DAY.toFloat())

    private fun blocks(sessions: List<PlacedSession>): List<SessionItem> {
        val nextStart = HashMap<Int, Float>()
        return sessions.asReversed().map { (session, _, column) ->
            val limit = nextStart.put(column, minuteOf(session.start)) ?: MINUTES_PER_DAY.toFloat()
            blockOf(session, column, limit)
        }.asReversed()
    }

    private fun blockOf(session: Session, column: Int, limit: Float, overlay: Overlay? = null): SessionItem {
        val from = minuteOf(session.start)
        val until = minuteOf(session.end)
        val shortest = (from + SHORTEST_BLOCK).coerceAtMost(maxOf(limit, until))
        return SessionItem(
            row = rowOf(session),
            column = column,
            from = from,
            until = maxOf(until, shortest),
            isPast = session.end <= now,
            overlay = overlay,
            isNext = session.id == next,
        )
    }

    private fun cells(group: HallGroup.Collapsed, picks: List<SessionItem>): List<HourItem> {
        val sessions = group.hours.flatMap { it.sessions }
        return group.hours.map { hour ->
            val end = hour.start + 1.hours
            HourItem(
                group = group.group,
                start = hour.start,
                column = group.firstColumn,
                from = minuteOf(hour.start),
                until = minuteOf(end),
                isPast = end <= now,
                starting = hour.sessions.map(rowOf),
                running = sessions.filter { it.isOnAt(hour) }.map(rowOf),
                kinds = hour.kinds,
                pickLanes = picks.find { it.from < minuteOf(end) && it.until > minuteOf(hour.start) }?.overlay?.lanes ?: 0,
            )
        }
    }

    private fun Session.isOnAt(hour: HourCell) = !cancelled && start < hour.start && end > hour.start

    private fun picksOn(group: HallGroup.Collapsed): List<SessionItem> {
        val picked = group.hours.flatMap { it.sessions }.filter { plan.picks[it.id]?.state in timedPicks }
        val laneEnds = mutableListOf<Instant>()
        val lanes = picked.map { session ->
            val free = laneEnds.indexOfFirst { it <= session.start }
            if (free >= 0) free.also { laneEnds[it] = session.end } else laneEnds.size.also { laneEnds += session.end }
        }
        return picked.zip(lanes) { session, lane ->
            blockOf(session, group.firstColumn, MINUTES_PER_DAY.toFloat(), Overlay(lane, laneEnds.size))
        }
    }

    private fun stripOf(shown: List<Session>, first: Int, last: Int): DayStrip {
        fun spanOf(start: Instant, end: Instant, isFirm: Boolean) =
            if (start < day.end && end > day.start) PlanSpan(minuteOf(start), minuteOf(end), isFirm) else null
        val picks = plan.picks.values.filter { it.state in timedPicks }.map { spanOf(it.start, it.end, isFirm = it.state == PickState.Going) }
        val own = plan.own.map { spanOf(it.start, it.end, isFirm = true) }
        return DayStrip(
            layers = stripLayers(
                shown.filter { !it.cancelled }.map { StripSession(it.kind, it.track, minuteOf(it.start), minuteOf(it.end)) },
                colorMode,
                first,
                last,
            ),
            plan = (picks + own).filterNotNull()
                .filter { it.until > first && it.from < last }
                .sortedBy { it.from },
        )
    }
}

private fun Duration.inMinutes(): Float = toDouble(DurationUnit.MINUTES).toFloat()

private fun floorToHour(minute: Float) = floor(minute / MINUTES_PER_HOUR).toInt() * MINUTES_PER_HOUR

private fun ceilToHour(minute: Float) = ceil(minute / MINUTES_PER_HOUR).toInt() * MINUTES_PER_HOUR
