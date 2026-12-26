package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.model.Plan
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration.Companion.milliseconds

private val lateness = 10.milliseconds

/** Like the database, whose [plan] shows a change only some time after it is stored. */
internal class LatePlanRepository(repository: PlanRepository) : PlanRepository by repository {
    override val plan: Flow<Plan> = repository.plan.onEach { delay(lateness) }
}

/** Runs what is due, until the changes made so far have come through a [LatePlanRepository]. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
internal fun TestScope.settle() {
    advanceTimeBy(lateness * 5)
    runCurrent()
}
