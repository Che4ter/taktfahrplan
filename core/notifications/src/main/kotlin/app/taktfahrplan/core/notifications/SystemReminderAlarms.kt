package app.taktfahrplan.core.notifications

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import kotlin.time.Instant

/** The next few are enough, because every alarm sets the ones after it. */
private const val REMINDER_ALARMS = 5

/** Sets exact alarms, which come on time also while the device sleeps. */
internal class SystemReminderAlarms(private val context: Context) : ReminderAlarms {
    private val manager = context.getSystemService(AlarmManager::class.java)

    @SuppressLint("MissingPermission") // reason: lint does not count USE_EXACT_ALARM, which the system always grants
    override fun set(reminders: List<Reminder>, updateAt: Instant?) {
        for (slot in 0..<REMINDER_ALARMS) {
            val reminder = reminders.getOrNull(slot)
            if (reminder == null) {
                cancel(ReminderAction.Remind, slot)
            } else {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.showFrom.toEpochMilliseconds(),
                    context.reminderIntent(ReminderAction.Remind, slot, reminder),
                )
            }
        }
        if (updateAt == null) {
            cancel(ReminderAction.Update, 0)
        } else {
            // May wait while the device sleeps, because the system limits how many alarms get through then.
            manager.setExact(
                AlarmManager.RTC_WAKEUP,
                updateAt.toEpochMilliseconds(),
                context.reminderIntent(ReminderAction.Update, 0),
            )
        }
    }

    private fun cancel(action: ReminderAction, code: Int) {
        val existing: PendingIntent = context.existingReminderIntent(action, code) ?: return
        manager.cancel(existing)
        existing.cancel()
    }
}
