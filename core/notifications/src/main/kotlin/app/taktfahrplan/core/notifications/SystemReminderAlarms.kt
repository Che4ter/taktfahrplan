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

    @SuppressLint("MissingPermission") // reason: lint does not count USE_EXACT_ALARM, and a refusal is handled
    override fun set(reminders: List<Reminder>, updateAt: Instant?) {
        for (slot in 0..<REMINDER_ALARMS) {
            val reminder = reminders.getOrNull(slot)
            if (reminder == null) {
                cancel(ReminderAction.Remind, slot)
            } else {
                setWhileIdle(reminder.showFrom, context.reminderIntent(ReminderAction.Remind, slot, reminder))
            }
        }
        if (updateAt == null) {
            cancel(ReminderAction.Update, 0)
        } else {
            // May wait while the device sleeps, because the system limits how many alarms get through then.
            val intent = context.reminderIntent(ReminderAction.Update, 0)
            setExactly(updateAt, intent) { time -> manager.setExact(AlarmManager.RTC_WAKEUP, time, intent) }
        }
        cancel(ReminderAction.Retry, 0)
    }

    override fun retry(at: Instant) = setWhileIdle(at, context.reminderIntent(ReminderAction.Retry, 0))

    @SuppressLint("MissingPermission") // reason: lint does not count USE_EXACT_ALARM, and a refusal is handled
    private fun setWhileIdle(at: Instant, intent: PendingIntent) = setExactly(at, intent) { time ->
        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
    }

    /** Falls back to an alarm that can come some minutes late, if the system takes no exact one. */
    private inline fun setExactly(at: Instant, intent: PendingIntent, set: (Long) -> Unit) {
        val time = at.toEpochMilliseconds()
        if (manager.canScheduleExactAlarms()) {
            try {
                return set(time)
            } catch (_: SecurityException) {
                // The answer above can be out of date.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
    }

    private fun cancel(action: ReminderAction, code: Int) {
        val existing: PendingIntent = context.existingReminderIntent(action, code) ?: return
        manager.cancel(existing)
        existing.cancel()
    }
}
