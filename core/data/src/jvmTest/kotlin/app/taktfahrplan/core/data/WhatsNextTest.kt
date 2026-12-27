package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.NextUp
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class) // reason: control of virtual time has no stable API
class WhatsNextTest {
    private val here = Room(RoomId("here"), "Here", Hall.A4, point = null)
    private val near = Room(RoomId("near"), "Near", Hall.A4, point = null)
    private val far = Room(RoomId("far"), "Far", Hall.B7, point = null)

    /** Was added after the walking times were measured. */
    private val added = Room(RoomId("added"), "Added", Hall.B7, point = null)
    private val measured = MeasuredWalks(
        minutes = mapOf(here.id to mapOf(near.id to 2, far.id to 20)),
        halls = mapOf(here.id to here.hall, near.id to near.hall, far.id to far.hall),
    )

    private val inNear = session("near", start = noon + 1.hours).copy(roomId = near.id)
    private val inFar = session("far", start = noon + 65.minutes).copy(roomId = far.id)
    private val inAdded = session("added", start = noon + 65.minutes).copy(roomId = added.id)

    private val clock = FakeClock(noon)
    private val schedule =
        FakeScheduleRepository(listOf(inNear, inFar, inAdded), listOf(here, near, far, added).associateBy { it.id }, clock)
    private val plan = FakePlanRepository(schedule)
    private val position = FakePositionRepository(clock)

    private fun TestScope.whatsNext(position: PositionRepository = this@WhatsNextTest.position) =
        WhatsNext(plan, schedule, position, clock, StandardTestDispatcher(testScheduler)) { measured }

    private suspend fun plan(vararg sessions: Session) = sessions.forEach { plan.setPick(it.id, PickState.Going) }

    private val NextUp?.id: String?
        get() = (this?.item as? PlanItem.Picked)?.session?.id?.value

    @Test
    fun next_overlapNeedsTheEarlierDeparture_isTheLaterOne() = runTest {
        plan(inNear, inFar)
        assertEquals("near", whatsNext().moments.first().next.id)

        position.setRoom(here.id)

        assertEquals("far", whatsNext().moments.first().next.id)
    }

    @Test
    fun next_roomAddedSinceTheTimesWereMeasured_hasAnEstimate() = runTest {
        plan(inAdded)
        position.setRoom(here.id)

        val next = whatsNext().moments.first().next

        assertEquals("added" to true, next.id to next?.isWalkEstimate)
        assertEquals(22.minutes, next?.walk)
    }

    @Test
    fun next_ownEntry_counts() = runTest {
        val lunch = PlanItem.Own(0, "Lunch", noon + 30.minutes, noon + 45.minutes)
        plan.saveOwn(lunch)
        plan(inNear)

        assertEquals("Lunch", (whatsNext().moments.first().next?.item as? PlanItem.Own)?.title)
    }

    @Test
    fun next_nothingLeftToday_isLater() = runTest {
        plan.saveOwn(PlanItem.Own(0, "Breakfast", noon + 22.hours, noon + 23.hours))

        val evening = whatsNext().moments.first()
        assertNull(evening.next)
        assertEquals(noon + 22.hours, evening.later?.leaveAt)

        clock.advanceBy(18.hours)
        val morning = whatsNext().moments.first()
        assertNull(morning.later)
        assertEquals(noon + 22.hours, morning.next?.leaveAt)
    }

    @Test
    fun moments_planRoomAndMinute_areFollowed() = runTest {
        val seen = mutableListOf<Moment>()
        backgroundScope.launch { whatsNext().moments.toList(seen) }
        runCurrent()
        assertNull(seen.last().next)

        plan(inNear, inFar)
        runCurrent()
        assertEquals("near", seen.last().next.id)

        position.setRoom(here.id)
        runCurrent()
        assertEquals("far", seen.last().next.id)

        clock.advanceBy(1.minutes)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(noon + 1.minutes, seen.last().now)
    }

    @Test
    fun moments_positionExpires_isNeverThereAtTheNewTime() = runTest {
        plan(inNear, inFar)
        val expiring = object : PositionRepository by position {
            override val position = clock.everyMinute().map { now ->
                Position(here.id, PositionSource.Manual, precisionMeters = null).takeIf { now < noon + 1.minutes }
            }
        }
        val seen = mutableListOf<Moment>()
        backgroundScope.launch { whatsNext(expiring).moments.toList(seen) }
        runCurrent()
        assertEquals("far", seen.last().next.id)

        clock.advanceBy(1.minutes)
        advanceTimeBy(1.minutes)
        runCurrent()

        assertEquals(setOf(null), seen.filter { it.now > noon }.map { it.outlook.room }.toSet())
        assertEquals("near", seen.last().next.id)
    }

    @Test
    fun outlook_planUnreadable_saysSo() = runTest {
        plan(inNear)
        plan.unreadable = true
        assertFalse(whatsNext().outlook.first().isPlanRead)
        assertEquals(emptyList(), whatsNext().outlook.first().plannedAhead(noon))

        plan.unreadable = false
        assertTrue(whatsNext().outlook.first().isPlanRead)
        assertEquals(listOf("near"), whatsNext().outlook.first().plannedAhead(noon).map { it.id })
    }

    @Test
    fun outlook_minutePasses_isNotNew() = runTest {
        val seen = mutableListOf<Outlook>()
        backgroundScope.launch { whatsNext().outlook.toList(seen) }
        runCurrent()

        clock.advanceBy(5.minutes)
        advanceTimeBy(5.minutes)

        assertEquals(1, seen.size)
    }

    @Test
    fun collected_onAnyThread_readsTheWalksOnAnother() {
        val readers = mutableListOf<Thread>()
        val whatsNext = WhatsNext(plan, schedule, position, clock) {
            readers += Thread.currentThread()
            measured
        }

        runBlocking {
            whatsNext.outlook.first()
            whatsNext.moments.first()
        }

        assertEquals(2, readers.size)
        readers.forEach { assertNotEquals(Thread.currentThread(), it) }
    }
}
