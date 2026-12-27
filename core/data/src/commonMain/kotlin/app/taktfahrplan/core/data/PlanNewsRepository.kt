package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/** A change that a notification has to be about, or still is. */
public data class ChangeToTell(
    val unseen: UnseenChange,
    /** How the visitor planned the session. */
    val pick: PickState,
    /** When the session starts as far as the visitor has heard, from a screen or a notification. */
    val expectedStart: Instant,
    /** Whether the visitor has not heard of it yet, neither from a screen nor from a notification. */
    val isNew: Boolean,
) {
    /** The changed session. */
    val id: SessionId get() = unseen.id
}

/** What the schedule changed about the plan while the visitor was not looking. */
public interface PlanNewsRepository {
    /**
     * The changes that the visitor has not seen, ordered by start. Each session is there once, from what the visitor
     * knew to what is true now. Sessions that are over are left out.
     */
    public val changes: Flow<List<UnseenChange>>

    /** Forgets the [changes] that the visitor has seen. What the schedule changed since then stays. */
    public suspend fun markSeen(changes: List<UnseenChange>)

    /**
     * Remembers that the [changes] were on a screen. If the schedule takes one back before the visitor has confirmed it,
     * that is news of its own. What was never shown nor announced disappears with it.
     */
    public suspend fun markShown(changes: List<UnseenChange>)

    /**
     * Calls [show] with all [changes] if this has not told the visitor about every one of them before. That a session was
     * only entered again is not worth a message, so it is left out.
     *
     * Those whose IDs it returns count as told, but only afterwards, also after a restart. So if the process ends in
     * between, they are shown twice rather than never. Of several calls at the same time only one shows them. It throws a
     * [StorageException] if the device cannot store that they were shown.
     */
    public suspend fun tellNew(show: suspend (List<ChangeToTell>) -> Set<SessionId>)
}
