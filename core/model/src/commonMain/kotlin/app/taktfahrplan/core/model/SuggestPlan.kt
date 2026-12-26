package app.taktfahrplan.core.model

import kotlin.time.Instant

private const val WEIGHT_GOING = 10
private const val WEIGHT_MAYBE = 4
private const val WEIGHT_NOT_RECORDED = 5
private const val WEIGHT_LATER_REPEAT = -3

/**
 * Proposes which sessions of the overlapping items in [conflict] to keep, so that none of them overlap.
 *
 * Own entries always stay, and what overlaps one goes. Of the other sessions the set with the highest weight is kept:
 * firm picks, sessions without a recording and sessions without a later repeat weigh more. On equal weight the set with
 * more sessions wins, then the one that starts earlier. What goes is to be watched later if a recording is planned,
 * otherwise it is dropped.
 *
 * Own entries have no session ID and so are not part of the result. Neither are cancelled sessions and those already
 * marked to be watched later, as they take no time.
 */
public fun suggest(conflict: List<PlanItem>, hasLaterRepeat: (Session) -> Boolean): PlanSuggestion {
    val blocking = conflict.filter { it.takesTime }
    val own = blocking.filterIsInstance<PlanItem.Own>()
    val picks = blocking.filterIsInstance<PlanItem.Picked>().sortedWith(compareBy(sessionOrder) { it.session })

    // A fixed rule instead of a very high weight, because enough sessions could outweigh any number.
    val possible = picks.filter { pick -> own.none { it.start < pick.end && pick.start < it.end } }
    val keep = bestSelection(possible) { it.weight(hasLaterRepeat) }

    val (recorded, unrecorded) = picks.map { it.session }.filter { it.id !in keep }.partition { it.recordingPlanned }
    return PlanSuggestion(
        keep = keep,
        watchLater = recorded.map { it.id }.toSet(),
        drop = unrecorded.map { it.id }.toSet(),
    )
}

private fun PlanItem.Picked.weight(hasLaterRepeat: (Session) -> Boolean): Int {
    val base = if (state == PickState.Going) WEIGHT_GOING else WEIGHT_MAYBE
    val recording = if (session.recordingPlanned) 0 else WEIGHT_NOT_RECORDED
    val repeat = if (hasLaterRepeat(session)) WEIGHT_LATER_REPEAT else 0
    return base + recording + repeat
}

/** Weighted interval scheduling over [picks], which are sorted by start. */
private fun bestSelection(picks: List<PlanItem.Picked>, weightOf: (PlanItem.Picked) -> Int): Set<SessionId> {
    // best[i] is the best selection among the picks from i on.
    val best = arrayOfNulls<Selection>(picks.size + 1)
    for (index in picks.indices.reversed()) {
        val pick = picks[index]
        val next = (index + 1..picks.lastIndex).firstOrNull { picks[it].start >= pick.end } ?: picks.size
        val rest = best[next]
        val with = Selection(
            id = pick.session.id,
            start = pick.start,
            weight = weightOf(pick) + (rest?.weight ?: 0),
            count = 1 + (rest?.count ?: 0),
            rest = rest,
        )
        val without = best[index + 1]
        best[index] = if (without == null || with >= without) with else without
    }
    return generateSequence(best.first()) { it.rest }.map { it.id }.toSet()
}

/** Sessions that do not overlap, as a linked list in order of start. The better selection is the greater one. */
private class Selection(
    val id: SessionId,
    val start: Instant,
    /** Weight of this session and the [rest]. */
    val weight: Int,
    /** Number of sessions including the [rest]. */
    val count: Int,
    val rest: Selection?,
) : Comparable<Selection> {
    override fun compareTo(other: Selection): Int {
        val byWeight = compareValuesBy(this, other, { it.weight }, { it.count })
        if (byWeight != 0) return byWeight
        // Both have the same number of sessions here.
        return starts().zip(other.starts())
            .map { (own, others) -> others.compareTo(own) }
            .firstOrNull { it != 0 } ?: 0
    }

    private fun starts(): Sequence<Instant> = generateSequence(this) { it.rest }.map { it.start }
}
