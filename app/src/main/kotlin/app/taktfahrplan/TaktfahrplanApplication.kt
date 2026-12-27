package app.taktfahrplan

import android.app.Application
import android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.core.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Open, so that a test can start it with data in memory. */
open class TaktfahrplanApplication : Application(), AppContainerOwner, Configuration.Provider {
    /** For work that no screen owns. It ends with the process. */
    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + backgroundFailures { applicationInfo.flags and FLAG_DEBUGGABLE != 0 },
    )

    /** Without the handler, the library ends the app if it cannot open its database. The next start tries again. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setInitializationExceptionHandler(::logFailure).build()

    override val container: AppContainer by lazy {
        val clock = ScreenClock()
        val data = DataContainer(this, applicationScope, clock)
        val notifications = NotificationsContainer(
            context = this,
            data = data,
            scope = applicationScope,
            clock = clock,
            openEvent = { eventIntent(this, it) },
            showWay = { wayIntent(this, it) },
            requestSync = ::syncForReminder,
            openPlan = { planIntent(this) },
        )
        val widgets = widgetsOf(this, data, notifications, clock, applicationScope)
        AppContainer(data, clock, notifications, widgets, updatesOf(this, applicationScope))
    }

    override fun onCreate() {
        super.onCreate()
        // It reads its database, which the main thread need not wait for.
        applicationScope.launch { scheduleSync(container.clock.now()) }
        ProcessLifecycleOwner.get().lifecycle.addObserver(RemindInForeground(applicationScope) { notifications.reminders })
        ProcessLifecycleOwner.get().lifecycle.addObserver(UpdatesInForeground { container.updates })
        // Also without any screen, because an alarm can be what starts the process.
        notifications.start()
        widgets.start()
    }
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

/** Looks for a new version of the app at the same moments, but never while only a worker runs. */
internal class UpdatesInForeground(private val updates: () -> Updates) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) = updates().onForeground()
}
