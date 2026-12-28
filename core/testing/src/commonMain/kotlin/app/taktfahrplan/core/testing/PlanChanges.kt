package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PlanChange
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.SessionId

/** Plans the session with this [id] as [state], or removes it from the plan if that is `null`. */
public suspend fun PlanRepository.setPick(id: SessionId, state: PickState?): PlanChange = change { it.withPick(id, state) }

/** Marks the planned session with this [id] as watched, or takes the mark off. */
public suspend fun PlanRepository.setWatched(id: SessionId, isWatched: Boolean): PlanChange =
    change { it.withWatched(id, isWatched) }

/** Turns down all sessions with this [repeatKey]. */
public suspend fun PlanRepository.dismiss(repeatKey: String): PlanChange = change { it.withDismissed(repeatKey) }

/** Stores an own entry. One with the ID 0 is new. */
public suspend fun PlanRepository.saveOwn(item: PlanItem.Own): PlanChange = change { it.withOwn(item) }

/** Deletes the own entry with this [id]. */
public suspend fun PlanRepository.deleteOwn(id: Long): PlanChange = change { it.withoutOwn(id) }
