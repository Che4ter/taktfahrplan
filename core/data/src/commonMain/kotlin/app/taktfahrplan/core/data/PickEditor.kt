package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Changes the plan for one screen, one change after the other, and can take them back in reverse order.
 * It does not throw a [StorageException] but reports it as a [lastChange] that failed.
 *
 * Every change says whether it is stored and made a difference.
 */
public class PickEditor(private val repository: PlanRepository) {
    private val oneAtATime = Mutex()
    private val history = MutableStateFlow(History())
    private var attempts = 0

    /** The last change, until it is undone or forgotten. */
    public val lastChange: Flow<PickChange?> = history.map { it.last }.distinctUntilChanged()

    /** Whether there is a change that [undo] can take back. */
    public val canUndo: Flow<Boolean> = history.map { it.steps.isNotEmpty() }.distinctUntilChanged()

    /** Plans the session with this [id] as [state], or removes it from the plan if that is `null`. */
    public suspend fun set(id: SessionId, state: PickState?): Boolean = changePick(id) { state }

    /** Plans the session with this [id], or removes it from the plan whatever its state is. */
    public suspend fun toggle(id: SessionId): Boolean =
        changePick(id) { current -> PickState.Going.takeIf { current == null } }

    /** Plans the session with this [id] as [state], or removes it from the plan if it already is. */
    public suspend fun toggle(id: SessionId, state: PickState): Boolean =
        changePick(id) { current -> state.takeIf { it != current } }

    /** Removes the session with this [id] from the plan. */
    public suspend fun remove(id: SessionId): Boolean = changePick(id) { null }

    /** Turns down all sessions with this [repeatKey]. */
    public suspend fun dismiss(repeatKey: String): Boolean = edit(PlanEdit.Dismissed) { repository.dismiss(repeatKey) }

    /**
     * Turns down the session with this [id] and its repeats, which share [repeatKey]. It leaves the plan, but repeats
     * that are picked themselves stay in it.
     */
    public suspend fun turnDown(id: SessionId, repeatKey: String): Boolean = change(
        write = { plan ->
            // Both at once or nothing.
            val next = plan.copy(picks = plan.picks - id, dismissed = plan.dismissed + repeatKey)
            if (next != plan) repository.restore(PlanSnapshot(next))
            next != plan
        },
        report = { number, _ -> PickChange.Edited(number, PlanEdit.Dismissed) },
    )

    /** Applies [suggestion] as a whole. */
    public suspend fun apply(suggestion: PlanSuggestion): Boolean = edit(PlanEdit.Resolved) { repository.apply(suggestion) }

    /** Stores an own entry, see [PlanRepository.saveOwn]. */
    public suspend fun saveOwn(item: PlanItem.Own): Boolean = edit(PlanEdit.OwnSaved) { repository.saveOwn(item) }

    /** Deletes the own entry with this [id]. */
    public suspend fun deleteOwn(id: Long): Boolean = edit(PlanEdit.OwnDeleted) { repository.deleteOwn(id) }

    private suspend fun changePick(id: SessionId, next: (PickState?) -> PickState?): Boolean = change(
        write = { plan ->
            val current = plan.picks[id]?.state
            val state = next(current)
            if (state != current) repository.setPick(id, state)
            state != current
        },
        report = { number, plan -> PickChange.Saved(number, plan.picks[id]?.state) },
    )

    private suspend fun edit(edit: PlanEdit, write: suspend () -> Unit): Boolean =
        change(
            write = {
                write()
                true
            },
            report = { number, _ -> PickChange.Edited(number, edit) },
        )

    /** [write] says whether there was anything to write. If not, everything stays as it is. */
    private suspend fun change(
        write: suspend (before: Plan) -> Boolean,
        report: (number: Int, after: Plan) -> PickChange,
    ): Boolean = oneAtATime.withLock {
        val before = try {
            repository.snapshot().plan.also { if (!write(it)) return false }
        } catch (_: StorageException) {
            history.update { it.copy(last = PickChange.Failed(++attempts, canUndo = false)) }
            return false
        }
        val after = planOrNull()
        if (after == null) {
            // The change is stored, but without knowing the plan there is no way to undo it.
            history.update { it.copy(last = null) }
            return true
        }
        val difference = PlanDifference(before, after)
        if (difference.isEmpty) return false
        val change = report(++attempts, after)
        history.update { History(it.steps + Step(change, difference), last = change) }
        true
    }

    private suspend fun planOrNull(): Plan? = try {
        repository.snapshot().plan
    } catch (_: StorageException) {
        null
    }

    /**
     * Takes back the latest change that is neither undone nor forgotten, and says whether that worked. If it fails, it
     * can be tried again. What was changed elsewhere since then stays.
     */
    public suspend fun undo(): Boolean = oneAtATime.withLock {
        val step = history.value.steps.lastOrNull() ?: return false
        try {
            val current = repository.snapshot().plan
            val restored = step.difference.takenBackFrom(current)
            if (restored != current) repository.restore(PlanSnapshot(restored))
        } catch (_: StorageException) {
            history.update { it.copy(last = PickChange.Failed(++attempts, canUndo = true)) }
            return false
        }
        history.update { History(it.steps - step, last = null) }
        true
    }

    /**
     * Stops reporting [change]. If it was stored, this also gives up the chance to undo it. Only after [undo] has failed
     * its step stays, as long as [lastChange] offers to try again.
     */
    public fun forget(change: PickChange): Unit = history.update { history ->
        val toRetry = history.steps.lastOrNull().takeIf { (history.last as? PickChange.Failed)?.canUndo == true }
        History(history.steps.filter { it.change != change || it === toRetry }, history.last.takeIf { it != change })
    }

    private data class History(val steps: List<Step> = emptyList(), val last: PickChange? = null)

    private class Step(val change: PickChange, val difference: PlanDifference)
}

/** What one change made of a plan. */
private class PlanDifference(before: Plan, after: Plan) {
    private val picks: List<Changed<SessionId, PlannedSession>> =
        // A pick can also get newer data of its session, which is no decision of the visitor.
        changes(before.picks, after.picks).filter { it.before?.state != it.after?.state }
    private val own: List<Changed<Long, PlanItem.Own>> =
        changes(before.own.associateBy { it.id }, after.own.associateBy { it.id })
    private val dismissed: Set<String> = after.dismissed - before.dismissed

    val isEmpty: Boolean
        get() = picks.isEmpty() && own.isEmpty() && dismissed.isEmpty()

    /** [plan] without this change, except for what has got yet another value since. */
    fun takenBackFrom(plan: Plan): Plan = Plan(
        picks = plan.picks.without(picks) { current, after -> current?.state == after?.state },
        own = plan.own.associateBy { it.id }.without(own) { current, after -> current == after }
            .values.sortedWith(compareBy({ it.start }, { it.id })),
        dismissed = plan.dismissed - dismissed,
    )
}

/** A value that was added, replaced or, if [after] is `null`, removed. */
private class Changed<K, V>(val key: K, val before: V?, val after: V?)

private fun <K, V> changes(before: Map<K, V>, after: Map<K, V>): List<Changed<K, V>> =
    (before.keys + after.keys).filter { before[it] != after[it] }.map { Changed(it, before[it], after[it]) }

private fun <K, V : Any> Map<K, V>.without(changes: List<Changed<K, V>>, isSame: (V?, V?) -> Boolean): Map<K, V> {
    val result = toMutableMap()
    changes.filter { isSame(this[it.key], it.after) }.forEach { change ->
        if (change.before == null) result -= change.key else result[change.key] = change.before
    }
    return result
}
