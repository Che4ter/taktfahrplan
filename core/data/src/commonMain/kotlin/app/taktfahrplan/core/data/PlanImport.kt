package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Plans many sessions at once and can take that back. One screen imports and another one offers to undo it, so both
 * need the same instance.
 */
public class PlanImport(private val repository: PlanRepository) {
    private val oneAtATime = Mutex()
    private val last = MutableStateFlow<Attempt?>(null)
    private var attempts = 0

    /** The last import, until it is undone or forgotten, or until the visitor changes the plan in any other way. */
    public val lastImport: Flow<ImportedPicks?> = combine(last, repository.plan) { last, plan ->
        last?.takeIf { it.after == plan.decisions() }?.result
    }.distinctUntilChanged()

    /**
     * Plans the sessions with these [ids] that are not in the plan yet as [state]. Once it has begun it also finishes
     * if the caller is cancelled, so that there are no imported sessions without a way to undo it.
     *
     * @throws StorageException if none of them could be planned
     */
    public suspend fun add(ids: Set<SessionId>, state: PickState): Unit = oneAtATime.withLock {
        withContext(NonCancellable) { store(ids, state) }
    }

    private suspend fun store(ids: Set<SessionId>, state: PickState) {
        val added = repository.addPicks(ids, state)
        last.value = null
        if (added.isEmpty()) return
        val after = try {
            repository.snapshot().plan.decisions()
        } catch (_: StorageException) {
            // The import is stored, but without knowing the plan there is no safe way to undo it.
            return
        }
        last.value = Attempt(ImportedPicks(++attempts, added.size, undoFailed = false), added, after)
    }

    /** Takes back [lastImport] and nothing else. If that fails, it can be tried again. */
    public suspend fun undo(): Unit = oneAtATime.withLock {
        val attempt = last.value ?: return
        last.value = try {
            if (repository.snapshot().plan.decisions() == attempt.after) {
                repository.apply(PlanSuggestion(keep = emptySet(), watchLater = emptySet(), drop = attempt.added))
            }
            null
        } catch (_: StorageException) {
            Attempt(attempt.result.copy(number = ++attempts, undoFailed = true), attempt.added, attempt.after)
        }
    }

    /** Gives up the chance to undo [import]. */
    public fun forget(import: ImportedPicks) {
        last.update { attempt -> attempt?.takeIf { it.result != import } }
    }

    private class Attempt(val result: ImportedPicks, val added: Set<SessionId>, val after: Decisions)

    /** The plan without the copied session data, which an update of the schedule can change at any time. */
    private data class Decisions(val picks: Map<SessionId, PickState>, val rest: Plan)

    private fun Plan.decisions() = Decisions(picks.mapValues { it.value.state }, copy(picks = emptyMap()))
}

/** Sessions that were planned together. */
public data class ImportedPicks(
    /** Tells imports and attempts to undo them apart. */
    val number: Int,
    val count: Int,
    /** Whether the device could not store the undo, so that they are still in the plan. */
    val undoFailed: Boolean,
)
