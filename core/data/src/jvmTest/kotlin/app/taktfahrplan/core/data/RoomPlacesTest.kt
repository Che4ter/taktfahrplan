package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.floor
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
    fun roomPlaces_buildingsWithSeveralFloors_haveTheFloorOfTheMap() {
        val expected = mapOf(
            "inspect" to 1,
            "modify" to 3,
            "SoS Prag" to 2,
            "SoS Petersburg" to 2,
            "SoS Shanghai" to 2,
            "NapLab" to 1,
            "Hexenhaus" to 0,
            "B2/0_escalator" to 0,
            "B1/1_escalator" to 1,
        )

        assertEquals(expected, expected.mapValues { (name, _) -> congressRooms().values.single { it.name == name }.floor })
    }

    /** They are named after the upper floor of B4. The map shows them in the passage from there to the Foyer East. */
    @Test
    fun roomPlaces_workshopSpacesOfB4_areInB4() {
        val spaces = congressRooms().values.filter { it.name.startsWith("B4/1") }

        assertEquals(3, spaces.size)
        spaces.forEach {
            assertEquals(Hall.B4, places.hallOf(it.id))
            assertEquals(Hall.B4, it.hall)
            assertEquals(1, it.floor)
        }
    }

    /** Neither the schedule nor the map says where it is. */
    @Test
    fun roomPlaces_callForArtWorkshops_haveNoPlace() {
        val room = congressRooms().values.single { it.name == "Call for Art Workshops" }

        assertEquals(Room(room.id, room.name, Hall.Unknown, point = null), room)
        assertEquals(Hall.Unknown, places.hallOf(room.id))
        (congressRooms().keys - room.id).forEach { other ->
            assertEquals(null, places.walkingTimes.minutes(room.id, other))
            assertEquals(null, places.walkingTimes.minutes(other, room.id))
        }
    }

    @Test
    fun roomPlaces_unknownRoom_isUnknownHall() {
        val unknown = RoomId("unknown")

        assertEquals(Hall.Unknown, places.hallOf(unknown))
        assertNull(places.pointOf(unknown))
        assertNull(places.walkingTimes.minutes(unknown, roomNamed("access")))
    }

    @Test
    fun roomPlaces_loungeRooms_areInA2WithWalkingMinutes() {
        val lounge = listOf(
            "fd9d8ea5-f5df-466b-aba0-7267aeacdc8b", // c3lounge
            "3fd7f12e-7ffd-4e54-be42-c7f9c1d1d622", // Chill Floor
            "b1044ee3-6a3b-468b-a715-941e718c5e3f", // Synth Space
            "4493670e-bed8-4c56-8f70-a3a6a051fcf8", // Open Source Floor
        ).map(::RoomId)
        val access = roomNamed("access")

        lounge.forEach { room ->
            assertEquals(Hall.A2, places.hallOf(room))
            assertEquals(2, places.pointOf(room)?.level)
            assertNotNull(places.walkingTimes.minutes(room, access))
            assertNotNull(places.walkingTimes.minutes(access, room))
        }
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
