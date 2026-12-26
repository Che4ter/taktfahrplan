package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.model.SessionId
import kotlin.time.Instant

/** The alarms of this app in the system. They outlive the process, but no restart of the device. */
internal interface ReminderAlarms {
    /**
     * Replaces all alarms. Each of the [reminders], ordered by [Reminder.showFrom], gets one for that time, but only the
     * first few. [updateAt] is when to look at the plan and the schedule again before that.
     */
    fun set(reminders: List<Reminder>, updateAt: Instant?)
}

/** The reminders on screen. The system keeps them when the process ends. */
internal interface ReminderNotifications {
    fun shown(): List<Reminder>

    /**
     * Shows [reminder] as it is at [now], in the place of an earlier one of the same session.
     *
     * @param alert whether it may make a sound
     * @return `false` if the visitor does not allow notifications
     */
    fun show(reminder: Reminder, now: Instant, alert: Boolean): Boolean

    fun cancel(id: SessionId)
}

/** What has to be remembered about the reminders when the process ends. */
internal interface ReminderMemory {
    /** The [Reminder.appointment] of each reminder that the visitor has dismissed. */
    suspend fun dismissed(): Set<String>

    /** Remembers that the visitor has dismissed [reminder], and forgets those that were over [now]. */
    suspend fun dismiss(reminder: Reminder, now: Instant)
}
