package app.taktfahrplan.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Takes the alarms of the reminders, and what the visitor does with their notifications. */
internal class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = ReminderAction.entries.find { it.name == intent.action } ?: return
        val reminder = intent.extras?.toReminder()
        finishLater(context) {
            when (action) {
                ReminderAction.Remind -> onAlarm(reminder)
                ReminderAction.Update -> onAlarm(null)
                ReminderAction.Retry -> retry()
                ReminderAction.Skip -> reminder?.let { skip(it.sessionId) }
                ReminderAction.Dismissed -> reminder?.let { onDismissed(it) }
            }
        }
    }
}

/** Sets the alarms again after what makes the system forget them or changes what time it is. */
internal class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in reasons) finishLater(context) { restore() }
    }

    private companion object {
        val reasons = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}

/** Keeps the process alive until [work] is done, for which the system gives about ten seconds. */
private fun BroadcastReceiver.finishLater(context: Context, work: suspend LeaveReminders.() -> Unit) {
    val pending = goAsync()
    (context.applicationContext as NotificationsOwner).notifications.launch(work).invokeOnCompletion { pending.finish() }
}
