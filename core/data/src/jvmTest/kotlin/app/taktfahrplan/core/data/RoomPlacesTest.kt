package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.testing.congressRooms
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RoomPlacesTest {
    private val places = RoomPlaces.bundled

    private fun roomNamed(name: String): RoomId = congressRooms().values.single { it.name == name }.id

    @Test
    fun roomPlaces_mainStages_haveCorrectHalls() {
        val expected = mapOf(
            "access" to Hall.A4,
            "distribute" to Hall.B7,
            "fork" to Hall.B7,
            "inspect" to Hall.B4,
            "modify" to Hall.A4Upper,
        )

        assertEquals(expected, expected.mapValues { (name, _) -> places.hallOf(roomNamed(name)) })
    }

    @Test
    fun roomPlaces_unknownRoom_isUnknownHall() {
        val unknown = RoomId("unknown")

        assertEquals(Hall.Unknown, places.hallOf(unknown))
        assertNull(places.pointOf(unknown))
        assertNull(places.walkingTimes.minutes(unknown, roomNamed("access")))
    }

    @Test
    fun walkingTimes_mainStages_areMinutesPerDirection() {
        assertEquals(10, places.walkingTimes.minutes(roomNamed("access"), roomNamed("fork")))
        assertEquals(9, places.walkingTimes.minutes(roomNamed("fork"), roomNamed("access")))
        assertEquals(1, places.walkingTimes.minutes(roomNamed("fork"), roomNamed("distribute")))
    }

    @Test
    fun walkingTimes_roomWithoutPoint_areMissing() {
        val stage = roomNamed("Art&Play Stage")

        assertNotNull(places.pointOf(roomNamed("access")))
        assertNull(places.pointOf(stage))
        assertNull(places.walkingTimes.minutes(stage, roomNamed("access")))
        assertNull(places.walkingTimes.minutes(roomNamed("access"), stage))
    }
}
