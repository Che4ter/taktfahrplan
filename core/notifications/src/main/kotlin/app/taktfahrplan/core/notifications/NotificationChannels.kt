package app.taktfahrplan.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Has to stay as it is, because the choices of the visitor in the system settings belong to it. */
internal const val REMINDER_CHANNEL = "leave"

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
    createNotificationChannel(leave)
}

/** Whether the visitor has left the reminders on in the system settings. */
internal val NotificationManager.isReminderChannelOn: Boolean
    get() = getNotificationChannel(REMINDER_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
