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
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncResult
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
import kotlin.time.Duration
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
        minutes = mapOf(here.id to mapOf(near.id to 2, far.id to 20), near.id to mapOf(here.id to 2)),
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

    /** Adds these [sessions] to the schedule and to the plan. */
    private suspend fun given(vararg sessions: Session) {
        schedule.serve((schedule.sessions.first() + sessions).distinctBy { it.id })
        assertEquals(SyncResult.Updated, schedule.sync())
        plan(*sessions)
    }

    private suspend fun TestScope.momentAfter(time: Duration): Moment {
        clock.advanceBy(time)
        return whatsNext().moments.first()
    }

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

        assertEquals(setOf(null), seen.filter { it.now > noon }.map { it.place }.toSet())
        assertEquals("near", seen.last().next.id)
    }

    @Test
    fun place_sessionBegunAfterTheRoomWasSet_isItsRoomAsAnEstimate() = runTest {
        val before = session("before", start = noon + 10.minutes).copy(roomId = here.id)
        given(before, inNear, inFar)
        position.setRoom(near.id)
        assertEquals(Place(near, isEstimate = false), momentAfter(9.minutes).place)

        val moment = momentAfter(1.minutes)

        assertEquals(Place(here, isEstimate = true), moment.place)
        assertEquals(Triple("before", 2.minutes, false), moment.next?.let { Triple(it.id, it.walk, it.isWalkEstimate) })
        val later = momentAfter(5.minutes).next
        assertEquals(Triple("far", 20.minutes, true), later?.let { Triple(it.id, it.walk, it.isWalkEstimate) })
    }

    @Test
    fun place_roomSetAfterTheSessionBegan_isThatRoom() = runTest {
        given(session("before", start = noon + 10.minutes).copy(roomId = here.id), inNear, inFar)
        momentAfter(11.minutes)

        position.setRoom(near.id)

        assertEquals(Place(near, isEstimate = false), momentAfter(1.minutes).place)
    }

    @Test
    fun place_noRoomWasEverSet_isTheRoomOfTheLastSession() = runTest {
        given(
            session("first", start = noon + 10.minutes).copy(roomId = near.id),
            session("second", start = noon + 20.minutes).copy(roomId = here.id),
            session("nowhere", start = noon + 30.minutes).copy(roomId = null),
            session("cancelled", start = noon + 40.minutes).copy(roomId = far.id, cancelled = true),
        )
        assertNull(momentAfter(9.minutes).place)
        assertEquals(near, momentAfter(1.minutes).place?.room)

        assertEquals(here, momentAfter(50.minutes).place?.room)
    }

    @Test
    fun place_onlyMaybe_isUnknown() = runTest {
        given(session("maybe", start = noon + 10.minutes).copy(roomId = here.id))
        plan.setPick(SessionId("maybe"), PickState.Maybe)

        assertNull(momentAfter(20.minutes).place)
    }

    /** Like a position, but as long as the session goes on, the visitor is probably still there. */
    @Test
    fun place_threeHoursAfterTheSession_isUnknown() = runTest {
        given(session("long", start = noon).copy(end = noon + 5.hours, roomId = here.id))
        assertEquals(here, momentAfter(4.hours).place?.room)
        assertEquals(here, momentAfter(4.hours - 1.minutes).place?.room)

        assertNull(momentAfter(1.minutes).place)
    }

    @Test
    fun place_nextCongressDay_isUnknown() = runTest {
        given(session("night", start = noon + 16.hours).copy(roomId = here.id))
        assertEquals(here, momentAfter(18.hours - 1.minutes).place?.room)

        assertNull(momentAfter(1.minutes).place)
    }

    @Test
    fun place_fromNavi_goesBeforeTheRoomOfASession() = runTest {
        given(session("before", start = noon + 10.minutes).copy(roomId = here.id), inNear, inFar)
        position.navi = Position(near.id, PositionSource.Navi, precisionMeters = 5.0)
        clock.advanceBy(9.minutes)
        position.refresh()

        val moment = momentAfter(3.minutes)

        assertEquals(Place(near, isEstimate = false), moment.place)
        assertEquals(Triple("before", 2.minutes, false), moment.next?.let { Triple(it.id, it.walk, it.isWalkEstimate) })
        position.expire()
        assertEquals(Place(here, isEstimate = true), momentAfter(1.minutes).place)
    }

    @Test
    fun chosenRoom_onlyCountsWhileNothingSaysMore() = runTest {
        given(session("before", start = noon + 10.minutes).copy(roomId = here.id), inFar)
        position.setRoom(near.id)
        assertEquals(near, momentAfter(1.minutes).run { outlook.chosenRoomAt(now) })

        assertEquals(null, momentAfter(12.minutes).run { outlook.chosenRoomAt(now) })

        position.setRoom(near.id)
        assertEquals(near, momentAfter(1.minutes).run { outlook.chosenRoomAt(now) })
        position.navi = Position(far.id, PositionSource.Navi, precisionMeters = 5.0)
        position.refresh()
        assertEquals(null, momentAfter(1.minutes).run { outlook.chosenRoomAt(now) })
    }

    @Test
    fun place_naviNotSure_isAnEstimateAndSoAreTheWays() = runTest {
        given(inFar)
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 30.0, isEstimate = true)
        position.refresh()

        val moment = momentAfter(1.minutes)

        assertEquals(Place(here, isEstimate = true), moment.place)
        assertEquals(20.minutes to true, moment.next?.let { it.walk to it.isWalkEstimate })
    }

    @Test
    fun walks_paceFromNavi_areAsLongAsTheVisitorNeeds() = runTest {
        given(inFar)
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)
        position.naviSpeed = MeasuredWalks.SPEED / 2
        position.refresh()

        assertEquals(39.minutes, momentAfter(1.minutes).next?.walk)
    }

    @Test
    fun stays_eachKind_countsForItsOwnTime() = runTest {
        given(session("before", start = noon + 10.minutes).copy(end = noon + 40.minutes, roomId = here.id))
        position.setRoom(near.id)
        clock.advanceBy(5.minutes)
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)
        position.refresh()
        val outlook = whatsNext().outlook.first()
        val chosen = Stay(noon, countsUntil = noon + 3.hours)
        val measured = Stay(noon + 5.minutes, countsUntil = noon + 20.minutes)
        val visit = Stay(noon + 10.minutes, countsUntil = noon + 40.minutes + 3.hours)

        assertEquals(emptyList(), outlook.staysAt(noon - 1.minutes))
        assertEquals(listOf(chosen), outlook.staysAt(noon))
        assertEquals(listOf(chosen, measured), outlook.staysAt(noon + 5.minutes))
        assertEquals(listOf(chosen, measured, visit), outlook.staysAt(noon + 4.hours))
    }

    @Test
    fun stays_roomChosenDuringASession_isAllThatIsLeft() = runTest {
        given(session("before", start = noon + 10.minutes).copy(roomId = here.id))
        clock.advanceBy(20.minutes)
        position.setRoom(near.id)

        assertEquals(listOf(clock.now()), whatsNext().outlook.first().staysAt(clock.now()).map { it.start })
    }

    @Test
    fun plannedAhead_sessionBegun_hasTheWaysFromThere() = runTest {
        given(session("before", start = noon + 10.minutes).copy(roomId = here.id), inFar)
        val outlook = whatsNext().outlook.first()

        assertEquals(listOf(null, null), outlook.plannedAhead(noon).map { it.walk })
        val far = outlook.plannedAhead(noon + 10.minutes).last()

        assertEquals(20.minutes to true, far.walk to far.isWalkEstimate)
    }

    @Test
    fun nextPlaceAfter_isTheStartOfTheNextSessionWithARoom() = runTest {
        given(session("nowhere", start = noon + 5.minutes).copy(roomId = null), inNear, inFar)
        val outlook = whatsNext().outlook.first()

        assertEquals(inNear.start, outlook.nextPlaceAfter(noon))
        assertEquals(inFar.start, outlook.nextPlaceAfter(inNear.start))
        assertNull(outlook.nextPlaceAfter(inFar.start))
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
