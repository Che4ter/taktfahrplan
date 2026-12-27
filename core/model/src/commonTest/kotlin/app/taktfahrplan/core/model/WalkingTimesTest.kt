package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WalkingTimesTest {
    private val one = RoomId("one")
    private val other = RoomId("other")
    private val unknown = RoomId("unknown")
    private val walking = WalkingTimes(mapOf(one to mapOf(other to 4)))

    @Test
    fun walking_knownRooms_isListedTime() {
        assertEquals(4, walking.minutes(one, other))
    }

    @Test
    fun walking_sameRoom_isZero() {
        assertEquals(0, walking.minutes(one, one))
        assertEquals(0, walking.minutes(unknown, unknown))
    }

    @Test
    fun walking_unknownRoom_isNull() {
        assertNull(walking.minutes(one, unknown))
        assertNull(walking.minutes(unknown, other))
        assertNull(walking.minutes(null, other))
        assertNull(walking.minutes(one, null))
        assertNull(walking.minutes(null, null))
    }

    @Test
    fun walk_newRoomInKnownHall_isTheLongestTimeBetweenTheHalls() {
        assertEquals(WalkingTime(6, isEstimate = true), venue.between(newInA1, b1a))
        assertEquals(WalkingTime(8, isEstimate = true), venue.between(b1a, newInA1))
        assertEquals(WalkingTime(6, isEstimate = true), venue.between(newInA1, newInB1))
    }

    @Test
    fun walk_newRoomInTheSameHall_isTheLongestTimeThere() {
        assertEquals(WalkingTime(3, isEstimate = true), venue.between(newInA1, a1a))
        assertEquals(WalkingTime(0, isEstimate = false), venue.between(newInA1, newInA1))
    }

    @Test
    fun walk_betweenListedRooms_isNoEstimate() {
        assertEquals(WalkingTime(4, isEstimate = false), venue.between(a1a, b1a))
        assertEquals(4, venue.minutes(a1a, b1a))
    }

    @Test
    fun walk_listedRoomWithoutTimes_isEstimatedToo() {
        assertEquals(WalkingTime(8, isEstimate = true), venue.between(b1WithoutTimes, a1a))
    }

    @Test
    fun walk_hallUnknownOrWithoutListedTimes_isUnknown() {
        val nowhere = Room(RoomId("nowhere"), "Nowhere", Hall.Unknown, point = null)
        val alsoNowhere = Room(RoomId("also nowhere"), "Also nowhere", Hall.Unknown, point = null)
        val inB7 = Room(RoomId("new b7"), "New", Hall.B7, point = null)
        val times = venue.including(listOf(nowhere, alsoNowhere, inB7))

        assertNull(times.between(nowhere.id, a1a))
        assertNull(times.between(nowhere.id, alsoNowhere.id))
        assertNull(times.between(inB7.id, a1a))
        assertNull(times.between(null, a1a))
    }

    @Test
    fun including_roomThatIsListed_keepsItsHall() {
        val moved = Room(b1WithoutTimes, "b1", Hall.A1, point = null)

        assertEquals(WalkingTime(8, isEstimate = true), venue.including(listOf(moved)).between(moved.id, a1a))
    }

    private companion object {
        val a1a = RoomId("a1 a")
        val a1b = RoomId("a1 b")
        val b1a = RoomId("b1 a")
        val b1WithoutTimes = RoomId("b1 without times")
        val newInA1 = RoomId("new a1")
        val newInB1 = RoomId("new b1")

        val venue = WalkingTimes(
            minutes = mapOf(
                a1a to mapOf(a1b to 2, b1a to 4),
                a1b to mapOf(a1a to 3, b1a to 6),
                b1a to mapOf(a1a to 5, a1b to 8),
            ),
            halls = mapOf(a1a to Hall.A1, a1b to Hall.A1, b1a to Hall.B1, b1WithoutTimes to Hall.B1),
        ).including(
            listOf(
                Room(newInA1, "New A1", Hall.A1, point = null),
                Room(newInB1, "New B1", Hall.B1, point = null),
            ),
        )
    }
}
