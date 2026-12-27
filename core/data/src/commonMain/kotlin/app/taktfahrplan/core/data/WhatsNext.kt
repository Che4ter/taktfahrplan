package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.WalkingTimes
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.nextUp
import app.taktfahrplan.core.model.plannedAhead
import kotlin.math.floor
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * The one answer to what the visitor has to leave for next, for every screen and every notification.
 *
 * It can be collected on the main thread. [dispatcher] is where everything is worked out, and where [measuredWalks] reads
 * its file.
 */
public class WhatsNext(
    planRepository: PlanRepository,
    scheduleRepository: ScheduleRepository,
    positionRepository: PositionRepository,
    clock: ScreenClock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val measuredWalks: () -> MeasuredWalks,
) {
    private val known: Flow<Known> = combine(
        planRepository.planState,
        scheduleRepository.sessions,
        scheduleRepository.rooms,
        flow { emit(measuredWalks()) },
        with(positionRepository) { combine(lastSetAt, lastMeasuredAt, walkingSpeed, ::Traces) },
        ::Known,
    )

    /** What the next item follows from, whenever that changes. For those who look at it at a time of their own. */
    public val outlook: Flow<Outlook> = combine(known, positionRepository.position) { known, position -> known.from(position) }
        .flowOn(dispatcher)

    /** The [outlook] with what is next, also at the start of every minute and when the app becomes visible. */
    @OptIn(ExperimentalCoroutinesApi::class) // reason: the stable operators do not replace a flow by the next one
    public val moments: Flow<Moment> = combine(
        known,
        // The position is read again for every minute, so that one that has expired does not appear with the new time.
        clock.everyMinute().flatMapLatest { now -> positionRepository.position.map { now to it } },
        ::Pair,
    )
        // While one moment is worked out, only the latest one waits.
        .conflate()
        .map { (known, timed) -> Moment(now = timed.first, known.from(timed.second)) }
        .flowOn(dispatcher)

    /** What there is to know about the visitor besides the position. */
    private class Traces(val setAt: Instant?, val measuredAt: Instant?, val walkingSpeed: Double?)

    private class Known(
        private val planState: PlanState,
        private val sessions: List<Session>,
        private val rooms: Map<RoomId, Room>,
        private val walks: MeasuredWalks,
        private val traces: Traces,
    ) {
        fun from(position: Position?) = Outlook(
            plan = (planState as? PlanState.Readable)?.plan ?: Plan(emptyMap(), emptyList(), emptySet()),
            sessions = sessions,
            rooms = rooms,
            position = position,
            positionSetAt = traces.setAt,
            measuredWalks = walks,
            isPlanRead = planState is PlanState.Readable,
            positionMeasuredAt = traces.measuredAt,
            walkingSpeed = traces.walkingSpeed,
        )
    }
}

/** The plan, the schedule and where the visitor is, as they belong together. */
public class Outlook(
    /** Empty as long as it could not be read, see [isPlanRead]. */
    public val plan: Plan,
    /** The whole schedule, see [ScheduleRepository.sessions]. */
    public val sessions: List<Session>,
    public val rooms: Map<RoomId, Room>,
    /** The one that still counts, if there is any. */
    public val position: Position?,
    /** When the visitor chose a room, also one that no longer counts. */
    private val positionSetAt: Instant?,
    measuredWalks: MeasuredWalks,
    /** `false` as long as nobody knows whether there is anything in the [plan]. */
    public val isPlanRead: Boolean = true,
    /** From when the last position of Congress Navi is, also of one that no longer counts. */
    private val positionMeasuredAt: Instant? = null,
    /** How fast the visitor walks in metres per second, or `null` if nobody knows. */
    walkingSpeed: Double? = null,
) {
    /** The walking times among all [rooms] at the pace of the visitor, also those that were added after the times were measured. */
    public val walking: WalkingTimes = measuredWalks.among(rooms.values, walkingSpeed)

    /** The Going picks in a known room, in the order in which the visitor goes there. */
    private val visits: List<Session> by lazy {
        sessions
            .filter { !it.cancelled && it.roomId in rooms && plan.picks[it.id]?.state == PickState.Going }
            .sortedWith(compareBy({ it.start }, { it.end }, { it.id.value }))
    }

    /** Everything planned that is not over at [now], see [app.taktfahrplan.core.model.plannedAhead]. */
    public fun plannedAhead(now: Instant): List<NextUp> =
        plannedAhead(sessions, now, placeAt(now)?.room?.id, plan, walking).map { it.seenAt(now) }

    /**
     * Where the visitor is at [now], or `null` if that is unknown or no room of the schedule.
     *
     * A position from Congress Navi counts first. A session of the plan that has begun since the visitor chose a room says
     * more than that room does. Like the room it counts only for some time after it, and only on the same day of the congress.
     */
    public fun placeAt(now: Instant): Place? = placeFrom(visitAt(now))

    /** The room that the visitor chose, as long as nothing says more about where they are at [now]. */
    public fun chosenRoomAt(now: Instant): Room? =
        position?.takeIf { it.source == PositionSource.Manual && visitAt(now) == null }?.let { rooms[it.roomId] }

    /** When the visitor goes to the first session in a known room that begins after [now], if there is any. */
    public fun nextPlaceAfter(now: Instant): Instant? = visits.firstOrNull { it.start > now }?.start

    internal fun nextUp(now: Instant): NextUp? =
        nextUp(sessions, now, placeAt(now)?.room?.id, plan, walking)?.seenAt(now)

    /**
     * Everything known at [now] about where the visitor was, and until when it says where they are: the room they chose,
     * the last position of Congress Navi and the last session of the plan, whether or not they still count. What is from
     * the future is left out, because then nobody knows how old it is.
     */
    public fun staysAt(now: Instant): List<Stay> = listOfNotNull(
        positionSetAt?.takeIf { it <= now }?.let { Stay(it, it + positionCountsFor) },
        positionMeasuredAt?.takeIf { it <= now }?.let { Stay(it, it + naviPositionCountsFor) },
        lastVisitAt(now)?.let { Stay(it.start, it.end + positionCountsFor) },
    )

    private fun lastVisitAt(now: Instant, before: Session? = null): Session? = visits
        .lastOrNull { it.start <= now && it != before }
        ?.takeIf { positionSetAt == null || it.start > positionSetAt }

    /** `null` while Congress Navi says where the visitor is, because then the plan need not. */
    private fun visitAt(now: Instant, before: Session? = null): Session? = lastVisitAt(now, before)
        ?.takeIf { position?.source != PositionSource.Navi }
        ?.takeIf { now - it.end < positionCountsFor && congressDayOf(it.start) == congressDayOf(now) }

    private fun placeFrom(visit: Session?): Place? = if (visit != null) {
        Place(rooms.getValue(checkNotNull(visit.roomId)), isEstimate = true)
    } else {
        position?.let { rooms[it.roomId] }?.let { Place(it, position.isEstimate) }
    }

    private fun NextUp.seenAt(now: Instant): NextUp {
        val visit = visitAt(now) ?: return copy(isWalkEstimate = isWalkEstimate || walk != null && placeAt(now)?.isEstimate == true)
        if ((item as? PlanItem.Picked)?.session != visit) return copy(isWalkEstimate = walk != null)
        // Those who are late for it are still on the way from where they were before.
        val from = placeFrom(visitAt(now, before = visit))
        val way = walking.between(from?.room?.id, visit.roomId)
        return copy(walk = way?.minutes?.minutes, isWalkEstimate = way != null && (way.isEstimate || from?.isEstimate == true))
    }
}

/** That the visitor was somewhere, for sure or by plan. */
public data class Stay(
    val start: Instant,
    /** From when on nobody knows any more whether they are still there. Another day of the congress ends it too. */
    val countsUntil: Instant,
)

/** Where the visitor is. */
public data class Place(
    val room: Room,
    /**
     * Whether nobody knows for sure, because it only follows from the plan or the position is not precise enough. Then
     * every way from here is an estimate too.
     */
    val isEstimate: Boolean,
)

/** An [outlook] at the time [now], and what is next then. */
public class Moment(public val now: Instant, public val outlook: Outlook) {
    /** Where the visitor is, see [Outlook.placeAt]. */
    public val place: Place? = outlook.placeAt(now)

    private val upcoming: NextUp? = outlook.nextUp(now)

    // Early in the morning it can be time to leave for the next day while this one is not over yet.
    private val isForToday: Boolean = upcoming != null && upcoming.leaveAt < endOfDay(now)

    /** The planned item to leave for next, or `null` if there is none left today. */
    public val next: NextUp? = upcoming.takeIf { isForToday }

    /** The first planned item of another day, if nothing is left today. */
    public val later: NextUp? = upcoming.takeIf { !isForToday }
}

/** Days start at the same time as those of the congress, also around it. */
private fun endOfDay(now: Instant): Instant =
    CongressDay.Day1.start + (floor((now - CongressDay.Day1.start) / 1.days) + 1).days
