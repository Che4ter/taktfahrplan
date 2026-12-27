package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.mapTarget
import app.taktfahrplan.core.testing.congressRooms
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RoomPlacesTest {
    private val places = RoomPlaces.bundled
    private val walking = places.measuredWalks.among(congressRooms().values)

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
            assertEquals(null, walking.minutes(room.id, other))
            assertEquals(null, walking.minutes(other, room.id))
        }
    }

    @Test
    fun roomPlaces_unknownRoom_isUnknownHall() {
        val unknown = RoomId("unknown")

        assertEquals(Hall.Unknown, places.hallOf(unknown))
        assertNull(places.pointOf(unknown))
        assertNull(walking.minutes(unknown, roomNamed("access")))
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
            assertNotNull(walking.minutes(room, access))
            assertNotNull(walking.minutes(access, room))
        }
    }

    /** Each measured room once as if it was new, so that only its hall is known. Too short would be too late. */
    @Test
    fun walkingTimes_estimates_areHardlyEverTooShort() {
        val rooms = congressRooms().values.filter { it.hall != Hall.Unknown }
        val halls = rooms.associate { it.id to it.hall }
        val minutes = rooms.associate { from ->
            from.id to rooms.mapNotNull { to -> walking.between(from.id, to.id)?.takeIf { !it.isEstimate }?.let { to.id to it.minutes } }.toMap()
        }
        val tooShort = rooms.flatMap { new ->
            val others = MeasuredWalks(minutes.minus(new.id).mapValues { it.value - new.id }, halls - new.id).among(rooms)
            rooms.flatMap { listOf(new to it, it to new) }.mapNotNull { (from, to) ->
                val missing = minutes[from.id]?.get(to.id)?.minus(others.minutes(from.id, to.id) ?: return@mapNotNull null) ?: 0
                "${from.name} to ${to.name}: $missing".takeIf { missing > 0 }
            }
        }

        assertEquals(setOf("modify to SoS Shanghai: 1", "SoS Shanghai to modify: 1"), tooShort.toSet())
    }

    @Test
    fun roomPlaces_everyRoomOnTheMap_canBeOpenedThere() {
        val rooms = congressRooms().values
        val targets = rooms.associate { it.name to it.mapTarget }

        assertEquals(rooms.filter { it.point == null }.map { it.name }, targets.filterValues { it == null }.keys.toList())
        assertEquals("access", targets["access"])
        assertEquals("prag", targets["SoS Prag"])
        assertEquals("c:1:667.29:295.01", targets["B4/1_Workshop Space 2"])
        val allowed = Regex("[a-zA-Z0-9_.:-]{1,100}")
        assertEquals(emptyList(), targets.values.filterNotNull().filterNot(allowed::matches))
    }

    @Test
    fun slugOf_nameOfAPlace_isItsSlugHoweverItIsWritten() {
        val expected = mapOf(
            "NixOS Assembly" to "nixos",
            "Assembly Kellerkinder" to "kllrkndr",
            "vegan_chaos" to "vegan-chaos",
            "Hardware Hacking Area -- Kitteh" to "hardwarehackingarea",
            "House of tea" to "hot",
        )

        assertEquals(expected, expected.mapValues { (name, _) -> places.slugOf(name) })
    }

    @Test
    fun slugOf_anythingElse_isNone() {
        listOf("", "Assembly", "???", "sos", "Rosengarten, Planten un Blomen", "SoS Prag? (unsicher)", "Near Späti")
            .forEach { assertNull(places.slugOf(it), it) }
    }

    /** Later rooms are only known by what the schedule says. */
    @Test
    fun roomPlaces_unknownRoomWithTheNameOfAPlace_hasItsSlug() {
        assertEquals("nixos", places.room(RoomId("unknown"), "NixOS Assembly", stated = null).slug)
    }

    @Test
    fun walkingTimes_mainStages_areMinutesPerDirection() {
        assertEquals(10, walking.minutes(roomNamed("access"), roomNamed("fork")))
        assertEquals(9, walking.minutes(roomNamed("fork"), roomNamed("access")))
        assertEquals(1, walking.minutes(roomNamed("fork"), roomNamed("distribute")))
    }

    @Test
    fun walkingTimes_roomWithoutPoint_areMissing() {
        val stage = roomNamed("Art&Play Stage")

        assertNotNull(places.pointOf(roomNamed("access")))
        assertNull(places.pointOf(stage))
        assertNull(walking.minutes(stage, roomNamed("access")))
        assertNull(walking.minutes(roomNamed("access"), stage))
    }
}
