package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow

/** The visitor's plan. It exists only on this device, and every change is stored at once. */
public interface PlanRepository {
    public val plan: Flow<Plan>

    /**
     * Plans the session with this [id], or removes it from the plan if [state] is `null`.
     * An ID that is neither in the schedule nor in the plan has no effect.
     */
    public suspend fun setPick(id: SessionId, state: PickState?)

    /** Turns down all sessions with this [repeatKey]. The ones already picked stay in the plan. */
    public suspend fun dismiss(repeatKey: String)

    /** Takes back [dismiss]. */
    public suspend fun undismiss(repeatKey: String)

    /** Applies [suggestion] as a whole to the sessions that are still picked. */
    public suspend fun apply(suggestion: PlanSuggestion)

    /** Stores an own entry. One with the ID 0 is new and gets an ID, otherwise it replaces the entry with its ID. */
    public suspend fun saveOwn(item: PlanItem.Own)

    /** Deletes the own entry with this [id]. */
    public suspend fun deleteOwn(id: Long)

    /** The whole plan as it is now, for [restore]. */
    public suspend fun snapshot(): PlanSnapshot

    /** Brings back the plan of [snapshot] as a whole and undoes everything since. */
    public suspend fun restore(snapshot: PlanSnapshot)
}

/** The plan at one moment. */
public data class PlanSnapshot(val plan: Plan)
