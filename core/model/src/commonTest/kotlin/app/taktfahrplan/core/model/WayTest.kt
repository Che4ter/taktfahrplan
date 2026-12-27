package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class WayTest {
    private val start = Instant.fromEpochSeconds(1_798_381_200)
    private val room = Room(RoomId("room"), "Room", Hall.B4, MapPoint(214, 667.3, 299.33))
    private val session = PlanFixtures.session("talk", start, start, room = room.id.value)

    @Test
    fun wayTo_roomWithSlug_isTheSlug() {
        assertEquals(Way("one", start), session.wayTo(room.copy(slug = "one")))
    }

    @Test
    fun wayTo_roomWithoutSlug_isItsPointWithTheShortNameOfTheLevel() {
        val targets = listOf(2, 213, 214, 215, 216).map { session.wayTo(room.copy(point = MapPoint(it, 98.0, 299.33)))?.target }

        assertEquals(listOf("c:0:98.0:299.33", "c:z:98.0:299.33", "c:1:98.0:299.33", "c:2:98.0:299.33", "c:3:98.0:299.33"), targets)
    }

    /** One wrong part makes the other app ignore the whole link. */
    @Test
    fun wayTo_pointThatIsNotOnTheMap_isNone() {
        listOf(null, MapPoint(3, 300.0, 300.0), MapPoint(2, 97.9, 300.0), MapPoint(2, 300.0, 440.1), MapPoint(2, Double.NaN, 300.0))
            .forEach { assertNull(session.wayTo(room.copy(point = it)), "$it") }
    }

    @Test
    fun wayTo_sessionWithoutRoom_isThePlaceItNames() {
        val withoutRoom = session.copy(roomId = null)

        assertNull(withoutRoom.wayTo(null))
        assertEquals(Way("fossasia", start), withoutRoom.copy(mapSlug = "fossasia").wayTo(null))
    }

    @Test
    fun wayTo_ownEntry_isItsRoom() {
        val shift = PlanItem.Own(1, "Shift", start, start, room.id)

        assertEquals(Way("one", start), shift.wayTo(room.copy(slug = "one")))
        assertNull(shift.wayTo(null))
        assertEquals(Way("one", start), PlanFixtures.going(session).wayTo(room.copy(slug = "one")))
    }

    @Test
    fun wayTo_whatIsNext_isNoneForThoseWhoAreSurelyThere() {
        val room = room.copy(slug = "one")
        val next = NextUp(PlanFixtures.going(session), walk = Duration.ZERO, overlapping = emptyList())

        assertNull(next.wayTo(room))
        assertEquals(Way("one", start), next.copy(isWalkEstimate = true).wayTo(room))
        assertEquals(Way("one", start), next.copy(walk = 1.minutes).wayTo(room))
        assertEquals(Way("one", start), next.copy(walk = null).wayTo(room))
    }

    @Test
    fun wayTo_cancelledSession_isNone() {
        assertNull(session.copy(cancelled = true).wayTo(room))
    }

    @Test
    fun naviLink_hasOnlyWhatIsKnown() {
        val way = Way("one", start)

        assertEquals("congressnavi://to/one?start=1798381200", way.naviLink())
        assertEquals("congressnavi://to/one?from=c:0:1.5:2.0&free=1&start=1798381200", way.naviLink("c:0:1.5:2.0", stepFree = true))
    }

    @Test
    fun webLink_isThePlaceOnTheMap() {
        assertEquals("https://40c3.c3nav.de/l/c:1:667.3:299.33/", checkNotNull(session.wayTo(room)).webLink)
    }
}
