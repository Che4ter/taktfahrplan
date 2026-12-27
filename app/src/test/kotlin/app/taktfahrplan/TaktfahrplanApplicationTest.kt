package app.taktfahrplan

import android.app.AlarmManager
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The start of a process without any screen, as an alarm or a restart of the device causes it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = StartedApplication::class)
class TaktfahrplanApplicationTest {
    @Test
    fun onCreate_withoutAnyScreen_keepsTheRemindersUpToDate() {
        ShadowAlarmManager.setAutoSchedule(false)
        val app = RuntimeEnvironment.getApplication() as StartedApplication
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(0, alarms.scheduledAlarms.size)

        runBlocking {
            app.container.data.planRepository.setPick(app.talk.id, PickState.Going)
            withTimeoutOrNull(5.seconds) { while (alarms.scheduledAlarms.isEmpty()) delay(10.milliseconds) }
        }

        assertTrue("The reminders do not follow the plan", alarms.scheduledAlarms.isNotEmpty())
    }
}

/** The real application, except for the data, which would open native libraries that the host lacks. */
internal class StartedApplication : TaktfahrplanApplication() {
    private val clock = FakeClock()
    val talk = session("talk")

    override val container by lazy {
        val data = FakeDataContainer(FakeScheduleRepository(listOf(talk), clock = clock), clock)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        AppContainer(data, clock, NotificationsContainer(this, data, scope, clock) { eventIntent(this, it) })
    }
}
