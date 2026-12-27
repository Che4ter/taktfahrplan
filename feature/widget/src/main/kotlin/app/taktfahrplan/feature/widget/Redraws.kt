package app.taktfahrplan.feature.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val ACTION_REDRAW = "app.taktfahrplan.REDRAW_WIDGET"

/** The shortest that the system accepts. */
private val window = 10.minutes

/** Everything that wakes [RedrawReceiver]. */
internal class Redraws(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun enable() = setState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

    fun disable() {
        at(null)
        setState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
    }

    /**
     * Has the widgets drawn soon after [time], and no more at the time from before. The alarm does not wake the phone,
     * because nobody sees the widget while it sleeps.
     */
    fun at(time: Instant?) {
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, RedrawReceiver::class.java).setAction(ACTION_REDRAW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (time == null) {
            alarms.cancel(intent)
        } else {
            alarms.setWindow(AlarmManager.RTC, time.toEpochMilliseconds(), window.inWholeMilliseconds, intent)
        }
    }

    private fun setState(state: Int) = context.packageManager.setComponentEnabledSetting(
        ComponentName(context, RedrawReceiver::class.java),
        state,
        PackageManager.DONT_KILL_APP,
    )
}

/** Draws the widgets again when it is time, and in another language. */
internal class RedrawReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in reasons) return
        val pending = goAsync()
        context.widgets.launchRefresh().invokeOnCompletion { pending.finish() }
    }

    private companion object {
        val reasons = setOf(ACTION_REDRAW, Intent.ACTION_LOCALE_CHANGED)
    }
}
