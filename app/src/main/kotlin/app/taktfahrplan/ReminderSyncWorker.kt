package app.taktfahrplan

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val NAME = "reminder-sync"
private const val CURRENT_FOR = "current-for"

/** The pause doubles each time, from half a minute on. After that the reminder is on screen, or a later alarm asks again. */
private const val MAX_RETRIES = 2

/**
 * Loads the schedule for a reminder that is due soon. The alarm itself tries that too, but it has only a few seconds, and
 * the network may come back later.
 */
class ReminderSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AppContainerOwner).container
        val currentFor = inputData.getLong(CURRENT_FOR, 0).milliseconds
        val isCurrent = container.data.scheduleSync.syncIfOutdated(currentFor)
        // As in the regular work, the process can end right after this.
        container.notifications.reminders.reschedule()
        container.notifications.news.announce()
        container.widgets.refresh()
        return if (isCurrent || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }
}

/** Has the system run [ReminderSyncWorker] at once, or as soon as there is a network, unless it waits for that already. */
internal fun Context.syncForReminder(currentFor: Duration) {
    val request = OneTimeWorkRequest.Builder(ReminderSyncWorker::class)
        .setInputData(inputDataFor(currentFor))
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .build()
    val _ = WorkManager.getInstance(this).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
}

internal fun inputDataFor(currentFor: Duration): Data = workDataOf(CURRENT_FOR to currentFor.inWholeMilliseconds)
