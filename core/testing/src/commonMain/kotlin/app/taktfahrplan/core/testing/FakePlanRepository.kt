package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PlanSnapshot
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the plan in memory. Sessions to pick come from [schedule]. */
public class FakePlanRepository(private val schedule: FakeScheduleRepository = FakeScheduleRepository()) : PlanRepository {
    private val state = schedule.plan
    private var lastOwnId = 0L

    /** Lets everything except reading [plan] fail with a [StorageException]. */
    public var failing: Boolean = false

    override val plan: Flow<Plan> = state.asStateFlow()

    override suspend fun setPick(id: SessionId, state: PickState?) {
        failIfAsked()
        this.state.update { plan ->
            val pick = state?.let { schedule.plannedSession(id, it) ?: plan.picks[id]?.copy(state = it) }
            when {
                state == null -> plan.copy(picks = plan.picks - id)
                pick == null -> plan
                else -> plan.copy(picks = plan.picks + (id to pick))
            }
        }
    }

    override suspend fun dismiss(repeatKey: String) {
        failIfAsked()
        state.update { it.copy(dismissed = it.dismissed + repeatKey) }
    }

    override suspend fun undismiss(repeatKey: String) {
        failIfAsked()
        state.update { it.copy(dismissed = it.dismissed - repeatKey) }
    }

    override suspend fun apply(suggestion: PlanSuggestion) {
        failIfAsked()
        state.update { plan ->
            val picks = (plan.picks - suggestion.drop).mapValues { (id, pick) ->
                if (id in suggestion.watchLater) pick.copy(state = PickState.WatchLater) else pick
            }
            plan.copy(picks = picks)
        }
    }

    override suspend fun saveOwn(item: PlanItem.Own) {
        failIfAsked()
        val saved = if (item.id == 0L) item.copy(id = ++lastOwnId) else item
        lastOwnId = maxOf(lastOwnId, saved.id)
        state.update { plan ->
            val own = plan.own.filter { it.id != saved.id } + saved
            plan.copy(own = own.sortedWith(compareBy({ it.start }, { it.id })))
        }
    }

    override suspend fun deleteOwn(id: Long) {
        failIfAsked()
        state.update { plan -> plan.copy(own = plan.own.filter { it.id != id }) }
    }

    override suspend fun addPicks(ids: Set<SessionId>, state: PickState): Set<SessionId> {
        failIfAsked()
        val new = (ids - this.state.value.picks.keys).mapNotNull { schedule.plannedSession(it, state) }.associateBy { it.id }
        this.state.update { it.copy(picks = it.picks + new) }
        return new.keys
    }

    override suspend fun snapshot(): PlanSnapshot {
        failIfAsked()
        return PlanSnapshot(state.value)
    }

    override suspend fun restore(snapshot: PlanSnapshot) {
        failIfAsked()
        val picks = snapshot.plan.picks.mapValues { (id, pick) -> schedule.plannedSession(id, pick.state) ?: pick }
        state.value = snapshot.plan.copy(picks = picks)
    }

    private fun failIfAsked() {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
    }
}
