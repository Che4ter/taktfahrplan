package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlin.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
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
    private val schedule = FakeScheduleRepository(clock = clock)

    private fun TestScope.mediaSync(schedule: ScheduleRepository = this@MediaSyncTest.schedule) =
        MediaSync(media, schedule, backgroundScope, clock, afterStart = 20.seconds, StandardTestDispatcher(testScheduler))

    private fun TestScope.pass(minutes: Int) = passSeconds(minutes * 60)

    private fun TestScope.passSeconds(seconds: Int) = repeat(seconds) {
        clock.advanceBy(1.seconds)
        advanceTimeBy(1.seconds)
        runCurrent()
    }

    @Test
    fun keepCurrent_loadsAgainAsThingsGrowOld() = runTest {
        backgroundScope.launch { mediaSync().keepCurrent() }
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
        backgroundScope.launch { mediaSync().keepCurrent() }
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
        val sync = mediaSync()
        val before = backgroundScope.launch { sync.keepCurrent() }
        advanceTimeBy(1.seconds)
        before.cancel()
        backgroundScope.launch { sync.keepCurrent() }

        advanceTimeBy(10.seconds)
        assertEquals(1, media.streamsRequests)
    }

    @Test
    fun keepCurrent_streamedSessionStarts_asksOnceShortlyAfter() = runTest {
        media.serve(Media.Empty.copy(streams = mapOf(fork.id to StreamRoom("https://media.ccc.de", isStreaming = true, onAir = null))))
        val start = clock.now() + 2.minutes
        val sessions = listOf(
            session("a", start = start),
            session("b", start = start),
            session("elsewhere", start = start + 90.seconds).copy(roomId = null),
        )
        backgroundScope.launch { mediaSync(FakeScheduleRepository(sessions, clock = clock)).keepCurrent() }
        runCurrent()

        passSeconds(139)
        assertEquals(1, media.streamsRequests)
        passSeconds(1)
        assertEquals(2, media.streamsRequests)
        pass(minutes = 4)
        assertEquals(2, media.streamsRequests)
        pass(minutes = 2)
        assertEquals(3, media.streamsRequests)
    }

    @Test
    fun keepCurrent_oneServerIsSlow_doesNotHoldUpTheOther() = runTest {
        val slow = object : MediaRepository by media {
            override suspend fun refreshRecordings(maxAge: Duration) = awaitCancellation()
        }
        backgroundScope.launch { MediaSync(slow, schedule, backgroundScope, clock, mapping = StandardTestDispatcher(testScheduler)).keepCurrent() }

        pass(minutes = 7)

        assertEquals(2, media.streamsRequests)
    }
}
