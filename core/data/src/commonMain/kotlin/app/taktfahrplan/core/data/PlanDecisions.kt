package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId

/** A [Plan] without the copied session data, which an update of the schedule can change at any time. */
public data class PlanDecisions(
    val picks: Map<SessionId, PickState>,
    val own: List<PlanItem.Own>,
    /** Repeat keys of the sessions the visitor turned down. */
    val dismissed: Set<String>,
    /** The [picks] that the visitor has seen. */
    val watched: Set<SessionId> = emptySet(),
) {
    /** With the session with this [id] as [state], or without it if that is `null`. */
    public fun withPick(id: SessionId, state: PickState?): PlanDecisions =
        if (state == null) copy(picks = picks - id, watched = watched - id) else copy(picks = picks + (id to state))

    /** With the session with this [id] as seen or not. Without an effect if it is not picked. */
    public fun withWatched(id: SessionId, isWatched: Boolean): PlanDecisions = when {
        id !in picks -> this
        isWatched -> copy(watched = watched + id)
        else -> copy(watched = watched - id)
    }

    /** With [session] as [state]. If the visitor had turned it down, it and its repeats are shown again. */
    public fun withPick(session: Session, state: PickState): PlanDecisions =
        withPick(session.id, state).withoutDismissed(session.repeatKey)

    /**
     * With those [sessions] as [state] that are not picked yet, like [withPick]. Where no recording is planned there is
     * nothing to watch later, so that becomes a [PickState.Maybe].
     */
    public fun withNewPicks(sessions: Collection<Session>, state: PickState): PlanDecisions =
        sessions.filter { it.id !in picks }.fold(this) { plan, session ->
            plan.withPick(session, if (state == PickState.WatchLater && !session.recordingPlanned) PickState.Maybe else state)
        }

    /** Without all sessions with this [repeatKey], except for the ones already picked. */
    public fun withDismissed(repeatKey: String): PlanDecisions = copy(dismissed = dismissed + repeatKey)

    /** With all sessions with this [repeatKey] again. */
    public fun withoutDismissed(repeatKey: String): PlanDecisions = copy(dismissed = dismissed - repeatKey)

    /** With [item] in place of the entry with its ID, or as a new one if its ID is 0. */
    public fun withOwn(item: PlanItem.Own): PlanDecisions = copy(own = own.filter { it.id != item.id } + item)

    /** Without the own entry with this [id]. */
    public fun withoutOwn(id: Long): PlanDecisions = copy(own = own.filter { it.id != id })
}

/** What the visitor decided in this plan. */
public fun Plan.decisions(): PlanDecisions = PlanDecisions(
    picks = picks.mapValues { it.value.state },
    own = own,
    dismissed = dismissed,
    watched = picks.values.filter { it.isWatched }.mapTo(HashSet()) { it.id },
)

/** The plan right [before] and right [after] one change, with nothing in between. */
public data class PlanChange(val before: Plan, val after: Plan) {
    /** Whether all decisions are still the same. */
    val isEmpty: Boolean
        get() = before.decisions() == after.decisions()

    /** [current] without this change, except for what has got yet another value since. */
    public fun undoneIn(current: PlanDecisions): PlanDecisions {
        val old = before.decisions()
        val new = after.decisions()
        val picks = current.picks.takingBack(old.picks, new.picks)
        val watched = current.watched - (new.watched - old.watched) + (old.watched - new.watched)
        return PlanDecisions(
            picks = picks,
            own = current.own.byId().takingBack(old.own.byId(), new.own.byId()).values.toList(),
            dismissed = current.dismissed - (new.dismissed - old.dismissed) + (old.dismissed - new.dismissed),
            watched = watched intersect picks.keys,
        )
    }

    private fun List<PlanItem.Own>.byId() = associateBy { it.id }
}

/** With the value from [old] for every key that changed from [old] to [new] and still has the new value. */
private fun <K, V : Any> Map<K, V>.takingBack(old: Map<K, V>, new: Map<K, V>): Map<K, V> {
    val result = toMutableMap()
    for (key in old.keys + new.keys) {
        val before = old[key]
        if (before == new[key] || this[key] != new[key]) continue
        if (before == null) result -= key else result[key] = before
    }
    return result
}
