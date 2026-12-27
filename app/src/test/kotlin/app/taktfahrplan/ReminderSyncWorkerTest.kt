package app.taktfahrplan

import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
class ReminderSyncWorkerTest {
    private val application: TestApplication = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock()
    private val talk = session("talk").let { it.copy(start = clock.now() + 5.hours, end = clock.now() + 6.hours) }
    private val schedule = FakeScheduleRepository(listOf(talk), clock = clock)
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        ShadowAlarmManager.setAutoSchedule(false)
        application.container = AppContainer(FakeDataContainer(schedule, clock), clock)
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
        workManager = WorkManager.getInstance(application)
    }

    private val works: List<WorkInfo>
        get() = workManager.getWorkInfosForUniqueWork("reminder-sync").get()

    private fun run(attempt: Int = 0): Result = runBlocking {
        TestListenableWorkerBuilder<ReminderSyncWorker>(application, inputDataFor(currentFor = 5.minutes), runAttemptCount = attempt)
            .build().doWork()
    }

    @Test
    fun syncForReminder_severalAlarms_waitForTheNetworkOnce() {
        application.syncForReminder(currentFor = 5.minutes)
        val first = works.single()
        application.syncForReminder(currentFor = 10.minutes)

        assertEquals(first.id, works.single().id)
        assertEquals(WorkInfo.State.ENQUEUED, first.state)
        assertEquals(NetworkType.CONNECTED, first.constraints.requiredNetworkType)
    }

    @Test
    fun worker_sessionMovedEarlier_movesTheReminder() {
        runBlocking { application.container.data.planRepository.setPick(talk.id, PickState.Going) }
        clock.advanceBy(6.minutes)
        val earlier = talk.copy(start = talk.start - 1.hours, end = talk.end - 1.hours)
        schedule.serve(listOf(earlier))

        assertEquals(Result.success(), run())

        val alarms = shadowOf(application.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals((earlier.start - 10.minutes).toEpochMilliseconds(), alarms.maxOf { it.triggerAtMs })
    }

    @Test
    fun worker_receiverHasLoadedTheSchedule_asksNoServer() {
        clock.advanceBy(4.minutes)

        assertEquals(Result.success(), run())
        assertEquals(0, schedule.syncCount)
    }

    @Test
    fun worker_networkIsBad_triesAgainButNotForever() {
        clock.advanceBy(1.hours)
        schedule.syncError = SyncError.Offline

        assertEquals(listOf(Result.retry(), Result.retry(), Result.success()), (0..2).map { run(it) })
    }
}
