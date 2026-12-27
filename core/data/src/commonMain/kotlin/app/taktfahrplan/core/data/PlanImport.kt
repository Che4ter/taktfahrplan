package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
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
        last?.takeIf { it.isStillIn(plan.decisions()) }?.result
    }.distinctUntilChanged()

    /**
     * Plans those [sessions] that are not in the plan yet as [state]. Once it has begun it also finishes if the caller
     * is cancelled, so that there are no imported sessions without a way to undo it.
     *
     * @throws StorageException if none of them could be planned
     */
    public suspend fun add(sessions: Collection<Session>, state: PickState): Unit = oneAtATime.withLock {
        withContext(NonCancellable) { store(sessions, state) }
    }

    private suspend fun store(sessions: Collection<Session>, state: PickState) {
        val stored = repository.change { it.withNewPicks(sessions, state) }
        val count = stored.after.picks.size - stored.before.picks.size
        last.value = if (count == 0) null else Attempt(ImportedPicks(++attempts, count, undoFailed = false), stored)
    }

    /** Takes back [lastImport] and nothing else. If that fails, it can be tried again. */
    public suspend fun undo(): Unit = oneAtATime.withLock {
        val attempt = last.value ?: return
        last.value = try {
            repository.change { if (attempt.isStillIn(it)) attempt.stored.undoneIn(it) else it }
            null
        } catch (_: StorageException) {
            Attempt(attempt.result.copy(number = ++attempts, undoFailed = true), attempt.stored)
        }
    }

    /** Gives up the chance to undo [import]. */
    public fun forget(import: ImportedPicks) {
        last.update { attempt -> attempt?.takeIf { it.result != import } }
    }

    private class Attempt(val result: ImportedPicks, val stored: PlanChange) {
        private val after = stored.after.decisions()

        /** Whether the plan is what the import left. */
        fun isStillIn(plan: PlanDecisions): Boolean = plan == after
    }
}

/** Sessions that were planned together. */
public data class ImportedPicks(
    /** Tells imports and attempts to undo them apart. */
    val number: Int,
    val count: Int,
    /** Whether the device could not store the undo, so that they are still in the plan. */
    val undoFailed: Boolean,
)
