package app.taktfahrplan

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.core.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Open, so that a test can start it with data in memory. */
open class TaktfahrplanApplication : Application(), AppContainerOwner {
    /** For work that no screen owns. It ends with the process. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val container: AppContainer by lazy {
        val clock = ScreenClock()
        val data = DataContainer(this, applicationScope, clock)
        AppContainer(data, clock, NotificationsContainer(this, data, applicationScope, clock) { eventIntent(this, it) })
    }

    override fun onCreate() {
        super.onCreate()
        // The process counts as started while any activity is visible, so a rotation is no new start.
        ProcessLifecycleOwner.get().lifecycle.addObserver(SyncInForeground { container.data.scheduleSync })
        ProcessLifecycleOwner.get().lifecycle.addObserver(RemindInForeground(applicationScope) { notifications.reminders })
        // Also without any screen, because an alarm can be what starts the process.
        notifications.start()
    }
}

/** Updates the schedule each time the app comes to the foreground, but not when a worker starts the process. */
internal class SyncInForeground(private val sync: () -> ScheduleSync) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) = sync().start()
}

/** Shows what is due when the visitor comes back, for example from allowing notifications in the system settings. */
internal class RemindInForeground(
    private val scope: CoroutineScope,
    private val reminders: () -> ReminderScheduler,
) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) {
        scope.launch { reminders().reschedule() }
    }
}
