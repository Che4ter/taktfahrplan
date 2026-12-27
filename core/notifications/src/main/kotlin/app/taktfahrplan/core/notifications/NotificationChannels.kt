package app.taktfahrplan.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Has to stay as it is, because the choices of the visitor in the system settings belong to it. */
internal const val REMINDER_CHANNEL = "leave"
internal const val CHANGES_CHANNEL = "changes"
internal const val RECORDINGS_CHANNEL = "recordings"

/** Creates the channels, or gives them the names in the current language. */
internal fun NotificationManager.createChannels(context: Context) {
    // High, so that it shows up on its own and makes a sound. A reminder nobody notices is of no use.
    val leave = NotificationChannel(
        REMINDER_CHANNEL,
        context.getString(R.string.reminder_channel),
        NotificationManager.IMPORTANCE_HIGH,
    )
    // Otherwise it vibrates only while the ringer is off. Once the channel exists, the app cannot change this.
    leave.enableVibration(true)
    leave.description = context.getString(R.string.reminder_channel_description)
    // Low, because news about the plan can wait until the visitor looks at the phone anyway.
    val changes = NotificationChannel(
        CHANGES_CHANNEL,
        context.getString(R.string.changes_channel),
        NotificationManager.IMPORTANCE_LOW,
    )
    changes.description = context.getString(R.string.changes_channel_description)
    val recordings = NotificationChannel(
        RECORDINGS_CHANNEL,
        context.getString(R.string.recordings_channel),
        NotificationManager.IMPORTANCE_LOW,
    )
    recordings.description = context.getString(R.string.recordings_channel_description)
    createNotificationChannels(listOf(leave, changes, recordings))
}

/** Whether the visitor allows notifications at all and has left this [channel] on. */
internal fun NotificationManager.canShow(channel: String): Boolean =
    areNotificationsEnabled() && getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

/** Whether the visitor has left the reminders on in the system settings. */
internal val NotificationManager.isReminderChannelOn: Boolean
    get() = getNotificationChannel(REMINDER_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
