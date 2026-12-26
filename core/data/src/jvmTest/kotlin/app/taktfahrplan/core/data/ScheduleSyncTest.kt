package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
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

    @Test
    fun start_clockSetBack_syncs() = runTest {
        clock.advanceBy((-1).minutes)

        start(ScheduleSync(loaded, backgroundScope, clock))

        assertEquals(1, loaded.syncCount)
    }
}
