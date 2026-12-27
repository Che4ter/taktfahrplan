package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.CalendarGroup.InHall
import app.taktfahrplan.core.model.CalendarGroup.MainStages
import app.taktfahrplan.core.model.CalendarGroup.NoRoom
import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class CalendarLayoutTest {
    private val rooms = listOf(
        room("access", Hall.A4),
        room("distribute", Hall.B7),
        room("fork", Hall.B7),
        room("inspect", Hall.B4),
        room("modify", Hall.A4Upper),
        room("alpha", Hall.A1),
        room("Beta", Hall.A1),
        room("gamma", Hall.A1),
        room("dome", Hall.B1),
        room("elsewhere", Hall.Unknown),
    ).associateBy { it.id }

    @Test
    fun layout_noSessions_isEmpty() {
        assertEquals(CalendarLayout(columns = 0, groups = emptyList()), layout(emptyList()))
    }

    @Test
    fun layout_groups_areMainStagesThenHallsThenNoRoom() {
        val sessions = listOf(null, "not in the map", "dome", "elsewhere", "alpha", "fork").mapIndexed { index, room ->
            session("$index", "12:00", "13:00", room)
        }

        val layout = layout(sessions)

        assertEquals(
            listOf(MainStages, InHall(Hall.A1), InHall(Hall.B1), InHall(Hall.Unknown), NoRoom),
            layout.groups.map { it.group },
        )
        assertEquals(listOf(0, 1, 2, 3, 5), layout.groups.map { it.firstColumn })
        assertEquals(listOf(1, 1, 1, 2, 1), layout.groups.map { it.columnCount })
        assertEquals(6, layout.columns)
    }

    @Test
    fun layout_mainStages_keepTheirOrder() {
        val sessions = listOf("modify", "inspect", "fork", "distribute", "access").map { session(it, "12:00", "13:00", it) }

        val stages = layout(sessions).expanded(MainStages)

        assertEquals(listOf("access", "distribute", "fork", "inspect", "modify"), stages.rooms.map { it.roomId?.value })
    }

    @Test
    fun layout_roomsInHall_areSortedByNameIgnoringCase() {
        val sessions = listOf("gamma", "Beta", "alpha").map { session(it, "12:00", "13:00", it) }

        val hall = layout(sessions).expanded(InHall(Hall.A1))

        assertEquals(listOf("alpha", "Beta", "gamma"), hall.rooms.map { it.roomId?.value })
    }

    @Test
    fun layout_overlapInSameRoom_usesSeparateLanes() {
        val long = session("long", "12:00", "14:00", "alpha")
        val short = session("short", "12:30", "13:00", "alpha")
        val touching = session("touching", "13:00", "14:00", "alpha")
        val third = session("third", "13:30", "15:00", "alpha")
        val late = session("late", "14:00", "15:00", "alpha")
        val nextRoom = session("next room", "12:00", "13:00", "Beta")

        val hall = layout(listOf(long, short, touching, third, late, nextRoom)).expanded(InHall(Hall.A1))

        assertEquals(
            listOf(
                RoomLanes(
                    roomId = RoomId("alpha"),
                    firstColumn = 0,
                    laneCount = 3,
                    sessions = listOf(
                        PlacedSession(long, lane = 0, column = 0),
                        PlacedSession(short, lane = 1, column = 1),
                        PlacedSession(touching, lane = 1, column = 1),
                        PlacedSession(third, lane = 2, column = 2),
                        PlacedSession(late, lane = 0, column = 0),
                    ),
                ),
                RoomLanes(
                    roomId = RoomId("Beta"),
                    firstColumn = 3,
                    laneCount = 1,
                    sessions = listOf(PlacedSession(nextRoom, lane = 0, column = 3)),
                ),
            ),
            hall.rooms,
        )
    }

    @Test
    fun layout_sessionWithoutRoom_landsInNoRoomColumn() {
        val session = session("walk", "12:00", "13:00", room = null)

        val group = layout(listOf(session("talk", "12:00", "13:00", "fork"), session)).expanded(NoRoom)

        assertEquals(
            listOf(RoomLanes(null, firstColumn = 1, laneCount = 1, listOf(PlacedSession(session, lane = 0, column = 1)))),
            group.rooms,
        )
    }

    @Test
    fun layout_moreThanFourteenLanes_foldsLargeGroups() {
        val sessions = parallel("alpha", 12) + parallel("dome", 2) + parallel("fork", 1)

        val layout = layout(sessions)

        assertIs<HallGroup.Expanded>(layout.groups[0])
        assertIs<HallGroup.Collapsed>(layout.groups[1])
        assertIs<HallGroup.Expanded>(layout.groups[2])
        assertEquals(listOf(false, true, false), layout.groups.map { it.canFold })
        assertEquals(listOf(0, 1, 2), layout.groups.map { it.firstColumn })
        assertEquals(listOf(1, 1, 2), layout.groups.map { it.columnCount })
        assertEquals(4, layout.columns)
    }

    @Test
    fun layout_groupAfterFoldedOne_countsColumnsFromTheFold() {
        val group = layout(parallel("alpha", 13) + parallel("dome", 2)).expanded(InHall(Hall.B1))

        assertEquals(1, group.rooms.single().firstColumn)
        assertEquals(listOf(1, 2), group.rooms.single().sessions.map { it.column })
    }

    @Test
    fun layout_fewSessionsAfterFilter_staysExpanded() {
        val layout = layout(parallel("alpha", 14))

        assertEquals(14, layout.columns)
        assertFalse(layout.expanded(InHall(Hall.A1)).canFold)
    }

    @Test
    fun layout_threeLanesInHall_canFold() {
        val layout = layout(parallel("alpha", 12) + parallel("dome", 3))

        assertTrue(layout.groups.all { it is HallGroup.Collapsed })
        assertEquals(2, layout.columns)
    }

    @Test
    fun layout_expandedGroup_staysOpenAndFoldable() {
        val sessions = parallel("alpha", 12) + List(12) { session("no room $it", "12:00", "13:00") }

        val layout = layout(sessions, expanded = setOf(NoRoom))

        assertIs<HallGroup.Collapsed>(layout.groups[0])
        val open = layout.expanded(NoRoom)
        assertTrue(open.canFold)
        assertEquals(12, open.columnCount)
        assertEquals(13, layout.columns)
    }

    @Test
    fun layout_mainStageWithManyLanes_neverFolds() {
        val sessions = parallel("fork", 15).map { it.copy(kind = SessionKind.SelfOrganized) }

        val stages = layout(sessions).expanded(MainStages)

        assertFalse(stages.canFold)
        assertEquals(15, stages.columnCount)
    }

    @Test
    fun layout_foldedHall_listsStartsPerHour() {
        val filler = parallel("Beta", 13, "09:15", "09:30")
        val zebra = session("Zebra", "12:05", "13:30", "alpha").copy(kind = SessionKind.Tour)
        val apple = session("apple", "12:05", "13:00", "gamma").copy(kind = SessionKind.Workshop)
        val early = session("late in the alphabet", "12:00", "12:05", "alpha").copy(kind = SessionKind.Workshop)
        val nextHour = session("next", "13:00", "14:00", "gamma").copy(kind = SessionKind.Community)
        val night = session("night", at("01:59") + 24.hours, at("03:00") + 24.hours, "gamma")

        val hall = layout(filler + night + nextHour + zebra + apple + early + parallel("dome", 2)).collapsed(InHall(Hall.A1))

        assertEquals(3, hall.roomCount)
        assertEquals(
            listOf(at("09:00"), at("12:00"), at("13:00"), at("01:00") + 24.hours),
            hall.hours.map { it.start },
        )
        assertEquals(
            HourCell(
                start = at("12:00"),
                sessions = listOf(early, apple, zebra),
                kinds = listOf(KindCount(SessionKind.Workshop, 2), KindCount(SessionKind.Tour, 1)),
            ),
            hall.hours[1],
        )
    }

    @Test
    fun layout_equalKindCounts_areInEnumOrder() {
        val kinds = listOf(SessionKind.Tour, SessionKind.Community, SessionKind.Workshop)
        val sessions = parallel("alpha", 15).mapIndexed { index, session -> session.copy(kind = kinds[index % 3]) }

        val cell = layout(sessions).collapsed(InHall(Hall.A1)).hours.single()

        assertEquals(
            listOf(SessionKind.Workshop, SessionKind.Community, SessionKind.Tour).map { KindCount(it, 5) },
            cell.kinds,
        )
    }

    @Test
    fun layout_cancelledInFoldedHall_isListedButNotCounted() {
        val sessions = parallel("alpha", 15).mapIndexed { index, session -> session.copy(cancelled = index < 5) }

        val cell = layout(sessions).collapsed(InHall(Hall.A1)).hours.single()

        assertEquals(15, cell.sessions.size)
        assertEquals(10, cell.kinds.sumOf { it.count })
    }

    @Test
    fun layout_foldedNoRoom_countsNoRooms() {
        assertEquals(0, layout(List(15) { session("$it", "12:00", "13:00") }).collapsed(NoRoom).roomCount)
    }

    @Test
    fun layout_shuffledInput_givesTheSameLayout() {
        val sameName = listOf("twin 1", "twin 2").map { Room(RoomId(it), "twin", Hall.A1, point = null) }
        val allRooms = rooms + sameName.associateBy { it.id }
        val roomIds = allRooms.keys.map { it.value } + listOf("lost 1", "lost 2", null)
        val sessions = roomIds.flatMapIndexed { index, room ->
            List(3) { session("$index-$it", "12:00", "13:00", room).copy(title = "same") }
        }
        val expanded = setOf(InHall(Hall.A1), InHall(Hall.Unknown))
        val expected = layoutCalendar(sessions, allRooms, expanded)
        val random = Random(1)

        repeat(20) {
            assertEquals(expected, layoutCalendar(sessions.shuffled(random), allRooms, expanded))
        }
    }

    @Test
    fun isMainStage_dependsOnTheNameOnly() {
        assertTrue(room("access", Hall.Unknown).isMainStage)
        assertFalse(room("alpha", Hall.A4).isMainStage)
    }

    private fun room(name: String, hall: Hall) = Room(RoomId(name), name, hall, point = null)

    /** [count] sessions at the same time, so that [room] needs as many lanes. */
    private fun parallel(room: String, count: Int, start: String = "12:00", end: String = "13:00"): List<Session> =
        List(count) { session("$room $it", start, end, room) }

    private fun layout(sessions: List<Session>, expanded: Set<CalendarGroup> = emptySet()): CalendarLayout =
        layoutCalendar(sessions, rooms, expanded)

    private fun CalendarLayout.expanded(group: CalendarGroup): HallGroup.Expanded =
        assertIs<HallGroup.Expanded>(groups.single { it.group == group })

    private fun CalendarLayout.collapsed(group: CalendarGroup): HallGroup.Collapsed =
        assertIs<HallGroup.Collapsed>(groups.single { it.group == group })
}
