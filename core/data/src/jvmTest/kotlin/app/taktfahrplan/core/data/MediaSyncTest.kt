package app.taktfahrplan.core.data

import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class MediaSyncTest {
    private val clock = FakeClock()
    private val media = FakeMediaRepository(clock = clock)

    private fun TestScope.pass(minutes: Int) = repeat(minutes) {
        clock.advanceBy(1.minutes)
        advanceTimeBy(1.minutes)
        runCurrent()
    }

    @Test
    fun keepCurrent_loadsAgainAsThingsGrowOld() = runTest {
        backgroundScope.launch { MediaSync(media, backgroundScope).keepCurrent() }
        runCurrent()
        assertEquals(1 to 1, media.streamsRequests to media.recordingsRequests)

        pass(minutes = 6)
        assertEquals(2 to 1, media.streamsRequests to media.recordingsRequests)
        pass(minutes = 25)
        assertEquals(2, media.recordingsRequests)
    }

    @Test
    fun keepCurrent_failed_triesAgainAfterAMinute() = runTest {
        media.failing = true
        backgroundScope.launch { MediaSync(media, backgroundScope).keepCurrent() }
        runCurrent()
        media.failing = false

        pass(minutes = 1)
        assertEquals(2, media.streamsRequests)
        pass(minutes = 1)
        assertEquals(2, media.streamsRequests)
    }

    @Test
    fun keepCurrent_screenRotated_makesNoSecondRequest() = runTest {
        media.refreshDuration = 2.seconds
        val sync = MediaSync(media, backgroundScope)
        val before = backgroundScope.launch { sync.keepCurrent() }
        advanceTimeBy(1.seconds)
        before.cancel()
        backgroundScope.launch { sync.keepCurrent() }

        advanceTimeBy(10.seconds)
        assertEquals(1, media.streamsRequests)
    }
}
