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
    fun floor_onlyInTheName_isTakenFromThere() {
        assertEquals(0, room(point = null, name = "B2/0_escalator").floor)
        assertEquals(1, room(point = null, name = "B1/1_escalator").floor)
        assertEquals(null, room(point = null, name = "Workshop 1/2").floor)
        assertEquals(2, room(MapPoint(level = 215, 0.0, 0.0), name = "B4/1_Workshop").floor)
    }

    @Test
    fun floor_statedWithoutPoint_isKept() {
        assertEquals(2, Room(RoomId("dome"), "Dome", Hall.A4Upper, point = null, floor = 2).floor)
    }

    private fun room(point: MapPoint?, name: String = "inspect") = Room(RoomId("inspect"), name, Hall.B4, point)
}
