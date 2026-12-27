package app.taktfahrplan

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import android.database.SQLException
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
import kotlinx.coroutines.flow.first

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
        // The process can end right after the work, so nothing else may have to do this. The reminders come first,
        // because they decide which changes are left to tell.
        container.notifications.reminders.reschedule()
        container.notifications.news.announce()
        container.widgets.refresh()
        // It can be time for another rhythm, or for none any more.
        applicationContext.scheduleSync(container.clock.now())
        return if (isCurrent || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }
}

/**
 * Lets [ScheduleSyncWorker] run as often as there can be something new at [now]. The app itself does the first sync.
 *
 * Work that is there already stays as it is, unless it comes from another [version] of the app or has another rhythm.
 * If the storage fails, nothing changes until the next start of the app.
 */
internal suspend fun Context.scheduleSync(now: Instant, version: Long = versionCode()) {
    try {
        updateWork(now, version)
    } catch (e: SQLException) {
        logFailure(e)
    }
}

private suspend fun Context.updateWork(now: Instant, version: Long) {
    val workManager = WorkManager.getInstance(this)
    val interval = BackgroundPhase.at(now).interval
    if (interval == null) {
        workManager.cancelUniqueWork(NAME)
        return
    }
    val tag = "version $version every $interval"
    val works = workManager.getWorkInfosForUniqueWorkFlow(NAME).first()
    if (works.any { tag in it.tags && !it.state.isFinished }) return

    val request = PeriodicWorkRequest.Builder(ScheduleSyncWorker::class, interval.toJavaDuration())
        .addTag(tag)
        .setInitialDelay(interval.toJavaDuration())
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10.minutes.toJavaDuration())
        .build()
    workManager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
}

private fun Context.versionCode() = packageManager.getPackageInfo(packageName, PackageInfoFlags.of(0)).longVersionCode
