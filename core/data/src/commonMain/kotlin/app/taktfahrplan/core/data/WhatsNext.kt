package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.WalkingTimes
import app.taktfahrplan.core.model.nextUp
import app.taktfahrplan.core.model.plannedAhead
import kotlin.math.floor
import kotlin.time.Duration.Companion.days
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

    private class Known(
        private val planState: PlanState,
        private val sessions: List<Session>,
        private val rooms: Map<RoomId, Room>,
        private val walks: MeasuredWalks,
    ) {
        fun from(position: Position?) = Outlook(
            plan = (planState as? PlanState.Readable)?.plan ?: Plan(emptyMap(), emptyList(), emptySet()),
            sessions = sessions,
            rooms = rooms,
            position = position,
            measuredWalks = walks,
            isPlanRead = planState is PlanState.Readable,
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
    measuredWalks: MeasuredWalks,
    /** `false` as long as nobody knows whether there is anything in the [plan]. */
    public val isPlanRead: Boolean = true,
) {
    /** Where the visitor is, or `null` if that is unknown or no room of the schedule. */
    public val room: Room? = position?.roomId?.let(rooms::get)

    /** The walking times among all [rooms], also those that were added after the times were measured. */
    public val walking: WalkingTimes = measuredWalks.among(rooms.values)

    /** Everything planned that is not over at [now], see [app.taktfahrplan.core.model.plannedAhead]. */
    public fun plannedAhead(now: Instant): List<NextUp> = plannedAhead(sessions, now, room?.id, plan, walking)
}

/** An [outlook] at the time [now], and what is next then. */
public class Moment(public val now: Instant, public val outlook: Outlook) {
    private val upcoming: NextUp? = nextUp(outlook.sessions, now, outlook.room?.id, outlook.plan, outlook.walking)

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
