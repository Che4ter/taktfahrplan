package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PlanState
import app.taktfahrplan.core.model.Plan
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration.Companion.milliseconds

private val lateness = 10.milliseconds
private val untilRead = lateness / 2

/**
 * As a screen sees the plan while its thread is busy. Whoever starts to read gets the current plan. A change reaches those
 * who read already only some time later, without what was changed back in the meantime.
 */
internal class LatePlanRepository(repository: PlanRepository) : PlanRepository by repository {
    override val plan: Flow<Plan> = repository.plan.late()

    override val planState: Flow<PlanState> = repository.planState.late()

    private fun <T> Flow<T>.late(): Flow<T> = flow {
        emit(first())
        val changes = map {
            delay(untilRead)
            first().also { delay(lateness - untilRead) }
        }
        emitAll(changes)
    }.distinctUntilChanged()
}

/** Runs what is due until the plan is read, but not yet delivered by a [LatePlanRepository]. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
internal fun TestScope.untilPlanIsRead() {
    advanceTimeBy(untilRead)
    runCurrent()
}

/** Runs what is due, until the changes made so far have come through a [LatePlanRepository]. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
internal fun TestScope.settle() {
    advanceTimeBy(lateness * 5)
    runCurrent()
}
