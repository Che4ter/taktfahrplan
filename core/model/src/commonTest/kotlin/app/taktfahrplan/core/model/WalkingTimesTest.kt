package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WalkingTimesTest {
    private val one = RoomId("one")
    private val other = RoomId("other")
    private val unknown = RoomId("unknown")
    private val walking = MeasuredWalks(mapOf(one to mapOf(other to 4))).among(emptyList())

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
    fun walk_newRoomInKnownHall_isMoreThanTheLongestTimeBetweenTheHalls() {
        assertEquals(WalkingTime(8, isEstimate = true), venue.between(newInA1, b1a))
        assertEquals(WalkingTime(10, isEstimate = true), venue.between(b1a, newInA1))
        assertEquals(WalkingTime(8, isEstimate = true), venue.between(newInA1, newInB1))
    }

    @Test
    fun walk_newRoomInTheSameHall_isMoreThanTheLongestTimeThere() {
        assertEquals(WalkingTime(5, isEstimate = true), venue.between(newInA1, a1a))
        assertEquals(WalkingTime(0, isEstimate = false), venue.between(newInA1, newInA1))
    }

    @Test
    fun walk_newRoomInHallWithShortOrNoListedTimes_isAtLeastThreeMinutes() {
        val other = Room(RoomId("new b1 too"), "New B1 too", Hall.B1, point = null)
        val times = measured.among(listOf(Room(newInB1, "New B1", Hall.B1, point = null), other))
        val nextToEachOther = MeasuredWalks(
            minutes = mapOf(a1a to mapOf(a1b to 0), a1b to mapOf(a1a to 0)),
            halls = mapOf(a1a to Hall.A1, a1b to Hall.A1),
        ).among(listOf(Room(newInA1, "New A1", Hall.A1, point = null)))

        assertEquals(WalkingTime(3, isEstimate = true), times.between(newInB1, b1a))
        assertEquals(WalkingTime(3, isEstimate = true), times.between(newInB1, other.id))
        assertEquals(WalkingTime(3, isEstimate = true), nextToEachOther.between(newInA1, a1a))
    }

    @Test
    fun walk_betweenListedRooms_isNoEstimate() {
        assertEquals(WalkingTime(4, isEstimate = false), venue.between(a1a, b1a))
        assertEquals(4, venue.minutes(a1a, b1a))
    }

    @Test
    fun walk_listedRoomWithoutTimes_isEstimatedToo() {
        assertEquals(WalkingTime(10, isEstimate = true), venue.between(b1WithoutTimes, a1a))
    }

    @Test
    fun walk_hallUnknownOrWithoutListedTimes_isUnknown() {
        val nowhere = Room(RoomId("nowhere"), "Nowhere", Hall.Unknown, point = null)
        val alsoNowhere = Room(RoomId("also nowhere"), "Also nowhere", Hall.Unknown, point = null)
        val inB7 = Room(RoomId("new b7"), "New", Hall.B7, point = null)
        val times = measured.among(listOf(nowhere, alsoNowhere, inB7))

        assertNull(times.between(nowhere.id, a1a))
        assertNull(times.between(nowhere.id, alsoNowhere.id))
        assertNull(times.between(inB7.id, a1a))
        assertNull(times.between(null, a1a))
    }

    @Test
    fun among_roomThatIsMeasured_keepsItsHall() {
        val moved = Room(b1WithoutTimes, "b1", Hall.A1, point = null)

        assertEquals(WalkingTime(10, isEstimate = true), measured.among(listOf(moved)).between(moved.id, a1a))
    }

    @Test
    fun walk_otherPace_takesAccordinglyLonger() {
        fun minutesAt(speed: Double?) = measured.among(emptyList(), speed).let { listOf(it.minutes(a1a, b1a), it.minutes(b1a, a1b), it.minutes(a1a, a1a)) }

        assertEquals(listOf<Int?>(4, 8, 0), minutesAt(null))
        assertEquals(listOf<Int?>(4, 8, 0), minutesAt(MeasuredWalks.SPEED))
        // The pace that Congress Navi starts with is so close that the minutes stay the same.
        assertEquals(listOf<Int?>(4, 8, 0), minutesAt(1.0))
        assertEquals(listOf<Int?>(7, 15, 0), minutesAt(MeasuredWalks.SPEED / 2))
        assertEquals(listOf<Int?>(2, 4, 0), minutesAt(MeasuredWalks.SPEED * 2))
        val slow = measured.among(listOf(Room(newInA1, "New A1", Hall.A1, point = null)), MeasuredWalks.SPEED / 2)
        assertEquals(WalkingTime(15, isEstimate = true), slow.between(newInA1, b1a))
    }

    private companion object {
        val a1a = RoomId("a1 a")
        val a1b = RoomId("a1 b")
        val b1a = RoomId("b1 a")
        val b1WithoutTimes = RoomId("b1 without times")
        val newInA1 = RoomId("new a1")
        val newInB1 = RoomId("new b1")

        val measured = MeasuredWalks(
            minutes = mapOf(
                a1a to mapOf(a1b to 2, b1a to 4),
                a1b to mapOf(a1a to 3, b1a to 6),
                b1a to mapOf(a1a to 5, a1b to 8),
            ),
            halls = mapOf(a1a to Hall.A1, a1b to Hall.A1, b1a to Hall.B1, b1WithoutTimes to Hall.B1),
        )
        val venue = measured.among(
            listOf(
                Room(newInA1, "New A1", Hall.A1, point = null),
                Room(newInB1, "New B1", Hall.B1, point = null),
            ),
        )
    }
}
