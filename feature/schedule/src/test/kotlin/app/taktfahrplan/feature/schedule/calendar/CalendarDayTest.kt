package app.taktfahrplan.feature.schedule.calendar

import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.chosen
import app.taktfahrplan.feature.schedule.Schedule
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.contentOf
import app.taktfahrplan.feature.schedule.fork
import app.taktfahrplan.feature.schedule.session
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.days

class CalendarDayTest {
    private val b1Rooms = (1..16).map { Room(RoomId("b1-$it"), "Room $it", Hall.B1, point = null) }
    private val rooms = (b1Rooms + fork).associateBy { it.id }
    private val now = at("27T14:05")

    /** Enough rooms for a folded hall. */
    private val crowd = b1Rooms.map { session("in ${it.id.value}", "27T14:00", end = "27T15:30", room = it) }

    private fun contentOf(
        sessions: List<Session>,
        plan: Plan = planOf(),
        input: ScheduleInput = ScheduleInput(),
        settings: Settings = Settings(),
    ) = contentOf(Schedule(sessions, rooms), plan, settings, SyncState(now, running = false, error = null), now, input)

    private fun dayOf(sessions: List<Session>, plan: Plan = planOf(), input: ScheduleInput = ScheduleInput()) =
        checkNotNull(contentOf(sessions, plan, input).calendar)

    @Test
    fun range_ofTheDay_isInFullHours() {
        val day = dayOf(listOf(session("a", "27T10:30"), session("b", "28T01:15")))

        assertEquals(at("27T10:00"), day.instantAt(day.first.toFloat()))
        assertEquals(at("28T03:00"), day.instantAt(day.last.toFloat()))
    }

    @Test
    fun range_filteredDay_staysTheSame() {
        val sessions = listOf(session("a", "27T10:30"), session("b", "27T15:00"), session("c", "28T01:15"))
        val all = dayOf(sessions)
        val filtered = dayOf(sessions, input = ScheduleInput(filter = ScheduleFilter(startFrom = LocalTime(14, 0), startUntil = LocalTime(16, 0))))

        assertEquals(all.first to all.last, filtered.first to filtered.last)
        assertEquals(1, filtered.items.size)
    }

    /** The congress with every session a second time, in as many new rooms. */
    @Test
    fun day_twiceAsManySessionsAndRooms_hasAPlaceForEach() {
        val newRooms = congressRooms().values.map { it.copy(id = RoomId("new ${it.id.value}"), name = "New ${it.name}") }
        val copies = congressSessions().map { session ->
            session.copy(
                id = SessionId("new ${session.id.value}"),
                roomId = session.roomId?.let { RoomId("new ${it.value}") },
                repeatKey = "new ${session.repeatKey}",
            )
        }
        val rooms = congressRooms() + newRooms.associateBy { it.id }
        val now = at("28T14:05")
        val input = ScheduleInput(unfolded = Hall.entries.map { CalendarGroup.InHall(it) }.toSet() + CalendarGroup.NoRoom)
        fun dayOf(sessions: List<Session>, new: Set<SessionId> = emptySet()) = checkNotNull(
            contentOf(Schedule(sessions, rooms, added = new), planOf(), Settings(), SyncState(now, false, null), now, input).calendar,
        )

        val before = dayOf(congressSessions())
        val after = dayOf(congressSessions() + copies, new = copies.map { it.id }.toSet())

        assertEquals(2 * before.items.size, after.items.size)
        assertEquals(after.items.size, after.items.map { it.key }.toSet().size)
        assertEquals(before.strip.layers.sumOf { it.counts.sum() } * 2, after.strip.layers.sumOf { it.counts.sum() })
        after.items.groupBy { it.column }.values.forEach { column ->
            val overlapping = column.sortedBy { it.from }.zipWithNext().filter { (above, below) -> above.until > below.from }
            assertEquals(emptyList<Pair<CalendarItem, CalendarItem>>(), overlapping)
        }
        fun composed(day: CalendarDay) = CalendarZoomState().apply {
            measured(phone, metrics())
            show(day)
        }.visibleItems.size
        assertTrue(composed(after) <= 2 * composed(before))
    }

    @Test
    fun items_withinARoom_areInTheOrderOfTime() {
        val day = congressDay(CalendarGroup.InHall(Hall.B1))
        val rooms = day.items.filterIsInstance<SessionItem>().filter { it.overlay == null }.groupBy { it.row.room }

        rooms.values.forEach { inRoom -> assertEquals(inRoom.sortedBy { it.from }, inRoom) }
        assertEquals(day.items.size, day.items.map { it.key }.toSet().size)
    }

    @Test
    fun items_shortSession_isLongEnoughToRead() {
        val sessions = listOf(
            session("short", "27T14:00", "27T14:05", room = fork),
            session("next", "27T14:08", "27T14:30", room = fork),
            session("last", "27T15:00", "27T15:05", room = fork),
        )
        val lengths = dayOf(sessions).items.associate { it.key to it.until - it.from }

        assertEquals(mapOf("short" to 8f, "next" to 22f, "last" to 15f), lengths)
    }

    @Test
    fun hour_foldedHall_tellsWhatStartsAndWhatIsRunning() {
        val later = session("later", "27T15:10", room = b1Rooms[0])
        val hours = dayOf(crowd + later).items.filterIsInstance<HourItem>()

        assertEquals(listOf(16, 1), hours.map { it.starting.size })
        assertEquals(16, hours[1].running.size)
        assertEquals(listOf(SessionKind.Workshop), hours[0].kinds.map { it.kind })
    }

    @Test
    fun hour_foldedHall_knowsItsMostFrequentTrack() {
        fun hourWith(vararg tracks: Track?): HourItem {
            val sessions = b1Rooms.zip(tracks) { room, track -> session("in ${room.id.value}", "27T15:00", room = room, track = track) }
            val hours = dayOf(crowd + sessions).items.filterIsInstance<HourItem>()
            return hours.first { it.starting.size == tracks.size }
        }

        assertEquals(Track.Art, hourWith(Track.Art, Track.Science, Track.Art, null).mainTrack)
        assertNull(hourWith(null, Track.Science, null).mainTrack)
        // Equally frequent, thus the first in the order of tracks.
        assertEquals(Track.Science, hourWith(null, Track.Art, Track.Science).mainTrack)
    }

    @Test
    fun picks_inAFoldedHall_stayOnTopSideBySide() {
        val plan = planOf(crowd[0] to PickState.Going, crowd[1] to PickState.Maybe, crowd[2] to PickState.WatchLater)
        val day = dayOf(crowd, plan)

        val picks = day.items.filterIsInstance<SessionItem>()
        assertEquals(listOf(Overlay(0, 2), Overlay(1, 2)), picks.map { it.overlay })
        assertEquals(2, day.items.filterIsInstance<HourItem>().single().pickLanes)
    }

    @Test
    fun next_ofTheVisitor_isTheFirstFirmEventToday() {
        val sessions = listOf(
            session("over", "27T12:00"), session("maybe", "27T15:00"), session("next", "27T16:00"), session("after", "27T18:00"),
        )
        val plan = planOf(*sessions.map { it to if (it.id.value == "maybe") PickState.Maybe else PickState.Going }.toTypedArray())
        fun next(sessions: List<Session>, day: CongressDay? = null) =
            dayOf(sessions, plan, ScheduleInput(day = day?.let(::chosen))).items.filterIsInstance<SessionItem>().filter { it.isNext }.map { it.key }

        assertEquals(listOf("next"), next(sessions))
        assertEquals("tomorrow is not next", emptyList<String>(), next(sessions.map { it.copy(start = it.start + 1.days, end = it.end + 1.days) }, CongressDay.Day2))
    }

    @Test
    fun strip_countsWhatIsOn_andShowsThePlan() {
        val sessions = listOf(
            session("a", "27T14:00", "27T15:00", kind = SessionKind.MainStage, room = fork),
            session("b", "27T14:30", "27T15:00"),
            session("off", "27T14:00", "27T15:00", cancelled = true),
        )
        val strip = dayOf(sessions, planOf(sessions[0] to PickState.Going, sessions[1] to PickState.Maybe)).strip

        assertEquals(listOf(SessionKind.MainStage, SessionKind.Workshop), strip.layers.map { it.kind })
        assertEquals(listOf(listOf(1, 1, 1, 1), listOf(0, 0, 1, 1)), strip.layers.map { it.counts })
        assertEquals(2, strip.peak)
        assertEquals(listOf(PlanSpan(480f, 540f, isFirm = true), PlanSpan(510f, 540f, isFirm = false)), strip.plan)
    }

    @Test
    fun now_onAnotherDayOrInTheNight_isNotShown() {
        val sessions = crowd + session("other", "28T14:00")

        assertEquals(dayOf(sessions).minuteAt(now), contentOf(sessions).closestToNow)
        assertNull(contentOf(sessions, input = ScheduleInput(day = chosen(CongressDay.Day2))).closestToNow)
    }

    @Test
    fun closestToNow_beforeTheFirstSession_isTheStart() {
        val content = contentOf(listOf(session("evening", "27T20:00")))
        val day = checkNotNull(content.calendar)

        assertEquals(day.first.toFloat(), content.closestToNow)
        assertNull(CalendarZoomState().apply { show(day, content.closestToNow) }.minuteOfNow)
    }

    @Test
    fun reusing_aMinuteLater_isTheSameDay() {
        val before = congressDay(now = "28T14:05")

        assertSame(before, congressDay(now = "28T14:06").reusing(before))
        assertSame(before, before.reusing(congressDay(now = "29T14:05")))
    }

    @Test
    fun reusing_anHourEnds_keepsTheOthers() {
        val before = congressDay(now = "28T14:59")
        val now = congressDay(now = "28T15:00")

        val after = now.reusing(before)

        assertEquals(now, after)
        val others = after.items.zip(before.items).filter { (new, old) -> new == old }
        assertTrue(others.size < after.items.size)
        others.forEach { (new, old) -> assertSame(old, new) }
        assertSame(after, now.reusing(after))
    }

    @Test
    fun calendar_whileSearchingOrInTheList_isNotArranged() {
        assertNull(contentOf(crowd, input = ScheduleInput(filter = ScheduleFilter(query = "in"))).calendar)
        assertNull(contentOf(crowd, settings = Settings(scheduleView = ScheduleView.List)).calendar)
    }

    @Test
    fun columnMap_whileUnfolding_movesFromOneColumnToMany() {
        val folded = dayOf(crowd).layout
        val unfolded = dayOf(crowd, input = ScheduleInput(unfolded = setOf(CalendarGroup.InHall(Hall.B1)))).layout
        val map = ColumnMap(folded, unfolded)

        assertTrue(unfolded.differsOnlyInFolding(folded))
        assertEquals(1f, map.total(0f), 0f)
        assertEquals(16f, map.total(1f), 0f)
        assertEquals(1f / 16, map.width(3, 0f), 0.001f)
        assertEquals(3f, map.left(3, 1f), 0f)
    }
}
