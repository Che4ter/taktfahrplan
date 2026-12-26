package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Changes the picks of one screen, one after the other, and can take back the last change. */
public class PickEditor(private val repository: PlanRepository) {
    private val oneAtATime = Mutex()
    private val last = MutableStateFlow<Undoable?>(null)
    private var changes = 0

    /**
     * The last change, until it is undone or forgotten, or until the plan changes in any other way.
     * Undoing brings back the whole plan, so it would take that other change back too.
     */
    public val lastChange: Flow<PickChange?> =
        combine(last, repository.plan) { last, plan -> last?.change?.takeIf { last.after == plan } }.distinctUntilChanged()

    /** Plans the session with this [id] as [state], or removes it from the plan if it already is. */
    public suspend fun toggle(id: SessionId, state: PickState): Unit =
        change(id) { current -> state.takeIf { it != current } }

    /** Removes the session with this [id] from the plan. */
    public suspend fun remove(id: SessionId): Unit = change(id) { null }

    private suspend fun change(id: SessionId, next: (PickState?) -> PickState?) = oneAtATime.withLock {
        val before = repository.snapshot()
        val current = before.plan.picks[id]?.state
        repository.setPick(id, next(current))
        val after = repository.plan.first()
        val new = after.picks[id]?.state
        if (new != current) last.value = Undoable(PickChange(++changes, new), before, after)
    }

    /** Takes back [lastChange]. */
    public suspend fun undo(): Unit = oneAtATime.withLock {
        val undoable = last.value ?: return
        if (repository.plan.first() == undoable.after) repository.restore(undoable.before)
        last.value = null
    }

    /** Gives up the chance to undo [change]. */
    public fun forget(change: PickChange) {
        last.update { undoable -> undoable?.takeIf { it.change != change } }
    }

    private class Undoable(val change: PickChange, val before: PlanSnapshot, val after: Plan)
}
