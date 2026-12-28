package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Changes the plan for one screen, one change after the other, and can take them back in reverse order.
 * It does not throw a [StorageException] but reports it as a [lastChange] that failed.
 *
 * Every change says whether it is stored and made a difference. Once called it also finishes if the caller is cancelled, so
 * that closing the screen does not lose what the visitor just did.
 */
public class PickEditor(private val repository: PlanRepository) {
    private val oneAtATime = Mutex()
    private val history = MutableStateFlow(History())
    private var attempts = 0

    /** The last change, until it is undone or forgotten. */
    public val lastChange: Flow<PickChange?> = history.map { it.last }.distinctUntilChanged()

    /** Whether there is a change that [undo] can take back. */
    public val canUndo: Flow<Boolean> = history.map { it.steps.isNotEmpty() }.distinctUntilChanged()

    /**
     * Plans [session] as [state], or removes it from the plan if that is `null`. If the visitor had turned it down, a
     * [state] also brings back its repeats.
     */
    public suspend fun set(session: Session, state: PickState?): Boolean = changePick(session.id) {
        if (state == null) it.withPick(session.id, null) else it.withPick(session, state)
    }

    /** Plans [session] as [state] like [set], or removes it from the plan if it already is. */
    public suspend fun toggle(session: Session, state: PickState): Boolean = changePick(session.id) {
        if (it.picks[session.id] == state) it.withPick(session.id, null) else it.withPick(session, state)
    }

    /** Removes the session with this [id] from the plan. */
    public suspend fun remove(id: SessionId): Boolean = changePick(id) { it.withPick(id, null) }

    /** Marks the planned session with this [id] as watched, or takes the mark off. */
    public suspend fun setWatched(id: SessionId, isWatched: Boolean): Boolean =
        edit(if (isWatched) PlanEdit.Watched else PlanEdit.NotWatched) { it.withWatched(id, isWatched) }

    /** Turns down all sessions with this [repeatKey]. The ones already picked stay in the plan. */
    public suspend fun dismiss(repeatKey: String): Boolean = edit(PlanEdit.Dismissed) { it.withDismissed(repeatKey) }

    /** Turns down [session] and its repeats. It leaves the plan, but repeats that are picked themselves stay in it. */
    public suspend fun turnDown(session: Session): Boolean =
        edit(PlanEdit.Dismissed) { it.withPick(session.id, null).withDismissed(session.repeatKey) }

    /** Shows [session] and its repeats again after they were turned down. */
    public suspend fun showAgain(session: Session): Boolean =
        edit(PlanEdit.ShownAgain) { it.withoutDismissed(session.repeatKey) }

    /** Stores an own entry. One with the ID 0 is new, otherwise it replaces the entry with its ID. */
    public suspend fun saveOwn(item: PlanItem.Own): Boolean = edit(PlanEdit.OwnSaved) { it.withOwn(item) }

    /** Deletes the own entry with this [id]. */
    public suspend fun deleteOwn(id: Long): Boolean = edit(PlanEdit.OwnDeleted) { it.withoutOwn(id) }

    private suspend fun changePick(id: SessionId, next: (PlanDecisions) -> PlanDecisions): Boolean = change(
        next = next,
        report = { number, after -> PickChange.Saved(number, after.picks[id]?.state) },
    )

    private suspend fun edit(edit: PlanEdit, next: (PlanDecisions) -> PlanDecisions): Boolean =
        change(next, report = { number, _ -> PickChange.Edited(number, edit) })

    private suspend fun change(
        next: (PlanDecisions) -> PlanDecisions,
        report: (number: Int, after: Plan) -> PickChange,
    ): Boolean = inOrder {
        val stored = try {
            repository.change(next = next)
        } catch (_: StorageException) {
            history.update { it.copy(last = PickChange.Failed(++attempts, canUndo = false)) }
            return@inOrder false
        }
        if (stored.isEmpty) return@inOrder false
        val change = report(++attempts, stored.after)
        history.update { History(it.steps + Step(change, stored), last = change) }
        true
    }

    /**
     * Stores something else than the plan with [store]. If that throws a [StorageException], it is reported like a change
     * of the plan that failed.
     */
    public suspend fun attempt(store: suspend () -> Unit) {
        try {
            store()
        } catch (_: StorageException) {
            oneAtATime.withLock { history.update { it.copy(last = PickChange.Failed(++attempts, canUndo = false)) } }
        }
    }

    /**
     * Takes back the latest change that is neither undone nor forgotten, and says whether that worked. If it fails, it
     * can be tried again. What was changed elsewhere since then stays.
     */
    public suspend fun undo(): Boolean = inOrder {
        val step = history.value.steps.lastOrNull() ?: return@inOrder false
        try {
            repository.undo(step.stored)
        } catch (_: StorageException) {
            history.update { it.copy(last = PickChange.Failed(++attempts, canUndo = true)) }
            return@inOrder false
        }
        history.update { History(it.steps - step, last = null) }
        true
    }

    private suspend fun inOrder(change: suspend () -> Boolean): Boolean =
        withContext(NonCancellable) { oneAtATime.withLock { change() } }

    /**
     * Stops reporting [change]. If it was stored, this also gives up the chance to undo it. Only after [undo] has failed
     * its step stays, as long as [lastChange] offers to try again.
     */
    public fun forget(change: PickChange): Unit = history.update { history ->
        val toRetry = history.steps.lastOrNull().takeIf { (history.last as? PickChange.Failed)?.canUndo == true }
        History(history.steps.filter { it.change != change || it === toRetry }, history.last.takeIf { it != change })
    }

    private data class History(val steps: List<Step> = emptyList(), val last: PickChange? = null)

    private class Step(val change: PickChange, val stored: PlanChange)
}
