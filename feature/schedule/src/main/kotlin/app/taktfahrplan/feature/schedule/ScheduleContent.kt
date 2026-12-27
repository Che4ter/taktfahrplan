package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ChosenDay
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.berlinDate
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.dayAt
import app.taktfahrplan.core.model.filteredBy
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.isSigned
import app.taktfahrplan.core.model.mainStageNames
import app.taktfahrplan.core.model.nearestCongressDay
import app.taktfahrplan.core.model.plannedDays
import app.taktfahrplan.core.model.speakerNames
import app.taktfahrplan.core.model.wayTo
import app.taktfahrplan.feature.schedule.calendar.CalendarBuilder
import app.taktfahrplan.feature.schedule.calendar.CalendarDay
import kotlin.time.Instant

private const val LARGEST_WHOLE_GROUP = 7
private const val ROWS_OF_LARGE_GROUP = 5

/** What is only noted to watch later takes no time of the day. */
internal val timedPicks = setOf(PickState.Going, PickState.Maybe)

/** What the visitor chose on the schedule screen. */
internal data class ScheduleInput(
    /** `null` follows the date. */
    val day: ChosenDay? = null,
    val filter: ScheduleFilter = ScheduleFilter(),
    /** Whether [filter] gets the next two hours as its start window for as long as the current day is shown. */
    val followsNow: Boolean = false,
    /** When the congress day is over for which the start window of [filter] or [followsNow] was chosen. */
    val startWindowUntil: Instant? = null,
    val expandedGroups: Set<String> = emptySet(),
    val showEarlier: Boolean = false,
    /** The halls that the visitor unfolded in the calendar. */
    val unfolded: Set<CalendarGroup> = emptySet(),
) {
    fun withoutStartWindow() = copy(filter = filter.with(StartWindow.Any), followsNow = false, startWindowUntil = null)

    /** What still counts at [now]. */
    fun at(now: Instant) = if (startWindowUntil == null || now < startWindowUntil) this else withoutStartWindow()
}

/** The whole schedule with what the list looks up in it. */
internal class Schedule(
    val sessions: List<Session>,
    val rooms: Map<RoomId, Room>,
    val changes: Map<SessionId, UnseenChange> = emptyMap(),
    private val added: Set<SessionId> = emptySet(),
) {
    val stages: List<Room> = rooms.values.filter { it.isMainStage }.sortedBy { mainStageNames.indexOf(it.name) }

    /** Those with the most sessions first. */
    val otherRooms: List<Room> = sessions
        .filter { !it.cancelled }
        .groupingBy { it.roomId }
        .eachCount()
        .mapNotNull { (id, count) -> rooms[id]?.takeIf { !it.isMainStage }?.let { it to count } }
        .sortedWith(compareByDescending<Pair<Room, Int>> { it.second }.thenBy { it.first.name.lowercase() })
        .map { it.first }
        .distinctBy { it.name }

    /** Where the other rooms are. */
    val halls: List<Hall> =
        rooms.values.filter { !it.isMainStage && it.hall != Hall.Unknown }.map { it.hall }.distinct().sorted()

    /** Whether anything is interpreted into German Sign Language. */
    val anySigned: Boolean by lazy { sessions.any { it.isSigned } }

    private val startsByRepeatKey: Map<String, List<Instant>> = sessions
        .filter { !it.cancelled }
        .groupBy({ it.repeatKey }, { it.start })
        .filterValues { it.size > 1 }

    /** What joined the schedule lately and is not over at [now]. */
    fun newAt(now: Instant): Set<SessionId> =
        if (added.isEmpty()) emptySet() else sessions.filter { it.id in added && !it.cancelled && it.end > now }.mapTo(HashSet()) { it.id }

    /** The next repetition of [session] that is still to come. */
    fun nextRepeat(session: Session, now: Instant): Instant? =
        startsByRepeatKey[session.repeatKey]?.filter { it > session.start && it > now }?.minOrNull()
}

/** Everything the screen shows at this [moment]. The results of a search are always a list. Slow with a new query, so call it off the main thread. */
internal fun contentOf(
    schedule: Schedule,
    moment: Moment,
    settings: Settings,
    sync: SyncState,
    input: ScheduleInput,
): ScheduleUiState.Content {
    val now = moment.now
    val plan = moment.outlook.plan
    val today = congressDayOf(now)
    val day = input.day.dayAt(now)
    val nextTwoHours = if (day == today) nextTwoHours(now, day) else null
    // Nobody could take back a room or a hall that is no longer offered.
    val offered = input.filter.copy(
        otherRooms = input.filter.otherRooms.intersect(schedule.otherRooms.mapTo(HashSet()) { it.name }),
        halls = input.filter.halls.intersect(schedule.halls.toSet()),
    )
    val filter = if (input.followsNow && nextTwoHours != null) offered.with(nextTwoHours) else offered
    val searching = filter.query.isNotBlank()
    // What still runs belongs to today, even if it started before the day did.
    fun List<Session>.listed() = if (searching) {
        this
    } else {
        filter { nearestCongressDay(it.start) == day || day == today && it.isRunning(now) }
    }

    val new = schedule.newAt(now)
    val anyTopic = filter.copy(kinds = emptySet(), tracks = emptySet())
    val hitsOfAnyTopic = schedule.sessions.filteredBy(anyTopic, plan, schedule.rooms, new)
    val hits = if (filter == anyTopic) hitsOfAnyTopic else schedule.sessions.filteredBy(filter, plan, schedule.rooms, new)
    val listed = hits.listed()
    val listedOfAnyTopic = hitsOfAnyTopic.listed()

    val grouping = Grouping(schedule, plan, new, now, input, showsAll = searching)
    val parts = if (!searching && day == today) grouping.around(now, day, listed) else Parts(upcoming = grouping.byStart(listed))

    val next = (moment.next?.item as? PlanItem.Picked)?.session?.id
    fun calendar(): CalendarDay = CalendarBuilder(day, schedule.rooms, plan, now, next, settings.colorMode, grouping::row)
        .build(schedule.sessions.listed(), listed, input.unfolded)

    val shownCalendar = if (searching || settings.scheduleView == ScheduleView.List) null else calendar()

    return ScheduleUiState.Content(
        day = day,
        today = today,
        plannedDays = plan.plannedDays(),
        listGroups = parts.past.takeIf { input.showEarlier }.orEmpty() + listOfNotNull(parts.running) + parts.upcoming,
        earlier = parts.past.sumOf { it.count }.takeIf { it > 0 }?.let { Earlier(it, input.showEarlier) },
        nowGroupId = (parts.running ?: parts.upcoming.firstOrNull() ?: parts.past.lastOrNull())
            ?.id?.takeIf { !searching && day == today },
        firstResultAheadId = parts.upcoming.takeIf { searching }?.find { group -> group.rows.any { it.end > now } }?.id,
        counts = ScheduleCounts(
            hits = listed.size,
            hitsPerDay = hits.groupingBy { nearestCongressDay(it.start) }.eachCount(),
            kinds = listedOfAnyTopic.groupingBy { it.kind }.eachCount(),
            tracks = listedOfAnyTopic.mapNotNull { it.track }.groupingBy { it }.eachCount(),
            dismissed = schedule.sessions.listed().count { it.repeatKey in plan.dismissed && it.id !in plan.picks },
            new = listed.count { it.id in new },
            anySigned = schedule.anySigned,
        ),
        filter = filter,
        nextTwoHours = nextTwoHours,
        followsNow = input.followsNow && nextTwoHours != null,
        stages = schedule.stages,
        otherRooms = schedule.otherRooms,
        halls = schedule.halls,
        colorMode = settings.colorMode,
        lastUpdate = lastUpdateOf(sync, now),
        calendar = shownCalendar,
        closestToNow = shownCalendar?.closestTo(now),
    )
}

private fun Session.isRunning(now: Instant) = !cancelled && start <= now && now < end

private fun lastUpdateOf(sync: SyncState, now: Instant): LastUpdate? = sync.lastSuccess?.let {
    LastUpdate(it, isToday = it.berlinDate() == now.berlinDate(), sync.error)
}

/** The list of the current day in the order of time. */
private class Parts(
    val past: List<SessionGroup> = emptyList(),
    val running: SessionGroup? = null,
    val upcoming: List<SessionGroup>,
)

private class Grouping(
    private val schedule: Schedule,
    private val plan: Plan,
    private val new: Set<SessionId>,
    private val now: Instant,
    private val input: ScheduleInput,
    private val showsAll: Boolean,
) {
    private val order = compareBy<Session> { it.id !in plan.picks }
        .thenBy { it.kind }
        .thenBy(nullsLast()) { schedule.rooms[it.roomId]?.name ?: it.locationText }
        .thenBy { it.title }

    fun around(now: Instant, day: CongressDay, sessions: List<Session>): Parts {
        val (upcoming, started) = sessions.partition { it.start > now }
        val (running, past) = started.partition { it.isRunning(now) }
        return Parts(
            past = byStart(past),
            running = running.takeIf { it.isNotEmpty() }?.let { group(RUNNING, day, start = null, it) },
            upcoming = byStart(upcoming),
        )
    }

    fun byStart(sessions: List<Session>): List<SessionGroup> =
        sessions.groupBy { it.start }.toSortedMap().map { (start, sameStart) ->
            group(start.epochSeconds.toString(), nearestCongressDay(start), start, sameStart)
        }

    private fun group(id: String, day: CongressDay, start: Instant?, sessions: List<Session>): SessionGroup {
        val whole = showsAll || sessions.size <= LARGEST_WHOLE_GROUP || id in input.expandedGroups
        val rows = sessions.sortedWith(order).take(if (whole) sessions.size else ROWS_OF_LARGE_GROUP)
        return SessionGroup(id, day, start, sessions.size, rows.map(::row))
    }

    fun row(session: Session) = ScheduleRow(
        id = session.id,
        title = session.title,
        speakers = session.speakerNames(),
        start = session.start,
        end = session.end,
        room = schedule.rooms[session.roomId],
        locationText = session.locationText,
        languages = session.languages,
        kind = session.kind,
        track = session.track,
        pick = plan.picks[session.id]?.state,
        recordingPlanned = session.recordingPlanned,
        nextRepeat = schedule.nextRepeat(session, now),
        cancelled = session.cancelled,
        isNew = session.id in new,
        turnedDown = session.repeatKey in plan.dismissed && session.id !in plan.picks,
        change = schedule.changes[session.id],
        hubUrl = session.hubUrl,
        way = session.wayTo(schedule.rooms[session.roomId]),
    )

    private companion object {
        const val RUNNING = "running"
    }
}
