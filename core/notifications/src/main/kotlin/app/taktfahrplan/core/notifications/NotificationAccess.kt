package app.taktfahrplan.core.notifications

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** What the visitor allows in the settings of the system. */
public data class NotificationState(
    /** Whether reminders can be shown at all. */
    val allowed: Boolean,
    /** Whether they can be Live Updates, or `null` if this Android version has none. */
    val liveUpdates: Boolean?,
    /** Whether the reminders are the only thing that keeps [allowed] from being true. */
    val onlyRemindersOff: Boolean = false,
)

/** A page about the notifications of this app in the settings of the system. */
public enum class NotificationPage { App, Reminders, LiveUpdates }

/** The notifications of this app as the system sees them. The app stores no copy. */
public interface NotificationAccess {
    public fun current(): NotificationState

    public fun open(page: NotificationPage)
}

internal class SystemNotificationAccess(private val context: Context) : NotificationAccess {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun current(): NotificationState = NotificationState(
        onlyRemindersOff = manager.areNotificationsEnabled() && !manager.isReminderChannelOn,
        allowed = manager.areNotificationsEnabled() && manager.isReminderChannelOn,
        liveUpdates = if (hasLiveUpdates) canPromote() else null,
    )

    /** The first Android 16 has the setting for it already, but does not know the request in a notification. */
    private val hasLiveUpdates: Boolean
        get() = Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1

    fun canPromote(): Boolean = NotificationManagerCompat.from(context).canPostPromotedNotifications()

    override fun open(page: NotificationPage) {
        // Not every device has every page, so each one falls back to the more general ones.
        for (intent in listOf(page.intent(), NotificationPage.App.intent(), appDetails())) {
            if (intent.opens()) return
        }
    }

    private fun NotificationPage.intent(): Intent = when (this) {
        NotificationPage.App -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        NotificationPage.Reminders ->
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, REMINDER_CHANNEL)
        NotificationPage.LiveUpdates ->
            if (Build.VERSION.SDK_INT >= 36) {
                Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            }
    }.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    private fun appDetails() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    private fun Intent.opens(): Boolean = try {
        context.startActivity(addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
