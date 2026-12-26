package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PlanChange
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId

/** Plans the session with this [id] as [state], or removes it from the plan if that is `null`. */
public suspend fun PlanRepository.setPick(id: SessionId, state: PickState?): PlanChange = change { it.withPick(id, state) }

/** Turns down all sessions with this [repeatKey]. */
public suspend fun PlanRepository.dismiss(repeatKey: String): PlanChange = change { it.withDismissed(repeatKey) }

/** Applies [suggestion] as a whole. */
public suspend fun PlanRepository.apply(suggestion: PlanSuggestion): PlanChange = change { it.with(suggestion) }

/** Stores an own entry. One with the ID 0 is new. */
public suspend fun PlanRepository.saveOwn(item: PlanItem.Own): PlanChange = change { it.withOwn(item) }

/** Deletes the own entry with this [id]. */
public suspend fun PlanRepository.deleteOwn(id: Long): PlanChange = change { it.withoutOwn(id) }
