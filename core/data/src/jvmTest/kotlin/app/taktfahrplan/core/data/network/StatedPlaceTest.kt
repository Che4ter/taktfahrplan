package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.RoomPlaces
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.filteredBy
import app.taktfahrplan.core.model.layoutCalendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Where rooms are that the app does not know, by what the feed says. */
class StatedPlaceTest {
    private fun map(feed: String): Programme = parseSchedule(feed).toProgramme(RoomPlaces.bundled)

    private fun placeOf(vararg fields: String): Pair<Hall, Int?> {
        val room = (listOf(""""guid": "new", "name": "New"""") + fields).joinToString(prefix = "{", postfix = "}")
        return map(feedWith(event("a"), rooms = "[$room]")).rooms.getValue(RoomId("new")).let { it.hall to it.floor }
    }

    private fun described(en: String, de: String = "") = placeOf(""""description": { "en": "$en", "de": "$de" }""")

    private fun inBuilding(building: String) = placeOf(""""meta": { "building": $building, "floor": null }""")

    @Test
    fun place_description_namesHallAndFloor() {
        val expected = mapOf(
            "Hall A4\\n" to (Hall.A4 to null),
            "Halle B7" to (Hall.B7 to null),
            "A1" to (Hall.A1 to null),
            "A1 EG\\n" to (Hall.A1 to 0),
            "A4 2.OG" to (Hall.A4Upper to 2),
            "Hall A4, 3rd floor" to (Hall.A4Upper to 3),
            "B1 to B2, upper floor, south side aisle" to (Hall.B1 to 1),
            "B3 OG" to (Hall.B3 to 1),
            "B2, ground floor" to (Hall.B2 to 0),
        )

        assertEquals(expected, expected.mapValues { (description, _) -> described(description) })
    }

    @Test
    fun place_upperFloorOfBuildingWithoutOneUpperFloor_isNotGuessed() {
        assertEquals(Hall.A4 to null, described("A4 OG"))
        assertEquals(Hall.A1 to null, described("A1, upper floor"))
    }

    @Test
    fun place_onlyOneLanguageSaysMore_isUsed() {
        assertEquals(Hall.B2 to 1, described(en = "Behind the lifts", de = "B2 OG"))
        assertEquals(Hall.B1 to 0, described(en = "B1", de = "B1 EG"))
    }

    @Test
    fun place_building_isUsedWithoutPlaceInTheDescription() {
        assertEquals(Hall.A1 to null, inBuilding(""""a1""""))
        assertEquals(Hall.B3 to null, inBuilding(""""B3""""))
        assertEquals(
            Hall.B1 to null,
            placeOf(""""description": { "en": "Bring paper in A4 for the 2nd floor" }, "meta": { "building": "b1" }"""),
        )
        assertEquals(
            Hall.B2 to null,
            placeOf(""""description": { "en": "Hall B2" }, "meta": { "building": "a4" }"""),
        )
    }

    @Test
    fun place_nothingRecognisable_staysUnknown() {
        listOf("null", """""""", """"c9"""", """"unknown"""", "7", "{}").forEach {
            assertEquals(Hall.Unknown to null, inBuilding(it), it)
        }
        assertEquals(Hall.Unknown to null, described("A place with a small stage"))
        assertEquals(Hall.Unknown to null, described("A4friends"))
        assertEquals(Hall.Unknown to null, placeOf())
    }

    @Test
    fun place_malformedFields_keepTheRoom() {
        assertEquals(Hall.B3 to null, placeOf(""""description": "Hall A1", "meta": { "building": "b3" }"""))
        assertEquals(Hall.A1 to null, placeOf(""""description": { "en": "Hall A1", "de": 7 }"""))
        assertEquals(Hall.A1 to 0, placeOf(""""description": { "en": ["B1"], "de": "A1 EG" }, "meta": []"""))
    }

    /** The building in the feed is wrong for inspect and modify. */
    @Test
    fun place_bundledRoom_winsOverTheFeed() {
        val rooms = map(laterFeed).rooms.values.associateBy { it.name }

        assertEquals(Hall.B4 to 1, rooms.getValue("inspect").let { it.hall to it.floor })
        assertEquals(Hall.A4Upper to 3, rooms.getValue("modify").let { it.hall to it.floor })
        assertEquals(Hall.B2 to null, rooms.getValue("B2/0_escalator").let { it.hall to it.floor })
    }

    @Test
    fun place_roomsAddedToTheRealFeed_haveHallAndWalkingTime() {
        val programme = map(laterFeed)
        val added = programme.rooms.values.filter { RoomPlaces.bundled.hallOf(it.id) == Hall.Unknown }.associateBy { it.name }

        assertEquals(62, programme.rooms.size)
        assertEquals(
            mapOf(
                "INTERSECT" to Hall.A1,
                "T*FS&HoC Dome" to Hall.B3,
                "Alles wird gut (Ausstellungsfläche)" to Hall.A1,
                "Art&Play Stage" to Hall.Unknown,
            ),
            added.mapValues { it.value.hall },
        )
        val walking = RoomPlaces.bundled.walkingTimes.including(programme.rooms.values)
        val access = programme.rooms.values.single { it.name == "access" }
        val used = programme.sessions.mapNotNull { programme.rooms[it.roomId] }.filter { it.name in added }.distinct()
        assertEquals(3, used.size)
        for (room in used) {
            assertTrue(assertNotNull(walking.between(access.id, room.id), room.name).isEstimate)
            assertTrue(assertNotNull(walking.between(room.id, access.id), room.name).isEstimate)
        }
    }

    @Test
    fun schedule_addedRoom_isInFilterSearchAndCalendar() {
        val programme = map(laterFeed)
        val intersect = programme.rooms.values.single { it.name == "INTERSECT" }
        val inIntersect = programme.sessions.filter { it.roomId == intersect.id }
        fun found(filter: ScheduleFilter) =
            programme.sessions.filteredBy(filter, Plan(emptyMap(), emptyList(), emptySet()), programme.rooms)

        assertEquals(2, inIntersect.size)
        assertTrue(found(ScheduleFilter(halls = setOf(Hall.A1))).containsAll(inIntersect))
        assertEquals(emptyList(), found(ScheduleFilter(halls = setOf(Hall.B3))).filter { it in inIntersect })
        assertEquals(inIntersect, found(ScheduleFilter(query = "intersect")))
        val layout = layoutCalendar(inIntersect, programme.rooms, expanded = emptySet())
        assertEquals(listOf<CalendarGroup>(CalendarGroup.InHall(Hall.A1)), layout.groups.map { it.group })
    }
}
