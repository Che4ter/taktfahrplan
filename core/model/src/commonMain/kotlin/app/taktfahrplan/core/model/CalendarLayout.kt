package app.taktfahrplan.core.model

import kotlin.time.Instant

/** A day with more lanes than this folds its large groups. */
private const val MAX_LANES_UNFOLDED = 14

/** A group with more lanes than this can fold. */
private const val MAX_LANES_OF_SMALL_GROUP = 2

private const val SECONDS_PER_HOUR = 3600L

/** What shares a header in the calendar. */
public sealed interface CalendarGroup {
    /** The main stages, wherever they are. */
    public data object MainStages : CalendarGroup

    /** The other rooms of [hall]. Rooms that are not known are in [Hall.Unknown]. */
    public data class InHall(val hall: Hall) : CalendarGroup

    /** Sessions without a room. */
    public data object NoRoom : CalendarGroup
}

/** The sessions of a day arranged in columns of equal width, counted from 0. */
public data class CalendarLayout(
    /** The number of columns of all [groups] together. */
    val columns: Int,
    /** From left to right, without empty groups. */
    val groups: List<HallGroup>,
)

/** Neighbouring columns under one header. */
public sealed interface HallGroup {
    public val group: CalendarGroup

    /** The index of the leftmost column in the whole layout. */
    public val firstColumn: Int
    public val columnCount: Int

    /** Whether the group can be folded on this day. It stays `true` while the group is folded. */
    public val canFold: Boolean

    /** A group that shows every session. */
    public data class Expanded(
        override val group: CalendarGroup,
        override val firstColumn: Int,
        override val columnCount: Int,
        override val canFold: Boolean,
        /** From left to right. */
        val rooms: List<RoomLanes>,
    ) : HallGroup

    /** A group folded to a single column that only shows how much starts in each hour. */
    public data class Collapsed(
        override val group: CalendarGroup,
        override val firstColumn: Int,
        /** The number of rooms in use, 0 for [CalendarGroup.NoRoom]. */
        val roomCount: Int,
        /** Ordered by time, without hours in which nothing starts. */
        val hours: List<HourCell>,
    ) : HallGroup {
        override val columnCount: Int get() = 1
        override val canFold: Boolean get() = true
    }
}

/** The columns of one room. Sessions that overlap are in different lanes. */
public data class RoomLanes(
    /** `null` for the sessions without a room. */
    val roomId: RoomId?,
    /** The index of the leftmost lane in the whole layout. */
    val firstColumn: Int,
    /** The number of columns the room takes, at least 1. */
    val laneCount: Int,
    /** Ordered by start. */
    val sessions: List<PlacedSession>,
)

/** A session and the column it is drawn in. */
public data class PlacedSession(
    val session: Session,
    /** The index within the room. */
    val lane: Int,
    /** The index in the whole layout. */
    val column: Int,
)

/** What starts within one clock hour in a folded group. */
public data class HourCell(
    /** The full hour in Berlin time. The cell ends 60 minutes later. */
    val start: Instant,
    /** Ordered by start, then by title. */
    val sessions: List<Session>,
    /** The kinds of those [sessions] that take place, the most frequent first. */
    val kinds: List<KindCount>,
)

/** How many sessions are of [kind]. */
public data class KindCount(val kind: SessionKind, val count: Int)

/**
 * Arranges the sessions of one day in columns: main stages, then hall by hall, then what has no room.
 *
 * On a day with more than 14 lanes, groups with more than 2 lanes are folded to one column. Main stages never fold.
 *
 * @param sessions the sessions of one congress day, in any order
 * @param expanded groups to keep open although they could be folded
 */
public fun layoutCalendar(
    sessions: List<Session>,
    rooms: Map<RoomId, Room>,
    expanded: Set<CalendarGroup>,
): CalendarLayout {
    val groups = sessions.sortedWith(sessionOrder)
        .groupBy { it.roomId }
        .map { (roomId, inRoom) -> RoomUse(roomId, rooms[roomId], inRoom) }
        .sortedWith(roomOrder)
        .groupBy { it.group }
    val isCrowded = groups.values.sumOf { it.laneCount } > MAX_LANES_UNFOLDED

    var columns = 0
    val placed = groups.map { (group, uses) ->
        val canFold = isCrowded && group != CalendarGroup.MainStages && uses.laneCount > MAX_LANES_OF_SMALL_GROUP
        val hallGroup = if (canFold && group !in expanded) {
            HallGroup.Collapsed(group, columns, roomCount = uses.count { it.roomId != null }, hourCells(uses))
        } else {
            HallGroup.Expanded(group, columns, uses.laneCount, canFold, placeRooms(uses, columns))
        }
        columns += hallGroup.columnCount
        hallGroup
    }
    return CalendarLayout(columns, placed)
}

/** The [sessions] of one room, sorted by [sessionOrder], and the lane of each. */
private class RoomUse(val roomId: RoomId?, val room: Room?, val sessions: List<Session>) {
    val group: CalendarGroup = when {
        roomId == null -> CalendarGroup.NoRoom
        room == null -> CalendarGroup.InHall(Hall.Unknown)
        room.isMainStage -> CalendarGroup.MainStages
        else -> CalendarGroup.InHall(room.hall)
    }

    val lanes: List<Int>
    val laneCount: Int

    init {
        val laneEnds = mutableListOf<Instant>()
        lanes = sessions.map { session ->
            val free = laneEnds.indexOfFirst { it <= session.start }
            if (free >= 0) {
                laneEnds[free] = session.end
                free
            } else {
                laneEnds += session.end
                laneEnds.lastIndex
            }
        }
        laneCount = laneEnds.size
    }
}

private val List<RoomUse>.laneCount: Int
    get() = sumOf { it.laneCount }

private val CalendarGroup.position: Int
    get() = when (this) {
        CalendarGroup.MainStages -> -1
        is CalendarGroup.InHall -> hall.ordinal
        CalendarGroup.NoRoom -> Hall.entries.size
    }

/** Order from left to right. Rooms that are not known come last in their group, the ID settles equal names. */
private val roomOrder: Comparator<RoomUse> =
    compareBy<RoomUse> { it.group.position }
        .thenBy { if (it.group == CalendarGroup.MainStages) mainStageNames.indexOf(it.room?.name) else 0 }
        .thenBy(nullsLast(String.CASE_INSENSITIVE_ORDER)) { it.room?.name }
        .thenBy { it.roomId?.value }

private fun placeRooms(uses: List<RoomUse>, firstColumn: Int): List<RoomLanes> {
    var column = firstColumn
    return uses.map { use ->
        val placed = use.sessions.zip(use.lanes) { session, lane -> PlacedSession(session, lane, column + lane) }
        RoomLanes(use.roomId, column, use.laneCount, placed).also { column += use.laneCount }
    }
}

private val cellOrder: Comparator<Session> =
    compareBy<Session> { it.start }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        .thenBy { it.id.value }

private fun hourCells(uses: List<RoomUse>): List<HourCell> =
    uses.flatMap { it.sessions }
        .sortedWith(cellOrder)
        .groupBy { it.start.startOfHour() }
        .map { (hour, starting) -> HourCell(hour, starting, countKinds(starting.filter { !it.cancelled })) }

/** Equally frequent kinds are in enum order. */
private fun countKinds(sessions: List<Session>): List<KindCount> =
    sessions.groupingBy { it.kind }.eachCount()
        .map { (kind, count) -> KindCount(kind, count) }
        .sortedWith(compareByDescending<KindCount> { it.count }.thenBy { it.kind })

/** Berlin is a whole number of hours from UTC, so its clock hours begin with those of UTC. */
private fun Instant.startOfHour(): Instant =
    Instant.fromEpochSeconds(epochSeconds - epochSeconds.mod(SECONDS_PER_HOUR))
