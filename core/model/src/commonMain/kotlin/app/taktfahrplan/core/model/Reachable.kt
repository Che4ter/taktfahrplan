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
    /** Whether [walk] is an estimate, see [WalkingTime.isEstimate]. */
    val isWalkEstimate: Boolean = false,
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
 * Cancelled sessions, Going picks and dismissed sessions that are not picked are left out. Those with a known way come
 * first and those without a place last.
 *
 * @param sessions the whole schedule: the current times and rooms of the Going picks are read from it, and a pick it no
 * longer lists does not limit
 * @param from where the visitor is, or `null` if unknown
 * @param freeFor how long the visitor has time; upcoming sessions may overrun it a little, but never the time to leave
 * for the next own entry or Going pick, which limits running sessions too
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
        .map { session ->
            val walk = walking.between(from, session.roomId)
            ReachableSession(session, walk?.minutes?.minutes, isWalkEstimate = walk?.isEstimate == true)
        }
    val commitments = Commitments(sessions, now, plan, walking)

    val startingSoon = candidates
        .filter { candidate ->
            val start = candidate.session.start
            val leaveAt = commitments.leaveAt(candidate.session.roomId)
            start > now &&
                now + candidate.walkOrZero <= start &&
                start - now <= minOf(freeFor, startingWithin) &&
                candidate.session.end <= minOf(now + freeFor + allowedOverrun, leaveAt)
        }
        .sortedWith(compareBy<ReachableSession>({ it.wayRank }, { it.score(now, plan) }).thenBy(sessionStartThenId) { it.session })
        .distinctBy { it.session.repeatKey }

    val stillWorthJoining = candidates
        .filter { candidate ->
            val session = candidate.session
            val until = minOf(session.end, commitments.leaveAt(session.roomId))
            session.start <= now && until - (now + candidate.walkOrZero) >= worthJoining
        }
        .sortedWith(
            compareBy<ReachableSession>({ it.wayRank }, { it.walkOrZero })
                .thenByDescending { it.session.start }
                .thenBy { it.session.id.value },
        )
        .distinctBy { it.session.repeatKey }

    return ReachableSessions(startingSoon, stillWorthJoining)
}

private val sessionStartThenId: Comparator<Session> = compareBy({ it.start }, { it.id.value })

private val ReachableSession.walkOrZero: Duration
    get() = walk ?: Duration.ZERO

/** A known way comes before an unknown one, and what has no place at all comes last. */
private val ReachableSession.wayRank: Int
    get() = when {
        walk != null -> 0
        session.hasPlace -> 1
        else -> 2
    }

private fun Session.isOpenTo(plan: Plan): Boolean {
    if (cancelled) return false
    val state = plan.picks[id]?.state ?: return repeatKey !in plan.dismissed
    return state != PickState.Going
}

/** Lower is better, among sessions of the same [wayRank]. */
private fun ReachableSession.score(now: Instant, plan: Plan): Duration {
    var score = session.start - now + walkOrZero
    if (session.canOnlyBeSeenLive) score -= unrecordedBonus
    if (plan.picks[session.id]?.state == PickState.Maybe) score -= maybeBonus
    return score
}

/** The own entries and Going picks to come, which the visitor has to leave for. */
private class Commitments(
    sessions: List<Session>,
    now: Instant,
    plan: Plan,
    private val walking: WalkingTimes,
) {
    private val nextOwnStart: Instant =
        plan.own.map { it.start }.filter { it > now }.minOrNull() ?: Instant.DISTANT_FUTURE

    private val nextPicks: List<Session> =
        sessions.filter { !it.cancelled && it.start > now && plan.picks[it.id]?.state == PickState.Going }

    /** When a visitor in [room] has to leave for the next commitment, far in the future without one. */
    fun leaveAt(room: RoomId?): Instant =
        nextPicks.fold(nextOwnStart) { earliest, pick ->
            minOf(earliest, pick.start - (walking.minutes(room, pick.roomId) ?: 0).minutes)
        }
}
