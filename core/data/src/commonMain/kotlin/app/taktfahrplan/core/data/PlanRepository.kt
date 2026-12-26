package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow

/**
 * The visitor's plan. It exists only on this device, and every change is stored at once.
 *
 * A function that throws a [StorageException] has changed nothing.
 */
public interface PlanRepository {
    /** The current plan. While it cannot be read it stays as it was, or is empty at the start. It never fails. */
    public val plan: Flow<Plan>

    /**
     * Plans the session with this [id], or removes it from the plan if [state] is `null`.
     * An ID that is neither in the schedule nor in the plan has no effect.
     *
     * @throws StorageException if the plan cannot be read or stored, or the schedule for a session that is new in it
     */
    public suspend fun setPick(id: SessionId, state: PickState?)

    /**
     * Turns down all sessions with this [repeatKey]. The ones already picked stay in the plan.
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun dismiss(repeatKey: String)

    /**
     * Takes back [dismiss].
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun undismiss(repeatKey: String)

    /**
     * Applies [suggestion] as a whole to the sessions that are still picked.
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun apply(suggestion: PlanSuggestion)

    /**
     * Stores an own entry. One with the ID 0 is new and gets an ID, otherwise it replaces the entry with its ID.
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun saveOwn(item: PlanItem.Own)

    /**
     * Deletes the own entry with this [id].
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun deleteOwn(id: Long)

    /**
     * Plans those of the sessions with these [ids] that are in the schedule and not in the plan yet, all of them or
     * none. What is already planned keeps its state.
     *
     * @return the IDs of the sessions that are new in the plan
     * @throws StorageException if the schedule cannot be read or the plan cannot be stored
     */
    public suspend fun addPicks(ids: Set<SessionId>, state: PickState): Set<SessionId>

    /**
     * The whole plan as it is now, for [restore].
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun snapshot(): PlanSnapshot

    /**
     * Brings back the plan of [snapshot] as a whole and undoes everything since.
     *
     * @throws StorageException if the plan cannot be read or stored
     */
    public suspend fun restore(snapshot: PlanSnapshot)
}

/** The plan at one moment. */
public data class PlanSnapshot(val plan: Plan)
