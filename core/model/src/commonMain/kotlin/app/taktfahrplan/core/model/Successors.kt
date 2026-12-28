package app.taktfahrplan.core.model

/**
 * Which of the sessions that are [left] took the place of which of those that are [gone], because the host deleted a
 * session and entered it again, or had it twice. The schedule itself does not connect the two.
 *
 * They have the same title, apart from case and the spaces around it, and the same start. If that fits more than one that
 * is left, nobody knows which one is meant, and none is in the result.
 */
public fun successorsOf(gone: List<Session>, left: List<Session>): Map<SessionId, SessionId> {
    if (gone.isEmpty()) return emptyMap()
    val candidates = left.groupBy { it.titleAndStart }
    return gone.mapNotNull { old -> candidates[old.titleAndStart]?.singleOrNull()?.let { old.id to it.id } }.toMap()
}

private val Session.titleAndStart
    get() = title.trim().lowercase() to start

/** These picks once those with [successors] belong to them. Of several for one session, the firmest state stays, and that one was watched. */
public fun Map<SessionId, PlannedSession>.movedTo(successors: Map<SessionId, SessionId>): Map<SessionId, PlannedSession> {
    val moving = successors.filterKeys { it in this }
    val moved = moving.entries.groupBy({ it.value }, { getValue(it.key) }).mapValues { (new, picks) ->
        val firmest = picks.minBy { it.state }
        val twin = this[new] ?: firmest
        twin.copy(
            id = new,
            state = minOf(twin.state, firmest.state),
            previousId = firmest.id,
            isWatched = twin.isWatched || picks.any { it.isWatched },
        )
    }
    return this - moving.keys + moved
}
