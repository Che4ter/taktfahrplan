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
}
