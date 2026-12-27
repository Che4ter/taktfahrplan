package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
class ScheduleSyncTest {
    private val clock = FakeClock()
    private val loaded = FakeScheduleRepository(listOf(session("a")), clock = clock)

    private fun TestScope.start(sync: ScheduleSync) {
        sync.start()
        runCurrent()
    }

    @Test
    fun start_neverSynced_syncs() = runTest {
        val empty = FakeScheduleRepository(clock = clock)

        start(ScheduleSync(empty, backgroundScope, clock))

        assertEquals(1, empty.syncCount)
    }

    @Test
    fun start_freshCache_doesNotSync() = runTest {
        clock.advanceBy(15.minutes)

        start(ScheduleSync(loaded, backgroundScope, clock))

        assertEquals(0, loaded.syncCount)
    }

    @Test
    fun start_cacheOlderThanFifteenMinutes_syncs() = runTest {
        val sync = ScheduleSync(loaded, backgroundScope, clock)
        clock.advanceBy(15.minutes + 1.seconds)

        start(sync)
        assertEquals(1, loaded.syncCount)

        start(sync)
        assertEquals(1, loaded.syncCount)

        clock.advanceBy(16.minutes)
        start(sync)
        assertEquals(2, loaded.syncCount)
    }

    @Test
    fun start_lastSyncFailed_syncsAgain() = runTest {
        val sync = ScheduleSync(loaded, backgroundScope, clock)
        clock.advanceBy(16.minutes)
        loaded.syncError = SyncError.Offline

        start(sync)
        start(sync)

        assertEquals(2, loaded.syncCount)
    }

    private fun TestScope.advanceBothBy(time: Duration) {
        clock.advanceBy(time)
        advanceTimeBy(time)
        runCurrent()
    }

    @Test
    fun keepCurrent_appStaysOpen_syncsWheneverTheScheduleIsOld() = runTest {
        backgroundScope.launch { ScheduleSync(loaded, backgroundScope, clock).keepCurrent() }
        runCurrent()

        advanceBothBy(15.minutes)
        assertEquals(0, loaded.syncCount)
        advanceBothBy(1.minutes)
        assertEquals(1, loaded.syncCount)

        advanceBothBy(10.minutes)
        loaded.sync()
        advanceBothBy(14.minutes)
        assertEquals(2, loaded.syncCount)
        advanceBothBy(2.minutes)
        assertEquals(3, loaded.syncCount)
    }

    @Test
    fun keepCurrent_meteredNetwork_syncsHalfAsOften() = runTest {
        val sync = ScheduleSync(loaded, backgroundScope, clock) { true }
        backgroundScope.launch { sync.keepCurrent() }

        advanceBothBy(29.minutes)
        start(sync)
        assertEquals(0, loaded.syncCount)
        advanceBothBy(2.minutes)
        assertEquals(1, loaded.syncCount)
    }

    /** What starts the app syncs already, and a server in trouble needs a pause that grows. */
    @Test
    fun keepCurrent_syncsFail_waitsLongerEachTime() = runTest {
        loaded.syncError = SyncError.Server
        clock.advanceBy(16.minutes)
        val sync = ScheduleSync(loaded, backgroundScope, clock)
        sync.start()
        val screen = backgroundScope.launch { sync.keepCurrent() }
        runCurrent()

        val attempts = (0..40).filter {
            val before = if (it == 0) 0 else loaded.syncCount
            if (it > 0) advanceBothBy(1.minutes)
            loaded.syncCount > before
        }
        assertEquals(listOf(0, 1, 3, 8, 23, 38), attempts)

        loaded.syncError = null
        advanceBothBy(13.minutes)
        assertEquals(7, loaded.syncCount)
        loaded.syncError = SyncError.Offline
        advanceBothBy(15.minutes + 2.seconds)
        assertEquals(8, loaded.syncCount)
        advanceBothBy(1.minutes)
        assertEquals(9, loaded.syncCount)

        screen.cancel()
        advanceBothBy(60.minutes)
        assertEquals(9, loaded.syncCount)
    }

    /** The visitor can pull to refresh in vain although the schedule is current. */
    @Test
    fun keepCurrent_failureWithACurrentSchedule_waitsUntilItIsOld() = runTest {
        backgroundScope.launch { ScheduleSync(loaded, backgroundScope, clock).keepCurrent() }
        loaded.syncError = SyncError.Offline
        loaded.sync()

        advanceBothBy(15.minutes)
        assertEquals(1, loaded.syncCount)
        advanceBothBy(2.seconds)
        assertEquals(2, loaded.syncCount)
    }

    /** Without a schedule there is nothing else to look at. */
    @Test
    fun keepCurrent_firstStartOffline_loadsAMinuteAfterTheNetworkIsBack() = runTest {
        val empty = FakeScheduleRepository(clock = clock).apply { syncError = SyncError.Offline }
        val sync = ScheduleSync(empty, backgroundScope, clock)
        sync.start()
        backgroundScope.launch { sync.keepCurrent() }
        repeat(9) { advanceBothBy(1.minutes) }

        empty.syncError = null
        empty.serve(listOf(session("a")))
        advanceBothBy(1.minutes + 1.seconds)

        assertEquals(clock.now(), empty.syncState.first().lastSuccess)
    }

    @Test
    fun keepCurrent_firstStartServerInTrouble_waitsLongerEachTime() = runTest {
        val empty = FakeScheduleRepository(clock = clock).apply { syncError = SyncError.Server }
        val sync = ScheduleSync(empty, backgroundScope, clock)
        sync.start()
        backgroundScope.launch { sync.keepCurrent() }

        repeat(9) { advanceBothBy(1.minutes) }

        assertEquals(4, empty.syncCount)
    }

    @Test
    fun keepCurrent_firstStartOfflineOrSlow_triesEveryMinute() = runTest {
        val empty = FakeScheduleRepository(clock = clock).apply { syncError = SyncError.Offline }
        empty.sync()
        backgroundScope.launch { ScheduleSync(empty, backgroundScope, clock).keepCurrent() }

        advanceBothBy(1.minutes + 1.seconds)
        assertEquals(2, empty.syncCount)
        empty.syncError = SyncError.Slow
        advanceBothBy(2.minutes)
        assertEquals(4, empty.syncCount)
        empty.syncError = SyncError.Server
        advanceBothBy(1.minutes)
        assertEquals(5, empty.syncCount)
        advanceBothBy(10.minutes)
        assertEquals(5, empty.syncCount)
    }

    /** The system can have cut off the connection of an attempt in the background. */
    @Test
    fun start_failingAttemptFromBefore_triesItself() = runTest {
        clock.advanceBy(1.hours)
        loaded.syncDuration = 30.seconds
        loaded.syncError = SyncError.Offline
        val sync = ScheduleSync(loaded, backgroundScope, clock)
        backgroundScope.launch { sync.syncIfOutdated() }
        advanceTimeBy(10.seconds)

        sync.start()
        advanceTimeBy(21.seconds)
        assertEquals(2, loaded.syncCount)
        advanceTimeBy(5.minutes)
        assertEquals(2, loaded.syncCount)
    }

    @Test
    fun start_clockSetBack_syncs() = runTest {
        clock.advanceBy((-1).minutes)

        start(ScheduleSync(loaded, backgroundScope, clock))

        assertEquals(1, loaded.syncCount)
    }
}
