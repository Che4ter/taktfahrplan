package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow

/** The visitor's plan. It exists only on this device, and every change is stored at once. */
public interface PlanRepository {
    /** The current plan. While it cannot be read it stays as it was, or is empty at the start. It never fails. */
    public val plan: Flow<Plan>

    /** What is known of the plan. Unlike [plan] it tells an empty plan from one that could not be read yet. */
    public val planState: Flow<PlanState>

    /**
     * Changes the plan in one transaction, so that no other writer gets in between. When it returns, [plan] and [planState]
     * have the new plan for everyone who reads them. [next] gets the decisions as they are and returns them as they should be.
     * It only computes, and it can run more than once.
     *
     * What a new pick says about its session comes from the schedule, or from [known] if the schedule does not have it.
     * One that is [known] counts as returned, so what the schedule has changed about it stays unread.
     * A pick that neither of them knows is left out. An own entry with the ID 0 is new and gets an ID.
     *
     * @throws StorageException if the plan cannot be read or stored, or the schedule for a pick that is not [known].
     * Nothing has changed then.
     */
    public suspend fun change(
        known: Collection<PlannedSession> = emptyList(),
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange
}

/** What a [PlanRepository] knows of the plan. */
public sealed interface PlanState {
    /** The device could not read the plan yet. Nobody knows whether there is anything in it. */
    public data object Unreadable : PlanState

    /** A newer version of the app has written the plan, which stays as it is until this one is updated. */
    public data object FromNewerApp : PlanState

    /** The plan as last read. */
    public data class Readable(val plan: Plan) : PlanState
}

/**
 * Removes the session with this [id] from the plan, if it is there. For callers without a screen, which offer no undo.
 *
 * @throws StorageException if the plan cannot be read or stored
 */
public suspend fun PlanRepository.removePick(id: SessionId) {
    change { it.withPick(id, null) }
}

/** Takes back [change], except for what has got yet another value since. */
internal suspend fun PlanRepository.undo(change: PlanChange): PlanChange =
    change(known = change.before.picks.values, next = change::undoneIn)
