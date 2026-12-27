package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val usuallyCurrentFor = 15.minutes

/** The server writes the whole schedule anew every few minutes, so nearly every look at it costs a megabyte. */
private val currentForOnMetered = 30.minutes

/** Keeps the schedule current while the app is in use. */
public class ScheduleSync(
    private val repository: ScheduleRepository,
    private val scope: CoroutineScope,
    private val clock: Clock,
    /** Whether the visitor may pay for what is loaded now. */
    private val isMetered: () -> Boolean = { false },
) {
    private val currentForWhileOpen: Duration
        get() = if (isMetered()) currentForOnMetered else usuallyCurrentFor

    /**
     * Updates the schedule in the background if the last success is missing or older than 15 minutes, or than 30 on a
     * network that may cost something.
     */
    public fun start() {
        scope.launch { syncIfOutdated() }
    }

    /**
     * Does what [start] does whenever the schedule has grown old, until the caller is cancelled. It begins with a pause,
     * because the app starts with [start], and it waits as long after a failure. Only the first schedule comes soon after
     * the network does.
     */
    public suspend fun keepCurrent() {
        while (true) {
            pause()
            // In the other scope, so that a rotation does not end an update.
            scope.launch { syncIfOutdated() }.join()
        }
    }

    private suspend fun pause() {
        val age = ageOfSchedule()
        when {
            age == null -> withTimeoutOrNull(usuallyCurrentFor) {
                repository.syncState.first { it.error == SyncError.Offline }
                delay(1.minutes)
            }
            age.isWithin(currentForWhileOpen) -> delay(currentForWhileOpen - age + 1.seconds)
            else -> delay(usuallyCurrentFor)
        }
    }

    /**
     * Does what [start] does while the caller waits, and returns whether the schedule is current now.
     *
     * @param currentFor how old the last success may be, by default as old as for [start]
     */
    public suspend fun syncIfOutdated(currentFor: Duration = currentForWhileOpen): Boolean {
        val isCurrent = ageOfSchedule()?.isWithin(currentFor) == true
        return isCurrent || repository.sync() !is SyncResult.Failed
    }

    private suspend fun ageOfSchedule(): Duration? = repository.syncState.first().lastSuccess?.let { clock.now() - it }

    /** An age below zero means that the clock was set back. */
    private fun Duration.isWithin(limit: Duration): Boolean = this in Duration.ZERO..limit
}
