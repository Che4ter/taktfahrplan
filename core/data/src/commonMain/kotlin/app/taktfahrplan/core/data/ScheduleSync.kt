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

/** How long an open app waits after failures in a row, because the network can be back soon and a server in trouble needs time. */
private val pausesAfterFailures = listOf(1.minutes, 2.minutes, 5.minutes, 15.minutes)

/**
 * The longest pause without a schedule if the network was the problem, because there is nothing else to look at and the
 * server is not in trouble.
 */
private val pauseForFirstSchedule = 1.minutes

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
        scope.launch {
            // It began before the visitor came, and the system can have cut off its connection since.
            val joinsAnother = repository.syncState.first().running
            if (!syncIfOutdated() && joinsAnother) syncIfOutdated()
        }
    }

    /**
     * Updates the schedule whenever it has grown old, until the caller is cancelled. After a failure it tries again soon,
     * but less and less often. It begins with a pause, because the app starts with [start].
     */
    public suspend fun keepCurrent() {
        // Counts the first attempt of [start], which matters only if it fails.
        var failures = 1
        while (true) {
            pause(pausesAfterFailures[(failures - 1).coerceIn(pausesAfterFailures.indices)])
            // In the other scope, so that a rotation does not end an update.
            var isCurrent = false
            scope.launch { isCurrent = syncIfOutdated() }.join()
            failures = if (isCurrent) 0 else failures + 1
        }
    }

    /** Returns when the schedule has grown old, or [afterFailure] later than the update of an old one has failed. */
    private suspend fun pause(afterFailure: Duration) {
        val currentFor = currentForWhileOpen
        val age = ageOfSchedule()
        if (age?.isWithin(currentFor) == true) {
            delay(currentFor - age + 1.seconds)
        } else {
            // While another one runs there is nothing to do, and its success makes the schedule current.
            withTimeoutOrNull(currentFor) {
                val failed = repository.syncState.first { it.error != null && !it.running }
                val isNetwork = failed.error == SyncError.Offline || failed.error == SyncError.Slow
                delay(if (failed.lastSuccess == null && isNetwork) minOf(afterFailure, pauseForFirstSchedule) else afterFailure)
            }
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
