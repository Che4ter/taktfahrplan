package app.taktfahrplan.feature.now

import app.taktfahrplan.core.data.Place
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class NowContentTest {
    private val talk = session("talk", "27T14:20", "27T15:00", fork)
    private val tomorrow = session("tomorrow", "28T11:00", "28T12:00", fork)

    @Test
    fun next_knownRoom_saysWhenToLeave() {
        val content = contentAt("27T14:04", listOf(talk), planOf(talk), room = access)

        assertEquals(Departure.LeaveIn(6.minutes), content.next?.departure)
        assertEquals(10.minutes, content.next?.walk)
        assertEquals(fork, content.next?.room)
    }

    @Test
    fun way_visitorSeemsToBeThere_isStillShown() {
        val known = rooms + (fork.id to fork.copy(slug = "fork"))
        val next = contentAt("27T14:04", listOf(talk), planOf(talk), room = fork, allRooms = known).next

        assertEquals(Duration.ZERO, next?.walk)
        assertEquals(Way("fork", talk.start), next?.way)
    }

    @Test
    fun way_roomWithoutTarget_isNone() {
        val known = rooms + (fork.id to fork.copy(slug = null, point = null))

        assertNull(contentAt("27T14:04", listOf(talk), planOf(talk), room = access, allRooms = known).next?.way)
    }

    @Test
    fun way_startingSoon_isShown() {
        val known = rooms + (fork.id to fork.copy(slug = "fork"))
        val soon = session("soon", "27T14:40", "27T15:00", fork)
        val content = contentAt("27T14:04", listOf(soon), planOf(), allRooms = known)

        assertEquals(listOf(Way("fork", soon.start)), content.soon.rows.map { it.way })
    }

    @Test
    fun next_newRoomInKnownHall_isAnEstimate() {
        val inDome = session("dome", "27T14:20", "27T15:00", dome)
        val soon = session("soon", "27T14:40", "27T15:00", dome)
        val running = session("running", "27T14:00", "27T15:00", dome)
        val withDome = rooms + (dome.id to dome)
        val content = contentAt("27T14:04", listOf(inDome), planOf(inDome), allRooms = withDome)

        assertEquals(Departure.LeaveIn(4.minutes), content.next?.departure)
        assertEquals(12.minutes to true, content.next?.let { it.walk to it.isWalkEstimate })
        val free = contentAt("27T14:04", listOf(soon, running), planOf(), allRooms = withDome)
        assertEquals(listOf(12.minutes to true), free.soon.rows.map { it.walk to it.isWalkEstimate })
        assertEquals(listOf(12.minutes to true), free.running.rows.map { it.walk to it.isWalkEstimate })
        // The way to a measured room is known.
        assertEquals(false, contentAt("27T14:04", listOf(talk), planOf(talk)).next?.isWalkEstimate)
    }

    @Test
    fun next_unknownRoom_saysWhenItStarts() {
        val content = contentAt("27T14:04", listOf(talk), planOf(talk), room = null)

        assertEquals(Departure.StartsIn(16.minutes), content.next?.departure)
        assertNull(content.next?.walk)
    }

    @Test
    fun next_withinAMinute_countsFullMinutes() {
        val moment = momentOf(at("27T14:04") + 59.seconds, listOf(talk), planOf(talk), access)
        val content = contentOf(moment, emptyMap(), emptyList(), ColorMode.Kind, NowInput())

        assertEquals(at("27T14:04"), content.now)
        assertEquals(Departure.LeaveIn(6.minutes), content.next?.departure)
    }

    /** The plan marks the same one, see the test of its rows. */
    @Test
    fun next_overlapNeedsTheEarlierDeparture_isTheLaterOne() {
        val near = session("near", "27T14:20", "27T15:00", lounge)
        val far = session("far", "27T14:25", "27T15:00", fork)

        assertEquals(far.id, contentAt("27T14:04", listOf(near, far), planOf(near, far), room = access).next?.id)
        assertEquals(near.id, contentAt("27T14:04", listOf(near, far), planOf(near, far), room = null).next?.id)
    }

    /** The visitor has not chosen a room, but sits in a talk of the plan. */
    @Test
    fun room_plannedSessionHasBegun_isItsRoomWithEstimatedWays() {
        val begun = session("begun", "27T13:30", "27T14:30", access)
        val next = session("next", "27T14:35", "27T15:00", fork)
        val open = session("open", "27T14:20", "27T14:30", fork)

        val content = contentAt("27T14:04", listOf(begun, next, open), planOf(begun, next), room = null)

        assertEquals(Place(access, isEstimate = true), content.spontaneous?.place)
        assertEquals(10.minutes to true, content.next?.let { it.walk to it.isWalkEstimate })
        assertEquals(listOf(10.minutes to true), content.spontaneous?.startingSoon?.rows?.map { it.walk to it.isWalkEstimate })
    }

    @Test
    fun next_ownEntry_hasNoSession() {
        val content = contentAt("27T14:04", listOf(talk), planOf(talk, own = listOf(own("Lunch", "27T14:10", "27T14:30"))))

        assertEquals("Lunch", content.next?.title)
        assertNull(content.next?.id)
        assertEquals(listOf("Session talk"), content.next?.overlapping)
    }

    @Test
    fun next_ownEntryWithRoom_hasPlaceAndWalk() {
        val lunch = own("Lunch", "27T14:30", "27T15:00", fork)
        val next = contentAt("27T14:04", listOf(talk), planOf(own = listOf(lunch))).next

        assertEquals(fork, next?.room)
        assertEquals(10.minutes, next?.walk)
        assertEquals(Departure.LeaveIn(16.minutes), next?.departure)
    }

    @Test
    fun next_afterMidnight_belongsToTheDayBefore() {
        val late = session("late", "28T01:00", "28T02:00", fork)

        assertEquals(late.id, contentAt("27T23:50", listOf(late), planOf(late)).next?.id)
        assertEquals(late.id, contentAt("28T00:10", listOf(late), planOf(late)).next?.id)
    }

    @Test
    fun next_toLeaveForBeforeTheDayEnds_belongsToIt() {
        val early = session("early", "28T06:05", "28T07:00", fork)
        val content = contentAt("28T05:55", listOf(early), planOf(early))

        assertEquals(early.id, content.next?.id)
        assertEquals(Departure.LeaveNow, content.next?.departure)
        assertNull(content.later)
        // Without a walk it is a matter of the next day.
        assertNull(contentAt("28T05:55", listOf(early), planOf(early), room = null).next)
    }

    @Test
    fun next_nothingLeftToday_isWhatComesLater() {
        val content = contentAt("28T02:00", listOf(talk, tomorrow), planOf(talk, tomorrow))

        assertNull(content.next)
        assertEquals(LaterEvent("Session tomorrow", tomorrow.start), content.later)
        assertNull(content.dayToSort)
    }

    @Test
    fun dayToSort_onlyWithoutAPlanForTheDay() {
        val sessions = listOf(talk, tomorrow, session("early", "27T11:00", "27T12:00"))

        assertEquals(CongressDay.Day1, contentAt("27T13:00", sessions, planOf()).dayToSort)
        assertNull(contentAt("27T13:00", sessions, planOf(sessions[2])).dayToSort)
        // Nothing is left to choose from.
        assertNull(contentAt("27T20:00", sessions, planOf()).dayToSort)
    }

    @Test
    fun maybes_onlyMaybesLeftToday_areCountedWithTheNextOne() {
        val over = session("over", "27T12:00", "27T13:00")
        val second = session("second", "27T16:00", "27T17:00")
        val cancelled = session("cancelled", "27T14:10", "27T15:00", cancelled = true)
        val sessions = listOf(over, second, talk, cancelled, tomorrow)
        val maybe = planOf(over, second, talk, cancelled, tomorrow, state = PickState.Maybe)

        val content = contentAt("27T14:04", sessions, maybe)
        assertEquals(MaybesLeft(2, "Session talk", talk.start), content.maybes)
        assertNull(content.next)
        // There is something to look at, so sorting through the day is not the next step.
        assertNull(content.dayToSort)

        assertNull(contentAt("27T18:00", sessions, maybe).maybes)
        assertNull(contentAt("26T20:00", sessions, maybe).maybes)
    }

    @Test
    fun maybes_somethingFirmLeftToday_areNotMentioned() {
        val second = session("second", "27T16:00", "27T17:00")
        val plan = planOf(talk).let { it.copy(picks = it.picks + planOf(second, state = PickState.Maybe).picks) }

        assertNull(contentAt("27T14:04", listOf(talk, second), plan).maybes)
    }

    @Test
    fun phase_beforeAndAfterTheCongress_hasNothingToJoin() {
        val before = contentAt("26T20:00", listOf(talk), planOf(talk))
        assertEquals(Phase.Before, before.phase)
        assertNull(before.spontaneous)
        assertNull(before.next)
        assertEquals(LaterEvent("Session talk", talk.start), before.later)

        val after = contentAt("31T06:00", listOf(talk), planOf(talk))
        assertEquals(Phase.After, after.phase)
        assertNull(after.spontaneous)
        assertNull(after.later)
        assertNull(after.dayToSort)
    }

    @Test
    fun next_beforeTheCongress_canBeAnOwnEntryOfToday() {
        val content = contentAt("26T20:00", listOf(talk), planOf(own = listOf(own("Train", "26T21:00", "26T23:00"))))

        assertEquals("Train", content.next?.title)
    }

    @Test
    fun startingSoon_untilNext_leavesTimeForThePlan() {
        val fits = session("fits", "27T14:10", "27T14:40", lounge)
        val tooLong = session("tooLong", "27T14:10", "27T15:00", lounge)
        val planned = session("planned", "27T15:00", "27T16:00", fork)
        val sessions = listOf(fits, tooLong, planned)

        assertEquals(listOf("fits"), contentAt("27T14:00", sessions, planOf(planned)).soon.ids)
        assertEquals(listOf("fits", "tooLong", "planned"), contentAt("27T14:00", sessions, planOf()).soon.ids)
    }

    @Test
    fun startingSoon_rowsRepeatOnce() {
        val first = session("first", "27T14:20", "27T15:00", repeatKey = "yoga")
        val second = session("second", "27T14:40", "27T15:20", repeatKey = "yoga")

        assertEquals(listOf("first"), contentAt("27T14:00", listOf(second, first), planOf()).soon.ids)
    }

    @Test
    fun startingSoon_empty_saysWhy() {
        val lunch = planOf(own = listOf(own("Lunch", "27T14:30", "27T15:00")))

        fun reason(plan: Plan = planOf(), input: NowInput = NowInput(), at: String = "27T14:04", vararg sessions: Session) =
            contentAt(at, sessions.toList(), plan, input = input).soon.emptyBecause

        assertEquals(EmptyReason.Kinds, reason(input = NowInput(kinds = setOf(SessionKind.Tour)), sessions = arrayOf(talk)))
        assertEquals(EmptyReason.FreeTime, reason(input = NowInput(FreeTime.HalfHour), sessions = arrayOf(talk)))
        assertEquals(EmptyReason.Plan, reason(plan = lunch, sessions = arrayOf(talk)))
        assertEquals(EmptyReason.TooFar, reason(at = "27T14:15", sessions = arrayOf(talk)))
        assertEquals(EmptyReason.NothingOn(tomorrow.start), reason(at = "28T04:00", sessions = arrayOf(talk, tomorrow)))
        assertEquals(EmptyReason.NothingOn(null), reason(at = "30T20:00", sessions = arrayOf(talk, tomorrow)))
        assertNull(reason(sessions = arrayOf(talk)))
    }

    @Test
    fun startingSoon_emptyForSeveralReasons_namesOneThatHelps() {
        val input = NowInput(FreeTime.HalfHour, setOf(SessionKind.Tour))
        val content = contentAt("27T14:04", listOf(talk), planOf(), input = input)

        assertEquals(EmptyReason.Kinds, content.soon.emptyBecause)
    }

    @Test
    fun running_empty_saysWhy() {
        val running = session("running", "27T14:00", "27T15:00", access)
        val lunch = planOf(own = listOf(own("Lunch", "27T14:15", "27T15:00")))
        val tours = NowInput(kinds = setOf(SessionKind.Tour))

        assertEquals(EmptyReason.Kinds, contentAt("27T14:04", listOf(running), planOf(), input = tours).running.emptyBecause)
        assertEquals(EmptyReason.Plan, contentAt("27T14:04", listOf(running), lunch).running.emptyBecause)
        assertEquals(EmptyReason.NothingOn(null), contentAt("27T14:50", listOf(running), planOf()).running.emptyBecause)
        assertEquals(listOf("running"), contentAt("27T14:04", listOf(running), planOf()).running.ids)
    }

    @Test
    fun rooms_areGroupedByHallWithMainStagesFirst() {
        val content = contentAt("27T14:00", listOf(talk), planOf(), recent = listOf(fork.id, RoomId("gone"), stage.id))

        assertEquals(
            RoomChoice(
                recent = listOf(fork, stage),
                halls = listOf(
                    RoomsInHall(Hall.A4, listOf(access, lounge)),
                    RoomsInHall(Hall.B7, listOf(fork)),
                    RoomsInHall(Hall.Unknown, listOf(stage)),
                ),
            ),
            content.spontaneous?.rooms,
        )
    }

    @Test
    fun room_thatLeftTheSchedule_isUnknown() {
        val gone = Room(RoomId("gone"), "Gone", Hall.A1, point = null)

        assertNull(contentAt("27T14:00", listOf(talk), planOf(), room = gone).spontaneous?.place?.room)
    }

    private fun contentAt(
        time: String,
        sessions: List<Session>,
        plan: Plan,
        room: Room? = access,
        recent: List<RoomId> = emptyList(),
        input: NowInput = NowInput(),
        allRooms: Map<RoomId, Room> = rooms,
    ) = contentOf(momentOf(at(time), sessions, plan, room, allRooms), emptyMap(), recent, ColorMode.Kind, input)

    private val NowUiState.Content.soon: NowList
        get() = checkNotNull(spontaneous).startingSoon

    private val NowUiState.Content.running: NowList
        get() = checkNotNull(spontaneous).running

    private val NowList.ids: List<String>
        get() = rows.map { row: NowRow -> row.id.let(SessionId::value) }
}
