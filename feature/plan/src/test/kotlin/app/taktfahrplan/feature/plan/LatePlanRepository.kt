package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.model.Plan
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration.Companion.milliseconds

private val lateness = 10.milliseconds
private val untilRead = lateness / 2

/**
 * Like the database, which reads the [plan] some time after a change and delivers it even later. What was changed back
 * before the read does not show, and what was changed after it is missing.
 */
internal class LatePlanRepository(repository: PlanRepository) : PlanRepository by repository {
    override val plan: Flow<Plan> = repository.plan
        .map {
            delay(untilRead)
            repository.plan.first().also { delay(lateness - untilRead) }
        }
        .distinctUntilChanged()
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
