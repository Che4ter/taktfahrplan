package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.UnseenChange
import kotlinx.coroutines.flow.Flow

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
     * All [changes], or none if every one of them was already returned by this once. So whoever asks first can tell the
     * visitor, and nobody else does it again, not even after a restart.
     */
    public suspend fun takeUnannounced(): List<UnseenChange>
}
