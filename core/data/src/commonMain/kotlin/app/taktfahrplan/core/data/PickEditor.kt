package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Changes the picks of one screen, one after the other, and can take back the last change.
 * It does not throw a [StorageException] but reports it as a [lastChange] that failed.
 */
public class PickEditor(private val repository: PlanRepository) {
    private val oneAtATime = Mutex()
    private val last = MutableStateFlow<Attempt?>(null)
    private var attempts = 0

    /**
     * The last change, until it is undone or forgotten, or until the plan changes in any other way.
     * Undoing brings back the whole plan, so it would take that other change back too.
     */
    public val lastChange: Flow<PickChange?> = combine(last, repository.plan) { last, plan ->
        last?.change?.takeIf { last.undo == null || last.undo.after == plan }
    }.distinctUntilChanged()

    /** Plans the session with this [id] as [state], or removes it from the plan if that is `null`. */
    public suspend fun set(id: SessionId, state: PickState?): Unit = change(id) { state }

    /** Plans the session with this [id], or removes it from the plan whatever its state is. */
    public suspend fun toggle(id: SessionId): Unit =
        change(id) { current -> PickState.Going.takeIf { current == null } }

    /** Plans the session with this [id] as [state], or removes it from the plan if it already is. */
    public suspend fun toggle(id: SessionId, state: PickState): Unit =
        change(id) { current -> state.takeIf { it != current } }

    /** Removes the session with this [id] from the plan. */
    public suspend fun remove(id: SessionId): Unit = change(id) { null }

    private suspend fun change(id: SessionId, next: (PickState?) -> PickState?): Unit = oneAtATime.withLock {
        val before = try {
            repository.snapshot().also {
                val current = it.plan.picks[id]?.state
                val state = next(current)
                // Nothing to write, and the last change can still be undone.
                if (state == current) return
                repository.setPick(id, state)
            }
        } catch (_: StorageException) {
            last.value = Attempt(PickChange.Failed(++attempts, canUndo = false), undo = null)
            return
        }
        val after = planOrNull()
        val state = after?.picks[id]?.state
        last.value = when {
            // The change is stored, but without knowing the plan there is no safe way to undo it.
            after == null -> null
            state == before.plan.picks[id]?.state -> last.value
            else -> Attempt(PickChange.Saved(++attempts, state), Undo(before, after))
        }
    }

    private suspend fun planOrNull(): Plan? = try {
        repository.snapshot().plan
    } catch (_: StorageException) {
        null
    }

    /** Takes back [lastChange]. If that fails, it can be tried again. */
    public suspend fun undo(): Unit = oneAtATime.withLock {
        val undo = last.value?.undo ?: return
        last.value = try {
            if (repository.snapshot().plan == undo.after) repository.restore(undo.before)
            null
        } catch (_: StorageException) {
            Attempt(PickChange.Failed(++attempts, canUndo = true), undo)
        }
    }

    /** Gives up the chance to undo [change]. */
    public fun forget(change: PickChange) {
        last.update { attempt -> attempt?.takeIf { it.change != change } }
    }

    private class Attempt(val change: PickChange, val undo: Undo?)

    private class Undo(val before: PlanSnapshot, val after: Plan)
}
