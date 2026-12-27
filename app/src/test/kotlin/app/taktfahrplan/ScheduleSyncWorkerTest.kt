package app.taktfahrplan

import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
class ScheduleSyncWorkerTest {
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
}
