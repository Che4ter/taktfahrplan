package app.taktfahrplan.core.notifications

/** Sees to it that the reminders to leave come when the current plan needs them. */
public interface ReminderScheduler {
    /**
     * Works out all reminders again: sets and removes their alarms, and shows or takes back what is due now.
     *
     * It is called on its own whenever the plan, the schedule, the position or the settings change. While the plan or
     * the schedule cannot be read, everything stays as it was.
     */
    public suspend fun reschedule()
}
