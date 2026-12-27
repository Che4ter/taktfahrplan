package app.taktfahrplan

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.ScreenClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class TaktfahrplanApplication : Application(), AppContainerOwner {
    /** For work that no screen owns. It ends with the process. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val container: AppContainer by lazy {
        val clock = ScreenClock()
        AppContainer(DataContainer(this, applicationScope, clock), clock)
    }

    override fun onCreate() {
        super.onCreate()
        // The process counts as started while any activity is visible, so a rotation is no new start.
        ProcessLifecycleOwner.get().lifecycle.addObserver(SyncInForeground { container.data.scheduleSync })
    }
}

/** Updates the schedule each time the app comes to the foreground, but not when a worker starts the process. */
internal class SyncInForeground(private val sync: () -> ScheduleSync) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) = sync().start()
}
