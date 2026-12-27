package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.feature.plan.PlanRow.Conflict
import app.taktfahrplan.feature.plan.PlanRow.Entry
import app.taktfahrplan.feature.plan.PlanRow.Gap
import app.taktfahrplan.feature.plan.PlanRow.Now
import app.taktfahrplan.feature.plan.PlanRow.Walk
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayPlanTest {
    /** Has no walking times of its own. */
    private val dome = Room(RoomId("dome"), "Dome", lab.hall, point = null)
    private val rooms = listOf(fork, lab, dome).associateBy { it.id }
    private val walking = MeasuredWalks(
        minutes = mapOf(fork.id to mapOf(lab.id to 9), lab.id to mapOf(fork.id to 9)),
        halls = mapOf(fork.id to fork.hall, lab.id to lab.hall),
    )

    @Test
    fun rows_walkWithEnoughTime_namesTheOtherHall() {
        val rows = rowsOf(picked("a", "27T14:00", "27T15:00"), picked("b", "27T15:10", "27T16:00", lab.id))

        assertEquals(listOf("a", "walk to b", "b"), rows.map { it.key })
        assertEquals(Walk(9, isEstimate = false, available = null, to = lab, isOver = false, key = "walk to b"), rows[1])
    }

    @Test
    fun rows_walkToNewRoomInKnownHall_isAnEstimate() {
        val rows = rowsOf(picked("a", "27T14:00", "27T15:00"), picked("b", "27T15:05", "27T16:00", dome.id))

        assertEquals(Walk(11, isEstimate = true, available = 5, to = dome, isOver = false, key = "walk to b"), rows[1])
    }

    @Test
    fun rows_tooLittleTimeToWalk_saysHowMuchThereIs() {
        val rows = rowsOf(picked("a", "27T14:00", "27T15:00"), picked("b", "27T15:05", "27T16:00", lab.id))

        assertEquals(5, rows.filterIsInstance<Walk>().single().available)
    }

    @Test
    fun rows_unknownWalk_saysNothing() {
        val rows = rowsOf(
            picked("a", "27T14:00", "27T15:00"),
            picked("b", "27T15:05", "27T16:00", RoomId("elsewhere")),
        )

        assertEquals(listOf("a", "b"), rows.map { it.key })
    }

    @Test
    fun rows_gap_offersTheMainStageFirstAndWithoutAPlaceLast() {
        val open = listOf(
            session("noPlace", "27T15:00", "27T15:30").copy(roomId = null),
            session("mainStageWithoutPlace", "27T15:00", "27T15:30", SessionKind.MainStage).copy(roomId = null),
            session("workshop", "27T15:00", "27T15:30"),
            session("assembly", "27T15:05", "27T15:30").copy(roomId = null, locationText = "SoS Prag"),
            session("recorded", "27T15:10", "27T15:40", SessionKind.MainStage).copy(recordingPlanned = true),
            session("unrecorded", "27T15:20", "27T15:50", SessionKind.MainStage),
            session("tooLong", "27T15:20", "27T16:10"),
            session("cancelled", "27T15:20", "27T15:50").copy(cancelled = true),
            session("dismissed", "27T15:20", "27T15:50"),
            session("later", "27T15:20", "27T15:50"),
        )
        val rows = rowsOf(
            picked("a", "27T14:00", "27T15:00"),
            picked("b", "27T16:00", "27T17:00"),
            Pick(open.last(), PickState.WatchLater),
            others = open.dropLast(1),
            dismissed = setOf(open.first { it.id.value == "dismissed" }.repeatKey),
        )

        val gap = rows.filterIsInstance<Gap>().single()
        assertEquals(berlin("27T15:00") to berlin("27T16:00"), gap.from to gap.until)
        assertEquals(
            listOf("unrecorded", "recorded", "workshop", "assembly", "mainStageWithoutPlace", "noPlace"),
            gap.events.map { it.session.id.value },
        )
        assertTrue(gap.events.all { it.pick == null })
    }

    @Test
    fun rows_today_haveNowLineBeforeTheWayToTheNextEntry() {
        val rows = rowsOf(
            picked("over", "27T10:00", "27T11:00"),
            picked("running", "27T11:30", "27T12:30"),
            picked("next", "27T14:00", "27T15:00", lab.id),
            now = "27T12:00",
        )

        assertEquals(listOf("over", "running", "now", "gap ${berlin("27T14:00").epochSeconds}", "walk to next", "next"), rows.map { it.key })
        assertEquals(berlin("27T12:00"), rows.filterIsInstance<Now>().single().time)
        val entries = rows.filterIsInstance<Entry>().map { it.entry }
        assertEquals(listOf(true, false, false), entries.map { it.isOver })
        // Two hours without the way from where the running one is.
        assertEquals(listOf(null, null, Departure.LeaveIn(111.minutes)), entries.map { it.departure })
    }

    @Test
    fun rows_everythingStarted_nowLineIsLast() {
        val rows = rowsOf(picked("running", "27T11:30", "27T12:30"), now = "27T12:00")

        assertEquals(listOf("running", "now"), rows.map { it.key })
    }

    @Test
    fun rows_otherDayOrNothingPlanned_haveNoNowLine() {
        assertTrue(rowsOf(now = "27T12:00").isEmpty())
        assertEquals(listOf("a"), rowsOf(picked("a", "27T14:00", "27T15:00"), now = "26T12:00").map { it.key })
    }

    @Test
    fun rows_maybeIsNotNext() {
        val rows = rowsOf(
            Pick(session("maybe", "27T14:00", "27T15:00"), PickState.Maybe),
            picked("firm", "27T15:00", "27T16:00"),
            now = "27T13:30",
        )

        assertEquals(listOf("firm"), rows.filterIsInstance<Entry>().filter { it.entry.isNext }.map { it.key })
    }

    /** The start page names the same one, see the test of its content. */
    @Test
    fun rows_overlapNeedsTheEarlierDeparture_laterOneIsNext() {
        val near = picked("near", "27T14:00", "27T15:00")
        val far = picked("far", "27T14:05", "27T15:00", lab.id)

        assertEquals(listOf("far"), nextIn(rowsOf(near, far, now = "27T13:30", from = fork)))
        assertEquals(listOf("near"), nextIn(rowsOf(near, far, now = "27T13:30")))
    }

    @Test
    fun rows_plannedSessionHasBegun_nextIsSeenFromItsRoom() {
        val begun = picked("begun", "27T12:30", "27T13:30")
        val near = picked("near", "27T14:00", "27T15:00")
        val far = picked("far", "27T14:05", "27T15:00", lab.id)

        assertEquals(listOf("far"), nextIn(rowsOf(begun, near, far, now = "27T13:20")))
    }

    /** The start page says the same, because both ask the same moment. */
    @Test
    fun rows_placeIsKnown_nextSaysWhenToLeave() {
        fun next(room: Room) = rowsOf(picked("next", "27T14:00", "27T15:00", room.id), now = "27T13:30", from = fork)
            .filterIsInstance<Entry>().single().entry

        assertEquals(Departure.LeaveIn(21.minutes) to false, next(lab).let { it.departure to it.isWalkEstimate })
        assertTrue(next(dome).isWalkEstimate)
        assertTrue(next(dome).departure is Departure.LeaveIn)
    }

    @Test
    fun rows_ownEntry_canBeNext() {
        val rows = rowsOf(picked("talk", "27T14:00", "27T15:00"), own = listOf(own(1, "27T13:00", "27T13:30")), now = "27T12:00")

        assertEquals(listOf("own 1"), nextIn(rows))
    }

    @Test
    fun rows_justStarted_isStillNext() {
        val picks = arrayOf(picked("a", "27T14:00", "27T15:00"), picked("b", "27T17:00", "27T18:00"))

        assertEquals(listOf("a"), nextIn(rowsOf(*picks, now = "27T14:04")))
        assertEquals(listOf("b"), nextIn(rowsOf(*picks, now = "27T14:05")))
    }

    @Test
    fun rows_timeToLeaveForTheNextDay_isNextThere() {
        val early = picked("early", "28T06:05", "28T07:00", lab.id)

        assertEquals(listOf("early"), nextIn(rowsOf(early, now = "28T05:55", from = fork, day = CongressDay.Day2)))
        assertEquals(emptyList<String>(), nextIn(rowsOf(early, now = "28T05:55", day = CongressDay.Day2)))
    }

    private fun nextIn(rows: List<PlanRow>): List<String> =
        rows.flatMap { (it as? Entry)?.let { row -> listOf(row.entry) } ?: (it as? Conflict)?.entries.orEmpty() }
            .filter { it.isNext }
            .map { it.key }

    @Test
    fun rows_conflict_saysWhatStaysAndWhatRunsAgain() {
        val yoga = session("yoga", "27T14:30", "27T15:30", title = "Yoga")
        val rows = rowsOf(
            picked("talk", "27T14:00", "27T15:00"),
            Pick(session("film", "27T14:10", "27T15:10", SessionKind.MainStage).copy(recordingPlanned = true), PickState.Going),
            Pick(yoga, PickState.Maybe),
            others = listOf(
                session("yogaTomorrow", "28T10:00", "28T11:00", title = "Yoga"),
                session("yogaLast", "29T10:00", "29T11:00", title = "Yoga"),
            ),
        )

        val resolution = (rows.single() as Conflict).resolution as Resolution.Suggested
        assertEquals(listOf("Session talk"), resolution.keep)
        assertEquals(listOf("Session film"), resolution.watchLater)
        assertEquals(listOf("Yoga"), resolution.drop)
        assertEquals(listOf(LaterRepeat("Yoga", berlin("28T10:00"))), resolution.repeats)
        assertEquals(setOf(SessionId("yoga")), resolution.suggestion.drop)
    }

    @Test
    fun rows_conflictWithOwnEntry_keepsTheEntry() {
        val rows = rowsOf(picked("talk", "27T14:00", "27T15:00"), own = listOf(own(1, "27T14:30", "27T15:30")))

        val resolution = (rows.single() as Conflict).resolution as Resolution.Suggested
        assertEquals(listOf("Own 1"), resolution.keep)
        assertEquals(listOf("Session talk"), resolution.drop)
    }

    @Test
    fun rows_onlyOwnEntriesOverlap_leaveTheDecisionToTheVisitor() {
        val rows = rowsOf(own = listOf(own(1, "27T14:00", "27T15:00"), own(2, "27T14:30", "27T15:30")))

        assertEquals(Resolution.MoveOwn, (rows.single() as Conflict).resolution)
    }

    @Test
    fun rows_overlapIsOver_hasNoSuggestion() {
        val picks = arrayOf(picked("a", "27T10:00", "27T11:00"), picked("b", "27T10:30", "27T12:30"))

        assertNull((rowsOf(*picks, now = "27T11:00").first() as Conflict).resolution)
        assertTrue((rowsOf(*picks, now = "27T10:59").first() as Conflict).resolution is Resolution.Suggested)
    }

    @Test
    fun rows_cancelled_isShownAndTakesNoTime() {
        val gone = Pick(session("gone", "27T14:30", "27T15:30").copy(cancelled = true), PickState.Going)
        val rows = rowsOf(picked("a", "27T14:00", "27T15:00"), gone)

        assertEquals(listOf("a", "gone"), rows.map { it.key })
        assertFalse((rows[1] as Entry).entry.isNext)
    }

    @Test
    fun rows_pickOutsideTheCongress_isOnTheNearestDay() {
        val rows = rowsOf(picked("early", "26T18:00", "26T19:00"), picked("other", "28T18:00", "28T19:00"))

        assertEquals(listOf("early"), rows.map { it.key })
    }

    @Test
    fun undecided_repeatsAndDecisions_countOnce() {
        val sessions = listOf(
            session("yoga1", "27T10:00", "27T11:00", title = "Yoga"),
            session("yoga2", "27T14:00", "27T15:00", title = "Yoga"),
            session("yoga3", "27T16:00", "27T17:00", title = "Yoga"),
            session("lego1", "27T14:00", "27T15:00", title = "Lego"),
            session("lego2", "28T14:00", "28T15:00", title = "Lego"),
            session("tea", "27T14:00", "27T15:00", title = "Tea"),
            session("gone", "27T14:00", "27T15:00", title = "Gone").copy(cancelled = true),
        )
        val plan = planOf(listOf(Pick(sessions[4], PickState.Maybe)), dismissed = setOf(sessions[5].repeatKey))

        val shortlist = shortlistOf(CongressDay.Day1, sessions, plan, berlin("27T12:00"))

        assertEquals(listOf("lego1", "tea", "yoga2"), shortlist.map { it.session.id.value })
        assertEquals(listOf(false, false, true), shortlist.map { it.isOpen })
    }

    @Test
    fun newEntryStart_isTheNextHalfHourOrTheEvening() {
        assertEquals(berlin("27T12:30"), newEntryStart(CongressDay.Day1, berlin("27T12:01")))
        assertEquals(berlin("27T12:00"), newEntryStart(CongressDay.Day1, berlin("27T12:00")))
        assertEquals(berlin("28T05:30"), newEntryStart(CongressDay.Day1, berlin("28T05:45")))
        assertEquals(berlin("28T18:00"), newEntryStart(CongressDay.Day2, berlin("27T12:01")))
    }

    private fun rowsOf(
        vararg picks: Pick,
        own: List<PlanItem.Own> = emptyList(),
        others: List<Session> = emptyList(),
        dismissed: Set<String> = emptySet(),
        now: String = "26T12:00",
        from: Room? = null,
        day: CongressDay = CongressDay.Day1,
    ): List<PlanRow> {
        val position = from?.let { Position(it.id, PositionSource.Manual, precisionMeters = null) }
        val outlook = Outlook(
            plan = planOf(picks.asList(), own, dismissed),
            sessions = picks.map { it.session } + others,
            rooms = rooms,
            position = position,
            positionSetAt = from?.let { berlin(now) },
            measuredWalks = walking,
        )
        return rowsOf(day, Moment(berlin(now), outlook))
    }

    private fun picked(id: String, start: String, end: String, room: RoomId = fork.id) =
        Pick(session(id, start, end).copy(roomId = room), PickState.Going)

    private fun own(id: Long, start: String, end: String) = PlanItem.Own(id, "Own $id", berlin(start), berlin(end))

    private class Pick(val session: Session, val state: PickState)

    private fun planOf(picks: List<Pick>, own: List<PlanItem.Own> = emptyList(), dismissed: Set<String> = emptySet()) = Plan(
        picks = picks.associate { (it.session.id to it.session.run { PlannedSession(id, it.state, title, start, end, null) }) },
        own = own,
        dismissed = dismissed,
    )
}
