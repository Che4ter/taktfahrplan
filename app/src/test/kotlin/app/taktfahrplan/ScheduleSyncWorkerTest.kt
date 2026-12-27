package app.taktfahrplan

import android.app.AlarmManager
import android.app.NotificationManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
class ScheduleSyncWorkerTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application: TestApplication = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock()
    private val schedule = FakeScheduleRepository(clock = clock)
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        application.container = AppContainer(FakeDataContainer(schedule, clock), clock)
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
        workManager = WorkManager.getInstance(application)
    }

    private val works: List<WorkInfo>
        get() = workManager.getWorkInfosForUniqueWork("schedule-sync").get().filterNot { it.state.isFinished }

    private val interval: Duration?
        get() = works.single().periodicityInfo?.repeatIntervalMillis?.milliseconds

    private fun scheduleSync(now: Instant = clock.now(), version: Long = 1) = runBlocking { application.scheduleSync(now, version) }

    private fun run(attempt: Int = 0): Result = runBlocking {
        TestListenableWorkerBuilder<ScheduleSyncWorker>(application, runAttemptCount = attempt).build().doWork()
    }

    @Test
    fun scheduleSync_everyStart_keepsOneHourlyWork() {
        scheduleSync()
        val first = works.single()
        scheduleSync(clock.now() + 10.minutes)

        assertEquals(first.id, works.single().id)
        assertEquals(0, works.single().generation)
        assertEquals(1.hours, interval)
        assertEquals(1.hours, first.initialDelayMillis.milliseconds)
        assertEquals(NetworkType.CONNECTED, first.constraints.requiredNetworkType)
    }

    @Test
    fun scheduleSync_updatedApp_replacesTheWorkOnce() {
        scheduleSync(version = 1)
        val id = works.single().id

        repeat(2) { scheduleSync(version = 2) }

        assertEquals(id, works.single().id)
        assertEquals(1, works.single().generation)
    }

    @Test
    fun worker_schedule_isLoaded() {
        schedule.serve(congressSessions())

        assertEquals(Result.success(), run())
        assertEquals(1, schedule.syncCount)
    }

    @Test
    fun worker_noNetwork_triesAgainButNotForever() {
        schedule.syncError = SyncError.Offline

        assertEquals(listOf(Result.retry(), Result.retry(), Result.success()), (0..2).map(::run))
    }

    @Test
    fun worker_afterTheCongress_runsDailyAndThenNeverAgain() {
        scheduleSync()
        val id = works.single().id
        clock.advanceBy(CongressDay.Day4.end - clock.now())

        run()
        assertEquals(id, works.single().id)
        assertEquals(1.days, interval)
        assertEquals(0, schedule.syncCount)

        clock.advanceBy(16.days)
        run()
        assertEquals(emptyList<WorkInfo>(), works)

        scheduleSync()
        assertEquals(emptyList<WorkInfo>(), works)
    }

    @Test
    fun worker_changedPlan_isAnnouncedOnce() {
        val news = application.container.data.planNews as FakePlanNewsRepository
        news.report(listOf(UnseenChange(PlanChange.Cancelled(SessionId("a"), "Hacking trains"), oldRoom = null)))
        val manager = application.getSystemService(NotificationManager::class.java)

        run()
        assertEquals(1, manager.activeNotifications.size)

        manager.cancelAll()
        run()
        assertEquals(0, manager.activeNotifications.size)
    }

    /** The app is closed, so nothing but the worker looks at the plan. */
    @Test
    fun worker_sessionMovedEarlier_movesTheAlarm() {
        val alarms = shadowOf(application.getSystemService(AlarmManager::class.java))
        fun reminders() = alarms.scheduledAlarms.map { it.triggerAtMs }.max()
        val talk = pickedTalk()
        runBlocking { application.container.notifications.reminders.reschedule() }
        assertEquals((talk.start - 10.minutes).toEpochMilliseconds(), reminders())

        val earlier = talk.copy(start = talk.start - 1.hours, end = talk.end - 1.hours)
        schedule.serve(listOf(earlier))
        run()

        assertEquals((earlier.start - 10.minutes).toEpochMilliseconds(), reminders())
    }

    @Test
    fun worker_sessionMovedToNow_showsOnlyTheReminder() {
        val talk = pickedTalk()
        val length = talk.end - talk.start
        val soon = clock.now() + 5.minutes
        schedule.serve(listOf(talk.copy(start = soon, end = soon + length)))
        val move = PlanChange.Moved(talk.id, talk.title, talk.start, talk.end, soon, soon + length, place = null)
        (application.container.data.planNews as FakePlanNewsRepository).report(listOf(UnseenChange(move, oldRoom = null)))

        run()

        val manager = application.getSystemService(NotificationManager::class.java)
        assertEquals(listOf(talk.title), manager.activeNotifications.map { it.notification.extras.getString("android.title") })
    }

    private fun pickedTalk(): Session {
        ShadowAlarmManager.setAutoSchedule(false)
        val talk = session("talk", title = "Hacking trains").let {
            it.copy(start = clock.now() + 5.hours, end = clock.now() + 6.hours)
        }
        schedule.serve(listOf(talk))
        runBlocking {
            schedule.sync()
            application.container.data.planRepository.setPick(talk.id, PickState.Going)
        }
        // The schedule has to be old enough for the worker.
        clock.advanceBy(1.hours)
        return talk
    }

    @Test
    fun planIntent_ofTheNotification_opensMyDay() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, planIntent(application)).setup()

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(isScreen("My day")).fetchSemanticsNodes().isNotEmpty() }
        activity.pause().stop().destroy()
    }
}
