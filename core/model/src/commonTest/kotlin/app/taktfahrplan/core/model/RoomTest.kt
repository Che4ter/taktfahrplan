package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class RoomTest {
    @Test
    fun floor_levelOfTheMap_isCountedFromTheGround() {
        val floors = listOf(2, 214, 215, 216).map { room(MapPoint(it, 0.0, 0.0)).floor }

        assertEquals(listOf<Int?>(0, 1, 2, 3), floors)
    }

    @Test
    fun floor_noPointOrOtherLevel_isUnknown() {
        assertEquals(null, room(point = null).floor)
        assertEquals(null, room(MapPoint(level = 99, 0.0, 0.0)).floor)
    }

    @Test
    fun floor_statedWithoutPoint_isKept() {
        assertEquals(2, Room(RoomId("dome"), "Dome", Hall.A4Upper, point = null, floor = 2).floor)
    }

    private fun room(point: MapPoint?) = Room(RoomId("inspect"), "inspect", Hall.B4, point)
}
