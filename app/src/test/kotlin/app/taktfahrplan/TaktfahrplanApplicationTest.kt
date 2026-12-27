package app.taktfahrplan

import android.app.AlarmManager
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
@Config(application = TaktfahrplanApplicationTest.StartedApplication::class)
class TaktfahrplanApplicationTest {
    /** The real start on fake data, because the real data would open native libraries that the host lacks. */
    class StartedApplication : TaktfahrplanApplication() {
        private val clock = FakeClock()
        internal val talk = session("talk")

        override val container by lazy {
            AppContainer(FakeDataContainer(FakeScheduleRepository(listOf(talk), clock = clock), clock), clock, context = this)
        }

        override fun onCreate() {
            WorkManagerTestInitHelper.initializeTestWorkManager(this)
            super.onCreate()
        }
    }

    private val app = RuntimeEnvironment.getApplication() as StartedApplication

    @Test
    fun application_start_schedulesTheBackgroundSync() {
        val works = runBlocking {
            withTimeout(10.seconds) {
                WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow("schedule-sync").first { it.isNotEmpty() }
            }
        }

        assertEquals(1, works.size)
    }

    @Test
    fun application_start_keepsTheRemindersUpToDate() {
        ShadowAlarmManager.setAutoSchedule(false)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

        runBlocking {
            app.container.data.planRepository.setPick(app.talk.id, PickState.Going)
            withTimeoutOrNull(5.seconds) { while (reminderAlarms(alarms) == 0) delay(10.milliseconds) }
        }

        assertTrue("The reminders do not follow the plan", reminderAlarms(alarms) > 0)
    }

    /** Only those of the reminders, because the background work can set some of its own. */
    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private fun reminderAlarms(alarms: ShadowAlarmManager): Int = alarms.scheduledAlarms.count {
        val receiver = shadowOf(checkNotNull(it.operation)).savedIntent.component?.className
        receiver == "app.taktfahrplan.core.notifications.ReminderReceiver"
    }
}
