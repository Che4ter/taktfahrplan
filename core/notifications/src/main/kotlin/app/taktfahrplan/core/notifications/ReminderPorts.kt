package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.model.SessionId
import kotlin.time.Duration
import kotlin.time.Instant

/** The alarms of this app in the system. They outlive the process, but no restart of the device. */
internal interface ReminderAlarms {
    /**
     * Replaces all alarms. Each of the [reminders], ordered by [Reminder.showFrom], gets one for that time, but only the
     * first few. [updateAt] is when to look at the plan and the schedule again before that.
     */
    fun set(reminders: List<Reminder>, updateAt: Instant?)

    /** Adds one alarm for looking [at] a later time at what could not be read now. The next [set] takes it back. */
    fun retry(at: Instant)
}

/** The reminders on screen. The system keeps them when the process ends. */
internal interface ReminderNotifications {
    fun shown(): List<Reminder>

    /**
     * Shows [reminder] as it is at [now], in the place of an earlier one of the same session.
     *
     * @param alert whether it may make a sound
     * @param skipFailed whether to say that the session is still in the plan although the visitor wanted to skip it
     * @param scheduleFrom when the schedule was loaded, if that is so long ago that the visitor should know
     * @return `false` if the visitor does not allow notifications
     */
    fun show(reminder: Reminder, now: Instant, alert: Boolean, skipFailed: Boolean = false, scheduleFrom: Instant? = null): Boolean

    fun cancel(id: SessionId)
}

/** What has to be remembered about the reminders when the process ends. */
internal interface ReminderMemory {
    /** The [Reminder.appointment] of each reminder that the visitor has dismissed. */
    suspend fun dismissed(): Set<String>

    /** Remembers that the visitor has dismissed [reminder], and forgets those that were over [now]. */
    suspend fun dismiss(reminder: Reminder, now: Instant)

    /** The ways that the reminders followed from last, by [Reminder.appointment]. */
    suspend fun knownWays(): Map<String, KnownWay>

    /** How much earlier than others this device loads the schedule. It stays the same, and says nothing about the device. */
    suspend fun refreshOffset(): Duration

    /** Remembers these [ways] instead of the ones before. */
    suspend fun rememberWays(ways: Map<String, KnownWay>)
}

/** When to leave for a session, from where the visitor was last. */
internal data class KnownWay(val leaveAt: Instant, val isEstimate: Boolean)
