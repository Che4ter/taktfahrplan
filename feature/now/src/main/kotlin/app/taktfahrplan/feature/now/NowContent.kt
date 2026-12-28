package app.taktfahrplan.feature.now

import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.data.Place
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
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
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.departureAt
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.reachable
import app.taktfahrplan.core.model.roomId
import app.taktfahrplan.core.model.speakerNames
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.stateOf
import app.taktfahrplan.core.model.streamOf
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.model.wayTo
import kotlin.time.Duration
import kotlin.time.Instant

/** What the visitor entered on this screen. */
internal data class NowInput(val freeTime: FreeTime = FreeTime.UntilNext, val kinds: Set<SessionKind> = emptySet())

/** Everything the screen shows at this [moment]. Goes through the whole schedule, so call it off the main thread. */
internal fun contentOf(
    moment: Moment,
    changes: Map<SessionId, UnseenChange>,
    recentRooms: List<RoomId>,
    colorMode: ColorMode,
    input: NowInput,
    media: Media = Media.Empty,
): NowUiState.Content {
    val outlook = moment.outlook
    // The clock of the phone shows full minutes too, and the numbers have to match it.
    val now = moment.now.startOfMinute()
    val today = congressDayOf(now)
    val maybes = today?.takeIf { moment.next == null }?.maybesLeft(outlook.sessions, outlook.plan, now)

    val next = moment.next?.toNextEvent(now, outlook.rooms, changes, media)
    // The card at the top already has the stream of the next event.
    val streams = liveStreamsOf(outlook, media, now).filter { it.id != next?.id }

    return NowUiState.Content(
        now = now,
        phase = when {
            today != null -> Phase.During
            now < CongressDay.Day1.start -> Phase.Before
            else -> Phase.After
        },
        next = next,
        later = moment.later?.let { LaterEvent(it.item.title, it.item.start) },
        maybes = maybes,
        dayToSort = today?.takeIf { moment.next == null && maybes == null && it.isToSort(outlook.sessions, outlook.plan, now) },
        spontaneous = today?.let {
            val search = Search(outlook, moment.place, changes, media, now, input)
            val startingSoon = search.startingSoon()
            // A maybe that is streamed has a card at the top.
            val cards = streams.mapTo(HashSet()) { it.id }
            val running = search.running().let { list -> list.copy(rows = list.rows.filter { it.id !in cards }) }
            val shown = cards + listOfNotNull(next?.id) + (startingSoon.rows + running.rows).map { it.id }
            Spontaneous(
                place = moment.place,
                rooms = RoomChoice(
                    recent = recentRooms.mapNotNull(outlook.rooms::get),
                    halls = outlook.rooms.values.byHall(),
                    streams = outlook.rooms.keys.mapNotNull { id -> media.streamOf(id, now)?.let { id to it } }.toMap(),
                ),
                freeTime = input.freeTime,
                kinds = input.kinds,
                startingSoon = startingSoon,
                running = running,
                live = search.live(except = shown),
            )
        },
        colorMode = colorMode,
        streams = streams,
    )
}

internal fun Instant.startOfMinute(): Instant = Instant.fromEpochSeconds(epochSeconds - epochSeconds.mod(60))

private fun Collection<Room>.byHall(): List<RoomsInHall> =
    sortedWith(compareBy<Room> { it.hall }.thenByDescending { it.isMainStage }.thenBy { it.name.lowercase() })
        .groupBy { it.hall }
        .map { (hall, rooms) -> RoomsInHall(hall, rooms) }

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

private fun NextUp.toNextEvent(
    now: Instant,
    rooms: Map<RoomId, Room>,
    changes: Map<SessionId, UnseenChange>,
    media: Media,
): NextEvent {
    val session = (item as? PlanItem.Picked)?.session
    return NextEvent(
        id = session?.id,
        title = item.title,
        speakers = session?.speakerNames(),
        start = item.start,
        room = rooms[item.roomId],
        locationText = session?.locationText,
        departure = departureAt(now),
        walk = walk,
        isWalkEstimate = isWalkEstimate,
        overlapping = overlapping.map { it.title },
        languages = session?.languages.orEmpty(),
        change = changes[session?.id],
        way = item.wayTo(rooms[item.roomId]),
        media = session?.let { media.stateOf(it, now) } ?: MediaState.None,
    )
}

/** Finds what the visitor can join, or why there is nothing. */
private class Search(
    private val outlook: Outlook,
    private val place: Place?,
    private val changes: Map<SessionId, UnseenChange>,
    private val media: Media,
    private val now: Instant,
    private val input: NowInput,
) {
    private val sessions = outlook.sessions
    private val room = place?.room
    private val plan = outlook.plan
    private val walking = outlook.walking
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

    /** What is on or about to start with a stream, without those that are on the screen already. */
    fun live(except: Set<SessionId>): List<NowRow> = sessions
        .filter { it.end > now && it.id !in except && (input.kinds.isEmpty() || it.kind in input.kinds) }
        .filter { plan.picks[it.id] != null || it.repeatKey !in plan.dismissed }
        .filter {
            val state = media.stateOf(it, now)
            state is MediaState.Live || state is MediaState.StreamFrom && state.url != null
        }
        .sortedWith(compareBy({ it.start }, { it.id.value }))
        // Nobody walks there for the stream.
        .map { row(ReachableSession(it, walk = null)) }

    private fun reachable(freeFor: Duration = input.freeTime.duration, kinds: Set<SessionKind> = input.kinds): ReachableSessions =
        reachable(sessions, now, room?.id, freeFor, plan, walking, kinds)

    /** Everything there would be with all the time in the world. */
    private fun withoutPlan(from: Room? = room): ReachableSessions {
        val open = sessions.filter { plan.picks[it.id]?.state != PickState.Going }
        return reachable(open, now, from?.id, Duration.INFINITE, plan.copy(own = emptyList()), walking)
    }

    private fun whyNothingStarts(): EmptyReason = when {
        reachable(kinds = emptySet()).startingSoon.isNotEmpty() -> EmptyReason.Kinds
        reachable(freeFor = Duration.INFINITE).startingSoon.isNotEmpty() -> EmptyReason.FreeTime
        reachable(Duration.INFINITE, kinds = emptySet()).startingSoon.isNotEmpty() -> EmptyReason.Kinds
        withoutPlan().startingSoon.isNotEmpty() -> EmptyReason.Plan
        withoutPlan(from = null).startingSoon.isNotEmpty() -> EmptyReason.TooFar
        else -> EmptyReason.NothingOn(sessions.filter { !it.cancelled && it.start > now }.minOfOrNull { it.start })
    }

    private fun row(found: ReachableSession): NowRow {
        val session = found.session
        return NowRow(
            id = session.id,
            title = session.title,
            speakers = session.speakerNames(),
            start = session.start,
            end = session.end,
            room = outlook.rooms[session.roomId],
            locationText = session.locationText,
            walk = found.walk,
            isWalkEstimate = found.isWalkEstimate || (found.walk != null && place?.isEstimate == true),
            languages = session.languages,
            kind = session.kind,
            track = session.track,
            pick = plan.picks[session.id]?.state,
            recordingPlanned = session.recordingPlanned,
            change = changes[session.id],
            way = session.wayTo(outlook.rooms[session.roomId]),
            media = media.stateOf(session, now),
        )
    }
}
