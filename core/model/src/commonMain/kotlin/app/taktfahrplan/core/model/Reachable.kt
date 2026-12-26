package app.taktfahrplan.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val startingWithin = 90.minutes
private val allowedOverrun = 15.minutes
private val worthJoining = 20.minutes
private val unrecordedBonus = 10.minutes
private val maybeBonus = 40.minutes

/** A session and the way to it. */
public data class ReachableSession(
    val session: Session,
    /** Walking time, or `null` if unknown. */
    val walk: Duration?,
)

/** What the visitor can spontaneously attend. */
public data class ReachableSessions(
    val startingSoon: List<ReachableSession>,
    /** Running sessions of which enough is left. */
    val stillWorthJoining: List<ReachableSession>,
)

/**
 * The sessions the visitor can still make from [from], starting at [now].
 *
 * Cancelled sessions, Going picks and dismissed sessions that are not picked are left out.
 *
 * @param sessions the whole schedule, so that the current times and rooms of the Going picks are known
 * @param from where the visitor is, or `null` if unknown
 * @param freeFor how long the visitor has time; the next own entry or Going pick can shorten it for upcoming sessions
 * @param kinds the kinds to keep, or empty for all
 */
public fun reachable(
    sessions: List<Session>,
    now: Instant,
    from: RoomId?,
    freeFor: Duration,
    plan: Plan,
    walking: WalkingTimes,
    kinds: Set<SessionKind> = emptySet(),
): ReachableSessions {
    val candidates = sessions
        .filter { it.isOpenTo(plan) && (kinds.isEmpty() || it.kind in kinds) }
        .map { ReachableSession(it, walking.minutes(from, it.roomId)?.minutes) }
    val freeTime = FreeTime(sessions, now, freeFor, plan, walking)

    val startingSoon = candidates
        .filter { candidate ->
            val start = candidate.session.start
            val free = freeTime.after(candidate.session.roomId)
            start > now &&
                now + candidate.walkOrZero <= start &&
                start - now <= minOf(free, startingWithin) &&
                candidate.session.end <= now + free + allowedOverrun
        }
        .sortedWith(compareBy<ReachableSession> { it.score(now, plan) }.thenBy(sessionStartThenId) { it.session })
        .distinctBy { it.session.repeatKey }

    val stillWorthJoining = candidates
        .filter { candidate ->
            val session = candidate.session
            session.start <= now && session.end > now &&
                session.end - (now + candidate.walkOrZero) >= worthJoining
        }
        .sortedWith(
            compareBy<ReachableSession> { it.walkOrZero }
                .thenByDescending { it.session.start }
                .thenBy { it.session.id.value },
        )

    return ReachableSessions(startingSoon, stillWorthJoining)
}

private val sessionStartThenId: Comparator<Session> = compareBy({ it.start }, { it.id.value })

private val ReachableSession.walkOrZero: Duration
    get() = walk ?: Duration.ZERO

private fun Session.isOpenTo(plan: Plan): Boolean {
    if (cancelled) return false
    val state = plan.picks[id]?.state ?: return repeatKey !in plan.dismissed
    return state != PickState.Going
}

/** Lower is better. */
private fun ReachableSession.score(now: Instant, plan: Plan): Duration {
    var score = session.start - now + walkOrZero
    if (session.kind == SessionKind.MainStage && !session.recordingPlanned) score -= unrecordedBonus
    if (plan.picks[session.id]?.state == PickState.Maybe) score -= maybeBonus
    return score
}

/** How long the visitor is free before the next own entry or the way to the next Going pick. */
private class FreeTime(
    sessions: List<Session>,
    private val now: Instant,
    freeFor: Duration,
    plan: Plan,
    private val walking: WalkingTimes,
) {
    /** The end of the free time, not counting Going picks. */
    private val until: Instant =
        plan.own.map { it.start }.filter { it > now }.fold(now + freeFor, ::minOf)

    /** Start and room of the Going picks to come, with the current values of those the schedule still lists. */
    private val nextPicks: List<Pair<Instant, RoomId?>> = run {
        val going = plan.picks.values.filter { it.state == PickState.Going }
        val goingIds = going.mapTo(HashSet()) { it.id }
        val listed = sessions.filter { it.id in goingIds }.associateBy { it.id }
        going.mapNotNull { pick ->
            val session = listed[pick.id]
            when {
                session == null -> pick.start to null
                session.cancelled -> null
                else -> session.start to session.roomId
            }
        }.filter { (start, _) -> start > now }
    }

    /** The free time of a visitor who goes to [room] first. */
    fun after(room: RoomId?): Duration =
        nextPicks.fold(until) { earliest, (start, pickRoom) ->
            minOf(earliest, start - (walking.minutes(room, pickRoom) ?: 0).minutes)
        } - now
}
