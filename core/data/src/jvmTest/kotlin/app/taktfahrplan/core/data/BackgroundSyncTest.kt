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
import app.taktfahrplan.core.testing.setWatched
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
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

    private var metered = false

    private fun TestScope.sync() =
        BackgroundSync(ScheduleSync(schedule, backgroundScope, clock), schedule, plan, media, clock) { metered }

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

    /** Runs hourly, as the system does, from noon to noon, and returns when the schedule was loaded. */
    private suspend fun TestScope.loadsOfADay(): List<Duration> = (1..24).map { it.hours }.filter {
        clock.advanceBy(1.hours)
        val before = schedule.syncCount
        assertTrue(sync().run())
        schedule.syncCount > before
    }

    @Test
    fun run_freeNetwork_loadsTheScheduleEveryHour() = runTest {
        assertEquals((1..24).map { it.hours }, loadsOfADay())
    }

    /** From 03:00 to 08:00 nothing is loaded that costs. */
    @Test
    fun run_meteredNetwork_loadsTheScheduleLessOften() = runTest {
        metered = true
        // 15:00, 18:00, 21:00, midnight, 08:00 and 11:00
        assertEquals(listOf(3, 6, 9, 12, 20, 23).map { it.hours }, loadsOfADay())
    }

    @Test
    fun run_nightWithoutASchedule_loadsTheFirstOneAnywhere() = runTest {
        metered = true
        val empty = FakeScheduleRepository(clock = clock)
        goTo(CongressDay.Day1.end - 2.hours)

        BackgroundSync(ScheduleSync(empty, backgroundScope, clock), empty, plan, media, clock) { metered }.run()

        assertEquals(1, empty.syncCount)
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
    fun run_onlyWatchedSessions_doesNotAskForRecordings() = runTest {
        plan.setPick(talk.id, PickState.WatchLater)
        plan.setWatched(talk.id, true)
        goTo(talk.end + 1.hours)

        sync().run()

        assertEquals(0, media.recordingsRequests)
    }

    @Test
    fun run_recordingIsMissing_asksEveryThreeHours() = runTest {
        plan.setPick(talk.id, PickState.Going)
        goTo(talk.end + 1.hours)

        repeat(7) {
            sync().run()
            clock.advanceBy(1.hours)
        }

        assertEquals(3, media.recordingsRequests)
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
