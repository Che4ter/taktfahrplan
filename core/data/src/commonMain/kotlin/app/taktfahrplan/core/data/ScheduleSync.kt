package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val usuallyCurrentFor = 15.minutes

/** Keeps the schedule current while the app is in use. */
public class ScheduleSync(
    private val repository: ScheduleRepository,
    private val scope: CoroutineScope,
    private val clock: Clock,
) {
    /** Updates the schedule in the background if the last success is missing or older than 15 minutes. */
    public fun start() {
        scope.launch { syncIfOutdated() }
    }

    /**
     * Does what [start] does while the caller waits, and returns whether the schedule is current now.
     *
     * @param currentFor how old the last success may be
     */
    public suspend fun syncIfOutdated(currentFor: Duration = usuallyCurrentFor): Boolean {
        val lastSuccess = repository.syncState.first().lastSuccess
        // An age below zero means that the clock was set back.
        val isCurrent = lastSuccess != null && clock.now() - lastSuccess in Duration.ZERO..currentFor
        return isCurrent || repository.sync() !is SyncResult.Failed
    }
}
