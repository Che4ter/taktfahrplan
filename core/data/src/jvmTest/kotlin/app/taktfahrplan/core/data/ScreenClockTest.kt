package app.taktfahrplan.core.data

import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class ScreenClockTest {
    @Test
    fun everyMinute_startedWithinAMinute_followsTheMinutes() = runTest {
        val clock = FakeClock(Instant.parse("2026-12-27T11:00:20Z"))
        val times = mutableListOf<Instant>()
        backgroundScope.launch { clock.everyMinute().collect(times::add) }
        runCurrent()
        assertEquals(1, times.size)

        advanceTimeBy(39.seconds)
        runCurrent()
        assertEquals(1, times.size)

        clock.advanceBy(40.seconds)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(Instant.parse("2026-12-27T11:01:00Z"), times.last())

        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(3, times.size)
    }

    /** While the phone slept, its clock went on but the timer of the flow did not. */
    @Test
    fun everyMinute_visibleAfterSleep_readsTheClockAtOnce() = runTest {
        val clock = FakeClock(Instant.parse("2026-12-27T11:00:20Z"))
        val times = mutableListOf<Instant>()
        backgroundScope.launch { clock.everyMinute().collect(times::add) }
        runCurrent()

        clock.advanceBy(50.minutes)
        clock.onAppVisible()
        runCurrent()
        assertEquals(Instant.parse("2026-12-27T11:50:20Z"), times.last())

        // From here on it follows the minutes of the new time.
        clock.advanceBy(40.seconds)
        advanceTimeBy(40.seconds)
        runCurrent()
        assertEquals(Instant.parse("2026-12-27T11:51:00Z"), times.last())
        assertEquals(3, times.size)
    }

    @Test
    fun everyMinute_visibleAfterTheClockWasSetBack_readsTheClockAtOnce() = runTest {
        val clock = FakeClock(Instant.parse("2026-12-27T11:00:20Z"))
        val times = mutableListOf<Instant>()
        backgroundScope.launch { clock.everyMinute().collect(times::add) }
        runCurrent()

        clock.advanceBy((-30).minutes)
        clock.onAppVisible()
        runCurrent()

        assertEquals(Instant.parse("2026-12-27T10:30:20Z"), times.last())
    }
}
