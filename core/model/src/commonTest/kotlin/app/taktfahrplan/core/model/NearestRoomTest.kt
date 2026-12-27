package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class NearestRoomTest {
    private val here = MapPoint(level = 1, x = 100.0, y = 200.0)

    private fun room(id: String, point: MapPoint?) = Room(RoomId(id), id, Hall.Unknown, point)

    private fun nearest(vararg rooms: Room) = nearestRoom(here, rooms.asList())?.id?.value

    @Test
    fun nearestRoom_severalOnTheLevel_isTheClosest() {
        // Along each axis alone, another room would be closer.
        val rooms = arrayOf(
            room("sameX", MapPoint(1, 100.0, 220.0)),
            room("closest", MapPoint(1, 109.0, 209.0)),
            room("sameY", MapPoint(1, 80.0, 200.0)),
        )

        assertEquals("closest", nearest(*rooms))
    }

    @Test
    fun nearestRoom_otherLevel_isIgnored() {
        val above = room("above", MapPoint(2, 100.0, 200.0))

        assertEquals("sameLevel", nearest(above, room("sameLevel", MapPoint(1, 130.0, 200.0))))
        assertEquals(null, nearest(above))
    }

    @Test
    fun nearestRoom_tooFar_isNone() {
        assertEquals("near", nearest(room("near", MapPoint(1, 130.0, 240.0))))
        assertEquals(null, nearest(room("far", MapPoint(1, 130.0, 240.1))))
    }

    @Test
    fun nearestRoom_roomWithoutPlace_isIgnored() {
        assertEquals("placed", nearest(room("unplaced", null), room("placed", MapPoint(1, 130.0, 200.0))))
        assertEquals(null, nearest(room("unplaced", null)))
        assertEquals(null, nearest())
    }

    @Test
    fun nearestRoom_second_isTheNextOneOnTheLevelHoweverFar() {
        val rooms = listOf(
            room("first", MapPoint(1, 103.0, 204.0)),
            room("above", MapPoint(2, 100.0, 200.0)),
            room("second", MapPoint(1, 160.0, 280.0)),
        )

        assertEquals(NearestRoom(RoomId("first"), metersToSecond = 100.0), nearestRoom(here, rooms))
        assertEquals(NearestRoom(RoomId("first"), metersToSecond = null), nearestRoom(here, rooms.take(2)))
    }

    @Test
    fun toPosition_accuracyWorseThanTheSecondNearest_isAnEstimate() {
        val rooms = listOf(room("first", MapPoint(1, 101.0, 200.0)), room("second", MapPoint(1, 110.0, 200.0)))
        fun at(accuracy: Double) = NaviPosition(here, accuracy, Instant.DISTANT_PAST, walkingSpeed = null)

        assertEquals(Position(RoomId("first"), PositionSource.Navi, 10.0, isEstimate = false), at(10.0).toPosition(rooms))
        assertEquals(Position(RoomId("first"), PositionSource.Navi, 10.1, isEstimate = true), at(10.1).toPosition(rooms))
        assertEquals(false, at(1_000.0).toPosition(rooms.take(1))?.isEstimate)
        assertEquals(null, at(1.0).toPosition(emptyList()))
    }
}
