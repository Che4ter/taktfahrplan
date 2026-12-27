package app.taktfahrplan.core.model

/** What the plan has at the time of a session, each ordered by start. */
public data class PlanOverlaps(
    /** Going picks and own entries. */
    val certain: List<PlanItem>,
    /** Maybe picks, which are only in the way if the visitor goes there. */
    val possible: List<PlanItem>,
) {
    public companion object {
        public val None: PlanOverlaps = PlanOverlaps(emptyList(), emptyList())
    }
}

/**
 * What of this plan takes place while [session] does. Its picks count with the current times from [sessions], and one
 * that is cancelled or to be watched later takes no time. A cancelled [session] overlaps nothing.
 */
public fun Plan.overlapsWith(session: Session, sessions: List<Session>): PlanOverlaps {
    if (session.cancelled) return PlanOverlaps.None
    val picked = sessions.filter { it.id != session.id }.mapNotNull { other ->
        picks[other.id]?.let { PlanItem.Picked(other, it.state) }
    }
    val (possible, certain) = (picked + own)
        .filter { it.takesTime && it.start < session.end && session.start < it.end }
        .sortedWith(itemOrder)
        .partition { it is PlanItem.Picked && it.state == PickState.Maybe }
    return PlanOverlaps(certain, possible)
}
