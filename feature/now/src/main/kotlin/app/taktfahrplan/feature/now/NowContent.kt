package app.taktfahrplan.feature.now

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.ReachableSession
import app.taktfahrplan.core.model.ReachableSessions
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.WalkingTimes
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.departureAt
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.nextUp
import app.taktfahrplan.core.model.reachable
import app.taktfahrplan.core.model.roomId
import app.taktfahrplan.core.model.start
import kotlin.math.floor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** What the visitor entered on this screen. */
internal data class NowInput(val freeTime: FreeTime = FreeTime.UntilNext, val kinds: Set<SessionKind> = emptySet())

internal class Schedule(
    val sessions: List<Session>,
    val rooms: Map<RoomId, Room>,
    val changes: Map<SessionId, UnseenChange> = emptyMap(),
) {
    val halls: List<RoomsInHall> = rooms.values
        .sortedWith(compareBy<Room> { it.hall }.thenByDescending { it.isMainStage }.thenBy { it.name.lowercase() })
        .groupBy { it.hall }
        .map { (hall, rooms) -> RoomsInHall(hall, rooms) }
}

/** Where the visitor is and was. */
internal data class Whereabouts(val room: RoomId?, val recent: List<RoomId>)

/** Everything the screen shows at [time]. Goes through the whole schedule, so call it off the main thread. */
internal fun contentOf(
    schedule: Schedule,
    plan: Plan,
    whereabouts: Whereabouts,
    measured: MeasuredWalks,
    colorMode: ColorMode,
    time: Instant,
    input: NowInput,
): NowUiState.Content {
    // The clock of the phone shows full minutes too, and the numbers have to match it.
    val now = time.startOfMinute()
    val today = congressDayOf(now)
    val endOfDay = endOfDay(now)
    val room = schedule.rooms[whereabouts.room]
    val walking = measured.among(schedule.rooms.values)
    val planned = nextUp(schedule.sessions, now, room?.id, plan, walking)
    // Early in the morning it can be time to leave for the next day while this one is not over yet.
    val next = planned?.takeIf { it.leaveAt < endOfDay }
    val maybes = today?.takeIf { next == null }?.maybesLeft(schedule.sessions, plan, now)

    return NowUiState.Content(
        now = now,
        phase = when {
            today != null -> Phase.During
            now < CongressDay.Day1.start -> Phase.Before
            else -> Phase.After
        },
        next = next?.toNextEvent(now, schedule),
        later = planned?.takeIf { next == null }?.let { LaterEvent(it.item.title, it.item.start) },
        maybes = maybes,
        dayToSort = today?.takeIf { next == null && maybes == null && it.isToSort(schedule.sessions, plan, now) },
        spontaneous = today?.let {
            val search = Search(schedule, now, room, plan, walking, input)
            Spontaneous(
                room = room,
                rooms = RoomChoice(recent = whereabouts.recent.mapNotNull(schedule.rooms::get), halls = schedule.halls),
                freeTime = input.freeTime,
                kinds = input.kinds,
                startingSoon = search.startingSoon(),
                running = search.running(),
            )
        },
        colorMode = colorMode,
    )
}

internal fun Instant.startOfMinute(): Instant = Instant.fromEpochSeconds(epochSeconds - epochSeconds.mod(60))

/** Days start at the same time as those of the congress, also around it. */
private fun endOfDay(now: Instant): Instant =
    CongressDay.Day1.start + (floor((now - CongressDay.Day1.start) / 1.days) + 1).days

/** Whether nothing is planned for this day, although some of it is still to come. */
private fun CongressDay.isToSort(sessions: List<Session>, plan: Plan, now: Instant): Boolean {
    val starts = plan.picks.values.filter { it.state == PickState.Going }.map { it.start } + plan.own.map { it.start }
    return starts.none { it >= start && it < end } && sessions.any { !it.cancelled && it.start > now && it.start < end }
}

private fun CongressDay.maybesLeft(sessions: List<Session>, plan: Plan, now: Instant): MaybesLeft? {
    val left = sessions.filter {
        !it.cancelled && it.start > now && it.start < end && plan.picks[it.id]?.state == PickState.Maybe
    }
    val first = left.minWithOrNull(compareBy({ it.start }, { it.id.value })) ?: return null
    return MaybesLeft(left.size, first.title, first.start)
}

private fun NextUp.toNextEvent(now: Instant, schedule: Schedule): NextEvent {
    val session = (item as? PlanItem.Picked)?.session
    return NextEvent(
        id = session?.id,
        title = item.title,
        speakers = session?.speakerNames(),
        start = item.start,
        room = schedule.rooms[item.roomId],
        locationText = session?.locationText,
        departure = departureAt(now),
        walk = walk,
        isWalkEstimate = isWalkEstimate,
        overlapping = overlapping.map { it.title },
        change = schedule.changes[session?.id],
    )
}

private val PlanItem.title: String
    get() = when (this) {
        is PlanItem.Picked -> session.title
        is PlanItem.Own -> title
    }

private fun Session.speakerNames(): String? = speakers.joinToString().ifEmpty { null }

/** Finds what the visitor can join, or why there is nothing. */
private class Search(
    private val schedule: Schedule,
    private val now: Instant,
    private val room: Room?,
    private val plan: Plan,
    private val walking: WalkingTimes,
    private val input: NowInput,
) {
    private val found = reachable()

    fun startingSoon(): NowList = NowList(
        rows = found.startingSoon.map(::row),
        emptyBecause = if (found.startingSoon.isEmpty()) whyNothingStarts() else null,
    )

    fun running(): NowList = NowList(
        rows = found.stillWorthJoining.map(::row),
        emptyBecause = when {
            found.stillWorthJoining.isNotEmpty() -> null
            reachable(kinds = emptySet()).stillWorthJoining.isNotEmpty() -> EmptyReason.Kinds
            withoutPlan().stillWorthJoining.isNotEmpty() -> EmptyReason.Plan
            else -> EmptyReason.NothingOn(next = null)
        },
    )

    private fun reachable(freeFor: Duration = input.freeTime.duration, kinds: Set<SessionKind> = input.kinds): ReachableSessions =
        reachable(schedule.sessions, now, room?.id, freeFor, plan, walking, kinds)

    /** Everything there would be with all the time in the world. */
    private fun withoutPlan(from: Room? = room): ReachableSessions {
        val open = schedule.sessions.filter { plan.picks[it.id]?.state != PickState.Going }
        return reachable(open, now, from?.id, Duration.INFINITE, plan.copy(own = emptyList()), walking)
    }

    private fun whyNothingStarts(): EmptyReason = when {
        reachable(kinds = emptySet()).startingSoon.isNotEmpty() -> EmptyReason.Kinds
        reachable(freeFor = Duration.INFINITE).startingSoon.isNotEmpty() -> EmptyReason.FreeTime
        reachable(Duration.INFINITE, kinds = emptySet()).startingSoon.isNotEmpty() -> EmptyReason.Kinds
        withoutPlan().startingSoon.isNotEmpty() -> EmptyReason.Plan
        withoutPlan(from = null).startingSoon.isNotEmpty() -> EmptyReason.TooFar
        else -> EmptyReason.NothingOn(schedule.sessions.filter { !it.cancelled && it.start > now }.minOfOrNull { it.start })
    }

    private fun row(found: ReachableSession): NowRow {
        val session = found.session
        return NowRow(
            id = session.id,
            title = session.title,
            speakers = session.speakerNames(),
            start = session.start,
            end = session.end,
            room = schedule.rooms[session.roomId],
            locationText = session.locationText,
            walk = found.walk,
            isWalkEstimate = found.isWalkEstimate,
            languages = session.languages,
            kind = session.kind,
            track = session.track,
            pick = plan.picks[session.id]?.state,
            recordingPlanned = session.recordingPlanned,
            change = schedule.changes[session.id],
        )
    }
}
