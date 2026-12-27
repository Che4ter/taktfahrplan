package app.taktfahrplan

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking

/** Stands in for [TaktfahrplanApplication], which opens native libraries that the host lacks. */
class TestApplication : Application(), AppContainerOwner {
    private var replaced: AppContainer? = null

    override var container: AppContainer
        get() = replaced ?: AppContainer(FakeDataContainer(), FakeClock()).also { replaced = it }
        set(value) {
            replaced = value
        }
}

private var process: Job = Job()

/** Ends what still runs in the background. The start of an application must not have to wait for it. */
internal fun endProcess() = runBlocking { process.cancelAndJoin() }

/** A container with real notifications, which reach only the system of the test. It ends the process of the last one. */
internal fun AppContainer(
    data: DataContainer,
    clock: FakeClock,
    updates: Updates = NoUpdates,
    context: Context = ApplicationProvider.getApplicationContext(),
): AppContainer {
    endProcess()
    process = SupervisorJob()
    val scope = CoroutineScope(process + Dispatchers.Unconfined)
    val notifications = NotificationsContainer(context, data, scope, clock, { eventIntent(context, it) }, { wayIntent(context, it) }) { planIntent(context) }
    return AppContainer(data, clock, notifications, widgetsOf(context, data, notifications, clock, scope), updates)
}
