package app.taktfahrplan

import android.app.Application
import app.taktfahrplan.core.data.DataContainer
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
}
