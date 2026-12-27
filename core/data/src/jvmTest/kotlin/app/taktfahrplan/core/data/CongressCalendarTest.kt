package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.CalendarGroup.InHall
import app.taktfahrplan.core.model.CalendarGroup.NoRoom
import app.taktfahrplan.core.model.CalendarLayout
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.PlacedSession
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.layoutCalendar
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The calendar layout with the real programme. */
class CongressCalendarTest {
    private val rooms = congressRooms()
    private val sessionsByDay = congressSessions().groupBy { congressDayOf(it.start) }
    private val allGroups = Hall.entries.map(::InHall).toSet() + NoRoom

    @Test
    fun layout_eachDay_collapsesToExpectedColumns() {
        assertEquals(listOf(14, 14, 15, 14), CongressDay.entries.map { layout(on(it)).columns })
    }

    @Test
    fun layout_allExpanded_matchesLaneCount() {
        assertEquals(listOf(60, 86, 72, 38), CongressDay.entries.map { layout(on(it), allGroups).columns })
    }

    @Test
    fun layout_overlapInSameRoom_usesSeparateLanes() {
        for (day in CongressDay.entries) {
            val columns = layout(on(day), allGroups).placedSessions().groupBy { it.column }

            assertEquals(on(day).size, columns.values.sumOf { it.size })
            for (column in columns.values) {
                val inOrder = column.map { it.session }.sortedBy { it.start }
                assertTrue(inOrder.zipWithNext().all { (first, second) -> first.end <= second.start })
            }
        }
    }

    @Test
    fun layout_fewSessionsAfterFilter_staysExpanded() {
        val talks = on(CongressDay.Day1).filter { it.kind == SessionKind.MainStage }

        assertTrue(layout(talks).groups.all { it is HallGroup.Expanded && !it.canFold })
    }

    @Test
    fun layout_sessionWithoutRoom_landsInNoRoomColumn() {
        val withoutRoom = on(CongressDay.Day1).filter { it.roomId == null }

        val group = layout(on(CongressDay.Day1)).groups.last()

        assertEquals(NoRoom, group.group)
        assertEquals(withoutRoom.toSet(), assertIs<HallGroup.Collapsed>(group).hours.flatMap { it.sessions }.toSet())
    }

    private fun on(day: CongressDay): List<Session> = sessionsByDay.getValue(day)

    private fun layout(sessions: List<Session>, expanded: Set<CalendarGroup> = emptySet()): CalendarLayout =
        layoutCalendar(sessions, rooms, expanded)

    private fun CalendarLayout.placedSessions(): List<PlacedSession> =
        groups.flatMap { assertIs<HallGroup.Expanded>(it).rooms }.flatMap { it.sessions }
}
