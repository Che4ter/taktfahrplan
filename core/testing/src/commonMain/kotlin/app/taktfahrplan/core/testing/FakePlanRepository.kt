package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PlanChange
import app.taktfahrplan.core.data.PlanDecisions
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PlanState
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.data.decisions
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Keeps the plan in memory. Sessions to pick come from [schedule]. */
public class FakePlanRepository(private val schedule: FakeScheduleRepository = FakeScheduleRepository()) : PlanRepository {
    private val state = schedule.plan
    private val hindrance = MutableStateFlow<PlanState?>(null)
    private var lastOwnId = 0L

    /** Lets every [change] fail with a [StorageException]. */
    public var failing: Boolean = false

    /** Lets [planState] say that the plan could not be read yet. */
    public var unreadable: Boolean
        get() = hindrance.value == PlanState.Unreadable
        set(value) {
            hindrance.value = if (value) PlanState.Unreadable else null
        }

    /** Lets [planState] say that a newer version of the app has written the plan. */
    public fun comeFromNewerApp() {
        hindrance.value = PlanState.FromNewerApp
    }

    override val plan: Flow<Plan> = state.asStateFlow()

    override val planState: Flow<PlanState> =
        combine(state, hindrance) { plan, hindrance -> hindrance ?: PlanState.Readable(plan) }.distinctUntilChanged()

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
        while (true) {
            val before = state.value
            val after = before.changedTo(next(before.decisions()), known.associateBy { it.id })
            if (state.compareAndSet(before, after)) return PlanChange(before, after)
        }
    }

    private fun Plan.changedTo(wanted: PlanDecisions, known: Map<SessionId, PlannedSession>): Plan {
        lastOwnId = maxOf(lastOwnId, wanted.own.maxOfOrNull { it.id } ?: 0)
        return Plan(
            picks = wanted.picks.mapNotNull { (id, state) ->
                val isWatched = id in wanted.watched
                picks[id]?.takeIf { it.state == state && it.isWatched == isWatched }
                    ?: schedule.plannedSession(id, state)
                        ?.copy(previousId = (picks[id] ?: known[id])?.previousId, isWatched = isWatched)
                    ?: (picks[id] ?: known[id])?.copy(state = state, isWatched = isWatched)
            }.associateBy { it.id },
            own = wanted.own.map { if (it.id == 0L) it.copy(id = ++lastOwnId) else it }
                .sortedWith(compareBy({ it.start }, { it.id })),
            dismissed = wanted.dismissed,
        )
    }
}
