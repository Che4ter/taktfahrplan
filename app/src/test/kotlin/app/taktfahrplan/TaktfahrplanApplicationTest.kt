package app.taktfahrplan

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.AlarmManager
import android.app.NotificationManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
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
import org.junit.After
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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The start of a process without any screen, as an alarm or a restart of the device causes it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TaktfahrplanApplicationTest.StartedApplication::class)
class TaktfahrplanApplicationTest {
    /** The real start on fake data, because the real data would open native libraries that the host lacks. */
    class StartedApplication : TaktfahrplanApplication() {
        internal val clock = FakeClock()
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

    @After
    fun tearDown() = endProcess()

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
            waitUntil { reminderAlarms(alarms) > 0 }
        }

        assertTrue("The reminders do not follow the plan", reminderAlarms(alarms) > 0)
    }

    @Test
    fun application_backInTheForeground_showsWhatIsDue() {
        ShadowAlarmManager.setAutoSchedule(false)
        shadowOf(app).grantPermissions(POST_NOTIFICATIONS)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val manager = app.getSystemService(NotificationManager::class.java)
        // Directly, because all tests share the owner, and it still counts the screens that others have left open.
        val process = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        runBlocking {
            app.container.data.planRepository.setPick(app.talk.id, PickState.Going)
            waitUntil { reminderAlarms(alarms) > 0 }
        }
        app.clock.advanceBy(app.talk.start - 5.minutes - app.clock.now())
        assertEquals(0, manager.activeNotifications.size)

        process.handleLifecycleEvent(Lifecycle.Event.ON_START)

        runBlocking { waitUntil { manager.activeNotifications.isNotEmpty() } }
        assertEquals(1, manager.activeNotifications.size)
    }

    private suspend fun waitUntil(isDone: () -> Boolean) {
        withTimeoutOrNull(5.seconds) { while (!isDone()) delay(10.milliseconds) }
    }

    /** Only those of the reminders, because the background work can set some of its own. */
    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private fun reminderAlarms(alarms: ShadowAlarmManager): Int = alarms.scheduledAlarms.count {
        val receiver = shadowOf(checkNotNull(it.operation)).savedIntent.component?.className
        receiver == "app.taktfahrplan.core.notifications.ReminderReceiver"
    }
}
