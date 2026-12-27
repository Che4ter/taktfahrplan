package app.taktfahrplan

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.taktfahrplan.core.data.BackgroundPhase
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaDuration

private const val NAME = "schedule-sync"

/** After that many the next regular run is close enough. The pause doubles each time, from ten minutes on. */
private const val MAX_RETRIES = 2

/**
 * Loads the schedule, streams and recordings while the app is closed.
 *
 * The system decides when it runs. A phone that lies around unused lets it wait for hours.
 */
class ScheduleSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AppContainerOwner).container
        val isCurrent = container.data.backgroundSync.run()

        val now = container.clock.now()
        if (BackgroundPhase.at(now) != BackgroundPhase.Congress) {
            // A new rhythm, or none any more.
            WorkManager.getInstance(applicationContext).scheduleSync(now, ExistingPeriodicWorkPolicy.UPDATE)
        }
        return if (isCurrent || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }
}

/** Lets [ScheduleSyncWorker] run as often as there can be something new at [now]. The app itself does the first sync. */
internal fun WorkManager.scheduleSync(
    now: Instant,
    policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP,
) {
    val interval = BackgroundPhase.at(now).interval?.toJavaDuration()
    if (interval == null) {
        cancelUniqueWork(NAME)
        return
    }
    val request = PeriodicWorkRequest.Builder(ScheduleSyncWorker::class, interval)
        .setInitialDelay(interval)
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10.minutes.toJavaDuration())
        .build()
    enqueueUniquePeriodicWork(NAME, policy, request)
}
