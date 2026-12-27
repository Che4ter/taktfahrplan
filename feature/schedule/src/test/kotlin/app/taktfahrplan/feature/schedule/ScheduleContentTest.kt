package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.calendar.pickMenuState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleContentTest {
    private val synced = SyncState(lastSuccess = at("27T12:00"), running = false, error = null)

    private fun content(
        sessions: List<Session>,
        now: String = "26T12:00",
        input: ScheduleInput = ScheduleInput(),
        plan: Plan = Plan(emptyMap(), emptyList(), emptySet()),
        sync: SyncState = synced,
        new: Set<String> = emptySet(),
    ) = contentOf(Schedule(sessions, rooms, added = new.mapTo(HashSet(), ::SessionId)), plan, Settings(), sync, at(now), input)

    private fun planOf(vararg picks: Pair<Session, PickState>, dismissed: Set<String> = emptySet()) = Plan(
        picks = picks.associate { (it, state) -> it.id to PlannedSession(it.id, state, it.title, it.start, it.end, null) },
        own = emptyList(),
        dismissed = dismissed,
    )

    private val ScheduleUiState.Content.ids: List<List<String>>
        get() = listGroups.map { group -> group.rows.map { it.id.value } }

    @Test
    fun groups_sameStart_areOneGroupInOrderOfTime() {
        val content = content(listOf(session("late", "27T15:00"), session("a", "27T14:00"), session("b", "27T14:00")))

        assertEquals(listOf(listOf("a", "b"), listOf("late")), content.ids)
        assertEquals(listOf(at("27T14:00"), at("27T15:00")), content.listGroups.map { it.start })
    }

    @Test
    fun plannedDays_onlyWhatTakesTime_counts() {
        val sessions = listOf(
            session("going", "27T14:00"),
            session("night", "29T01:30"),
            session("later", "29T14:00"),
            session("none", "30T14:00"),
        )
        val plan = planOf(
            sessions[0] to PickState.Going,
            sessions[1] to PickState.Maybe,
            sessions[2] to PickState.WatchLater,
        )

        assertEquals(setOf(CongressDay.Day1, CongressDay.Day2), content(sessions, plan = plan).plannedDays)
        val own = PlanItem.Own(1, "Dinner", at("30T18:00"), at("30T19:00"))
        assertEquals(setOf(CongressDay.Day4), content(sessions, plan = Plan(emptyMap(), listOf(own), emptySet())).plannedDays)
    }

    @Test
    fun groups_otherDays_areLeftOut() {
        val sessions = listOf(session("day1", "27T14:00"), session("night", "28T05:59"), session("day2", "28T06:00"))

        assertEquals(listOf(listOf("day1"), listOf("night")), content(sessions).ids)
    }

    @Test
    fun groups_sessionOutsideTheCongress_isShownOnTheNearestDay() {
        val sessions = listOf(session("setup", "26T20:00"), session("teardown", "31T10:00"))

        assertEquals(listOf(listOf("setup")), content(sessions).ids)
        assertEquals(listOf(listOf("teardown")), content(sessions, input = ScheduleInput(chosen(CongressDay.Day4))).ids)
    }

    @Test
    fun group_order_isPickedThenKindThenRoom() {
        val picked = session("picked", "27T14:00", kind = SessionKind.Tour)
        val sessions = listOf(
            session("community", "27T14:00", kind = SessionKind.Community),
            session("workshop", "27T14:00"),
            session("fork", "27T14:00", kind = SessionKind.MainStage, room = fork),
            session("access", "27T14:00", kind = SessionKind.MainStage, room = access),
            picked,
        )

        val content = content(sessions, plan = planOf(picked to PickState.Maybe))

        assertEquals(listOf(listOf("picked", "access", "fork", "workshop", "community")), content.ids)
    }

    @Test
    fun row_anyKindWithRecording_canBeWatchedLater() {
        val sessions = listOf(
            session("workshop", "27T14:00"),
            session("unrecorded workshop", "27T15:00").copy(recordingPlanned = false),
            session("unrecorded talk", "27T16:00", kind = SessionKind.MainStage).copy(recordingPlanned = false),
        )

        val rows = content(sessions).listGroups.flatMap { it.rows }
        assertEquals(listOf("workshop"), rows.filter { it.pickMenuState.hasRecording }.map { it.id.value })
    }

    @Test
    fun group_sevenSessions_isShownWhole() {
        val group = content(List(7) { session("$it", "27T14:00") }).listGroups.single()

        assertEquals(7, group.rows.size)
        assertEquals(0, group.hiddenCount)
    }

    @Test
    fun group_eightSessions_showsFiveUntilExpanded() {
        val sessions = List(8) { session("$it", "27T14:00") }

        val group = content(sessions).listGroups.single()
        assertEquals(8 to 5, group.count to group.rows.size)

        val expanded = content(sessions, input = ScheduleInput(expandedGroups = setOf(group.id))).listGroups.single()
        assertEquals(8, expanded.rows.size)
    }

    @Test
    fun today_startedSessions_areRunningOrEarlier() {
        val sessions = listOf(
            session("over", "27T10:00"),
            session("endsNow", "27T13:00"),
            session("long", "27T09:00", end = "27T18:00"),
            session("startsNow", "27T14:00"),
            session("cancelled", "27T13:30", cancelled = true),
            session("next", "27T14:30"),
        )

        val content = content(sessions, now = "27T14:00")

        assertEquals(listOf(listOf("long", "startsNow"), listOf("next")), content.ids)
        assertNull(content.listGroups.first().start)
        assertEquals(Earlier(count = 3, shown = false), content.earlier)
        assertEquals(content.listGroups.first().id, content.nowGroupId)
    }

    @Test
    fun today_runningSinceTheNightBefore_isRunning() {
        val sessions = listOf(
            session("night", "27T23:00", end = "28T09:00"),
            session("over", "27T23:00", end = "28T06:30"),
            session("next", "28T10:00"),
        )

        val today = content(sessions, now = "28T07:00")
        assertEquals(listOf(listOf("night"), listOf("next")), today.ids)
        assertEquals(2, today.counts.hits)
        assertNull(today.earlier)

        val dayBefore = content(sessions, now = "28T07:00", input = ScheduleInput(chosen(CongressDay.Day1)))
        assertEquals(listOf(listOf("night", "over")), dayBefore.ids)
    }

    @Test
    fun today_earlierShown_comesBeforeRunning() {
        val sessions = listOf(session("next", "27T15:00"), session("over", "27T10:00"), session("now", "27T14:00"))

        val content = content(sessions, now = "27T14:10", input = ScheduleInput(showEarlier = true))

        assertEquals(listOf(listOf("over"), listOf("now"), listOf("next")), content.ids)
        assertEquals(content.listGroups[1].id, content.nowGroupId)
    }

    @Test
    fun today_nothingRunning_nowIsTheNextGroup() {
        val content = content(listOf(session("over", "27T10:00"), session("next", "27T15:00")), now = "27T14:10")

        assertEquals(content.listGroups.single().id, content.nowGroupId)
    }

    @Test
    fun otherDay_pastSessions_areListedByStart() {
        val content = content(listOf(session("a", "27T14:00")), now = "28T12:00", input = ScheduleInput(chosen(CongressDay.Day1)))

        assertEquals(listOf(listOf("a")), content.ids)
        assertNull(content.earlier)
        assertNull(content.nowGroupId)
        assertNull(content.nextTwoHours)
    }

    @Test
    fun search_otherDays_areGroupedByDayAndStart() {
        val sessions = listOf(
            session("d2", "28T10:00", title = "Lockpicking again"),
            session("d1", "27T10:00", title = "Lockpicking"),
            session("other", "27T10:00", title = "Knitting"),
        )

        val content = content(sessions, now = "28T12:00", input = ScheduleInput(filter = ScheduleFilter(query = "lockpicking")))

        assertEquals(listOf(listOf("d1"), listOf("d2")), content.ids)
        assertEquals(listOf(CongressDay.Day1, CongressDay.Day2), content.listGroups.map { it.day })
        assertEquals(mapOf(CongressDay.Day1 to 1, CongressDay.Day2 to 1), content.counts.hitsPerDay)
        assertEquals(2, content.counts.hits)
        assertNull(content.earlier)
    }

    @Test
    fun search_someAreOver_knowsTheFirstOneThatIsNot() {
        val sessions = listOf(
            session("over", "27T10:00", "27T11:00", title = "CTF"),
            session("running", "27T13:00", "27T15:00", title = "CTF"),
            session("next", "27T18:00", title = "CTF"),
        )
        fun ahead(now: String, query: String = "ctf") =
            content(sessions, now = now, input = ScheduleInput(filter = ScheduleFilter(query = query))).run {
                listGroups.find { it.id == firstResultAheadId }?.rows?.single()?.id?.value
            }

        assertEquals("over", ahead("27T09:00"))
        assertEquals("running", ahead("27T14:05"))
        assertEquals("next", ahead("27T15:00"))
        assertNull(ahead("28T12:00"))
        assertNull("without a search", ahead("27T14:05", query = ""))
    }

    @Test
    fun search_largeGroup_isShownWhole() {
        val sessions = List(9) { session("$it", "27T14:00", title = "CTF") }

        assertEquals(9, content(sessions, input = ScheduleInput(filter = ScheduleFilter(query = "ctf"))).listGroups.single().rows.size)
    }

    @Test
    fun counts_chosenKind_doesNotChangeTheOtherKinds() {
        val sessions = listOf(
            session("talk", "27T14:00", kind = SessionKind.MainStage, track = Track.Security),
            session("workshop", "27T14:00"),
            session("tomorrow", "28T14:00"),
        )

        val content = content(sessions, input = ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop))))

        assertEquals(mapOf(SessionKind.MainStage to 1, SessionKind.Workshop to 1), content.counts.kinds)
        assertEquals(mapOf(Track.Security to 1), content.counts.tracks)
        assertEquals(1, content.counts.hits)
    }

    @Test
    fun counts_new_areThoseOfTheDayUnderTheRestOfTheFilter() {
        val sessions = listOf(
            session("talk", "27T14:00", kind = SessionKind.MainStage, track = Track.Security, room = fork),
            session("workshop", "27T14:00", room = access),
            session("old", "27T14:00"),
            session("gone", "27T14:00", cancelled = true),
            session("tomorrow", "28T14:00"),
        )
        val new = setOf("talk", "workshop", "gone", "tomorrow", "never listed")
        fun counted(filter: ScheduleFilter = ScheduleFilter()) = content(sessions, input = ScheduleInput(filter = filter), new = new)

        assertEquals(2, counted().counts.new)
        assertEquals(1, counted(ScheduleFilter(kinds = setOf(SessionKind.Workshop))).counts.new)
        assertEquals(1, counted(ScheduleFilter(tracks = setOf(Track.Security))).counts.new)
        assertEquals(1, counted(ScheduleFilter(stages = setOf("access"))).counts.new)
        assertEquals(0, counted(ScheduleFilter(tracks = setOf(Track.Art))).counts.new)
        assertEquals(3, counted(ScheduleFilter(query = "session")).counts.new)
        assertEquals(0, content(sessions).counts.new)
    }

    /** Nobody can go there any more. */
    @Test
    fun new_onceItIsOver_isNotNew() {
        val sessions = listOf(session("over", "27T12:00"), session("runs", "27T13:30"), session("next", "27T15:00"))
        val new = setOf("over", "runs", "next")
        fun at(now: String, onlyNew: Boolean = false) =
            content(sessions, now, ScheduleInput(filter = ScheduleFilter(onlyNew = onlyNew), showEarlier = true), new = new)

        assertEquals(3, at("27T11:00").counts.new)
        assertEquals(2, at("27T14:05").counts.new)
        assertEquals(listOf("runs", "next"), at("27T14:05", onlyNew = true).ids.flatten())
        val marked = at("27T14:05").listGroups.flatMap { it.rows }.filter { it.isNew }
        assertEquals(listOf("runs", "next"), marked.map { it.id.value })
    }

    @Test
    fun onlyNew_leavesTheNewOnesAndTheirCounts() {
        val sessions = listOf(
            session("talk", "27T14:00", kind = SessionKind.MainStage, track = Track.Security),
            session("workshop", "27T14:00"),
            session("old", "27T14:00"),
            session("tomorrow", "28T14:00"),
        )
        val input = ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), onlyNew = true))
        val content = content(sessions, input = input, new = setOf("talk", "workshop", "tomorrow"))

        assertEquals(listOf(listOf("workshop")), content.ids)
        assertEquals(1, content.counts.new)
        assertEquals(mapOf(SessionKind.MainStage to 1, SessionKind.Workshop to 1), content.counts.kinds)
        assertEquals(mapOf(CongressDay.Day1 to 1, CongressDay.Day2 to 1), content.counts.hitsPerDay)
    }

    @Test
    fun row_new_saysSo() {
        val content = content(listOf(session("a", "27T14:00"), session("b", "27T14:00")), new = setOf("b"))

        assertEquals(listOf("a" to false, "b" to true), content.listGroups.single().rows.map { it.id.value to it.isNew })
    }

    @Test
    fun counts_dismissed_areThoseOfTheDayWithoutPicks() {
        val kept = session("kept", "27T14:00", repeatKey = "yoga")
        val sessions = listOf(
            kept,
            session("hidden", "27T16:00", repeatKey = "yoga"),
            session("tomorrow", "28T16:00", repeatKey = "yoga"),
        )

        val content = content(sessions, plan = planOf(kept to PickState.Going, dismissed = setOf("yoga")))

        assertEquals(1, content.counts.dismissed)
        assertEquals(listOf(listOf("kept")), content.ids)
    }

    @Test
    fun places_areTheStagesInTheirOrderAndTheHallsOfTheOtherRooms() {
        val schedule = Schedule(emptyList(), congressRooms())

        assertEquals(listOf("access", "distribute", "fork", "inspect", "modify"), schedule.stages.map { it.name })
        // The stages are all there is in A4 and B7.
        assertEquals(listOf(Hall.A1, Hall.A4Upper, Hall.B1, Hall.B2, Hall.B3, Hall.B4, Hall.Entrance), schedule.halls)
    }

    @Test
    fun otherRooms_startWithTheMostSessions() {
        val sessions = congressSessions()
        val rooms = Schedule(sessions, congressRooms()).otherRooms

        val counts = rooms.map { room -> sessions.count { it.roomId == room.id && !it.cancelled } }
        assertTrue(counts.toString(), counts.size > 6 && counts.min() > 0 && counts == counts.sortedDescending())
        assertTrue(rooms.none { it.isMainStage })
    }

    @Test
    fun filter_roomThatIsNotOffered_isDropped() {
        val filter = ScheduleFilter(otherRooms = setOf("gone"))

        val content = content(listOf(session("a", "27T14:00")), input = ScheduleInput(filter = filter))

        assertEquals(listOf(listOf("a")), content.ids)
        assertEquals(ScheduleFilter(), content.filter)
    }

    @Test
    fun filter_hallThatIsNotOffered_isDropped() {
        val filter = ScheduleFilter(halls = setOf(Hall.FoyerEast))

        val content = content(listOf(session("a", "27T14:00")), input = ScheduleInput(filter = filter))

        assertEquals(listOf(listOf("a")), content.ids)
        assertEquals(ScheduleFilter(), content.filter)
    }

    @Test
    fun row_repeatedSession_namesTheNextRepeatToCome() {
        val sessions = listOf(
            session("1", "27T10:00", repeatKey = "yoga"),
            session("2", "28T10:00", repeatKey = "yoga"),
            session("3", "29T10:00", repeatKey = "yoga"),
        )
        fun nextRepeat(now: String, day: CongressDay) =
            content(sessions, now, ScheduleInput(chosen(day))).listGroups.single().rows.single().nextRepeat

        assertEquals(at("28T10:00"), nextRepeat("26T12:00", CongressDay.Day1))
        assertEquals(at("29T10:00"), nextRepeat("28T12:00", CongressDay.Day1))
        assertNull(nextRepeat("26T12:00", CongressDay.Day3))
    }

    @Test
    fun lastUpdate_failedOrNot_tellsTheAgeOfTheSchedule() {
        val sessions = listOf(session("a", "27T14:00"))
        val failed = synced.copy(error = SyncError.Offline)

        assertEquals(LastUpdate(at("27T12:00"), isToday = true, error = null), content(sessions, "27T14:00").lastUpdate)
        assertEquals(LastUpdate(at("27T12:00"), isToday = true, SyncError.Offline), content(sessions, "27T14:00", sync = failed).lastUpdate)
        assertEquals(false, content(sessions, "28T14:00", sync = failed).lastUpdate?.isToday)
    }
}
