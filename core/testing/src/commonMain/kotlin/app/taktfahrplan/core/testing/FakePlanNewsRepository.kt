package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps [changes] in memory. New ones come from [report] instead of from the schedule. */
public class FakePlanNewsRepository(changes: List<UnseenChange> = emptyList()) : PlanNewsRepository {
    private val state = MutableStateFlow(changes)
    private var announced = emptySet<UnseenChange>()

    /** Lets every edit fail with a [StorageException]. */
    public var failing: Boolean = false

    /** What was on a screen so far. */
    public var shown: Set<UnseenChange> = emptySet()
        private set

    override val changes: Flow<List<UnseenChange>> = state.asStateFlow()

    /** Replaces everything the visitor has not seen. */
    public fun report(changes: List<UnseenChange>) {
        state.value = changes
    }

    override suspend fun markSeen(changes: List<UnseenChange>) {
        failIfAsked()
        state.update { it - changes.toSet() }
    }

    override suspend fun markShown(changes: List<UnseenChange>) {
        failIfAsked()
        shown = shown + changes
    }

    override suspend fun tellNew(show: suspend (List<UnseenChange>) -> Set<SessionId>) {
        val changes = state.value
        if (announced.containsAll(changes)) return
        val told = show(changes)
        failIfAsked()
        announced = announced + changes.filter { it.id in told }
    }

    private fun failIfAsked() {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
    }
}
