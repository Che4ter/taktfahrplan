package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class BackgroundSyncTest {
    private val clock = FakeClock()
    private val talk = session("talk")
    private val schedule = FakeScheduleRepository(listOf(talk), clock = clock)
    private val plan = FakePlanRepository(schedule)
    private val media = FakeMediaRepository(clock = clock)
    private val congressEnd = CongressDay.Day4.end

    private fun TestScope.sync() =
        BackgroundSync(ScheduleSync(schedule, backgroundScope, clock), schedule, plan, media, clock)

    private fun goTo(instant: Instant) = clock.advanceBy(instant - clock.now())

    /** How many requests went out for the schedule, the streams and the recordings. */
    private val requests
        get() = listOf(schedule.syncCount, media.streamsRequests, media.recordingsRequests)

    @Test
    fun phase_overTime_getsSlowerAndEnds() {
        val phases = listOf(congressEnd - 1.seconds, congressEnd, congressEnd + 15.days, congressEnd + 16.days)
        val expected = listOf(
            BackgroundPhase.Congress,
            BackgroundPhase.Recordings,
            BackgroundPhase.Recordings,
            BackgroundPhase.Over,
        )
        assertEquals(expected, phases.map(BackgroundPhase::at))
        assertEquals(listOf(1.hours, 1.days, null), BackgroundPhase.entries.map { it.interval })
    }

    @Test
    fun run_congress_refreshesWhatHasGrownOld() = runTest {
        goTo(talk.start - 1.hours)

        assertTrue(sync().run())
        assertEquals(listOf(1, 1, 0), requests)

        assertTrue(sync().run())
        assertEquals(listOf(1, 1, 0), requests)
    }

    @Test
    fun run_emptyWatchList_doesNotAskForRecordings() = runTest {
        goTo(talk.end + 1.hours)

        sync().run()
        assertEquals(0, media.recordingsRequests)

        plan.setPick(talk.id, PickState.WatchLater)
        sync().run()
        assertEquals(1, media.recordingsRequests)
    }

    @Test
    fun run_recordingIsOut_doesNotAskAgain() = runTest {
        plan.setPick(talk.id, PickState.Going)
        media.serve(Media.Empty.copy(recordings = mapOf(talk.id to "https://media.ccc.de/v/talk")))
        goTo(talk.end + 1.hours)

        repeat(2) {
            sync().run()
            clock.advanceBy(1.hours)
        }

        assertEquals(1, media.recordingsRequests)
    }

    @Test
    fun run_afterTheCongress_onlyAsksForRecordings() = runTest {
        plan.setPick(talk.id, PickState.WatchLater)
        goTo(congressEnd + 1.minutes)

        assertTrue(sync().run())
        assertEquals(listOf(0, 0, 1), requests)

        goTo(congressEnd + 16.days)
        assertTrue(sync().run())
        assertEquals(listOf(0, 0, 1), requests)
    }

    @Test
    fun run_oneServerFails_stillAsksTheOthers() = runTest {
        plan.setPick(talk.id, PickState.WatchLater)
        goTo(talk.end + 1.hours)
        schedule.syncError = SyncError.Server

        assertFalse(sync().run())
        assertEquals(listOf(1, 1, 1), requests)

        schedule.syncError = null
        media.failing = true
        clock.advanceBy(10.minutes)
        assertFalse(sync().run())
    }
}
