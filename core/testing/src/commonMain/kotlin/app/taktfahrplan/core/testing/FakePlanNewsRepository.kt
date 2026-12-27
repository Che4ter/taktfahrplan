package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.ChangeToTell
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Instant

/** Keeps [changes] in memory. New ones come from [report] instead of from the schedule. */
public class FakePlanNewsRepository(changes: List<UnseenChange> = emptyList()) : PlanNewsRepository {
    private val state = MutableStateFlow(changes)
    private var announced = emptySet<UnseenChange>()

    /** Lets every edit fail with a [StorageException]. */
    public var failing: Boolean = false

    /** How the visitor planned the changed sessions, [PickState.Going] unless this says otherwise. */
    public var picks: Map<SessionId, PickState> = emptyMap()

    /**
     * When the visitor expects a session to start. Without an entry this is the old start of a move, and of anything else
     * a time far away.
     */
    public var expectedStarts: Map<SessionId, Instant> = emptyMap()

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

    override suspend fun tellNew(show: suspend (List<ChangeToTell>) -> Set<SessionId>) {
        val changes = state.value
        if (changes.all { it.news() in announced }) return
        val told = show(changes.map(::toTell))
        failIfAsked()
        announced = announced + changes.filter { it.id in told }.flatMap { listOf(it.news(), it.withoutTitle()) }
    }

    private fun toTell(unseen: UnseenChange) = ChangeToTell(
        unseen = unseen,
        pick = picks[unseen.id] ?: PickState.Going,
        expectedStart = expectedStarts[unseen.id]
            ?: (unseen.change as? PlanChange.Moved)?.oldStart
            ?: Instant.DISTANT_FUTURE,
        isNew = unseen.withoutTitle() !in announced && unseen !in shown,
    )

    /** Another spelling of the title is nothing to tell. */
    private fun UnseenChange.news() = if (oldTitle == null) withoutTitle() else this

    private fun UnseenChange.withoutTitle() = copy(
        oldTitle = null,
        change = when (val change = change) {
            is PlanChange.Cancelled -> change.copy(title = "")
            is PlanChange.Moved -> change.copy(title = "")
            is PlanChange.Reinstated -> change.copy(title = "")
            is PlanChange.RoomChanged -> change.copy(title = "")
            is PlanChange.Renamed -> change.copy(title = "")
            is PlanChange.EnteredAgain -> change.copy(title = "")
        },
    )

    private fun failIfAsked() {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
    }
}
