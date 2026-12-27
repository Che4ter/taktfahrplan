package app.taktfahrplan.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Has to stay as it is, because the choices of the visitor in the system settings belong to it. */
internal const val REMINDER_CHANNEL = "leave_quiet"

/** The one up to 0.0.6. It made a sound, and an app cannot take that back. */
private const val LOUD_REMINDER_CHANNEL = "leave"

internal const val CHANGES_CHANNEL = "changes"
internal const val RECORDINGS_CHANNEL = "recordings"

/** Creates the channels, or gives them the names in the current language. */
internal fun NotificationManager.createChannels(context: Context) {
    deleteNotificationChannel(LOUD_REMINDER_CHANNEL)
    // High, so that it shows up on its own. A reminder nobody notices is of no use.
    val leave = NotificationChannel(
        REMINDER_CHANNEL,
        context.getString(R.string.reminder_channel),
        NotificationManager.IMPORTANCE_HIGH,
    )
    // Most visitors sit in a talk when it comes, so it only vibrates. Whoever wants a sound can choose one in the system
    // settings. Once the channel exists, the app cannot change this.
    leave.setSound(null, null)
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
