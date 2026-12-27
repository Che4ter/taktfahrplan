package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.going
import app.taktfahrplan.core.model.PlanFixtures.own
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class NextUpTest {
    private val now = at("14:04")

    private val walking = MeasuredWalks(mapOf(RoomId("here") to mapOf(RoomId("near") to 2, RoomId("far") to 10))).among(emptyList())

    @Test
    fun nextUp_goingPick_isLeftForInTimeToWalk() {
        val talk = session("talk", "14:20", "15:00", room = "far")
        val later = session("later", "16:00", "17:00", room = "far")

        val next = next(later, talk)

        assertEquals(NextUp(going(talk), walk = 10.minutes, overlapping = emptyList()), next)
        assertEquals(at("14:10"), next?.leaveAt)
        assertEquals(Departure.LeaveIn(6.minutes), next?.departureAt(now))
    }

    @Test
    fun departureAt_leavingTimeAndLater_isNowUntilTheStart() {
        val next = next(session("talk", "14:20", "15:00", room = "far"))

        assertEquals(Departure.LeaveIn(1.minutes), next?.departureAt(at("14:09")))
        assertEquals(Departure.LeaveNow, next?.departureAt(at("14:10")))
        assertEquals(Departure.LeaveNow, next?.departureAt(at("14:19")))
        assertEquals(Departure.Running(0.minutes), next?.departureAt(at("14:20")))
        assertEquals(Departure.Running(4.minutes), next?.departureAt(at("14:24")))
        // In the middle of a minute it is as at its start.
        assertEquals(Departure.LeaveIn(1.minutes), next?.departureAt(at("14:09") + 30.seconds))
        assertEquals(Departure.Running(0.minutes), next?.departureAt(at("14:20") + 30.seconds))
    }

    @Test
    fun departureAt_unknownWalkOrNone_countsToTheStart() {
        val talk = session("talk", "14:20", "15:00", room = "far")

        assertEquals(Departure.StartsIn(16.minutes), next(talk, from = null)?.departureAt(now))
        assertEquals(Departure.StartsIn(16.minutes), next(talk, from = "far")?.departureAt(now))
        assertEquals(Departure.StartsIn(1.minutes), next(talk, from = null)?.departureAt(at("14:19")))
    }

    @Test
    fun nextUp_ownEntry_isNext() {
        val dinner = own(1, "14:15", "15:00")
        val talk = session("talk", "15:20", "16:00")

        assertEquals(NextUp(dinner, walk = null, overlapping = emptyList()), next(talk, own = listOf(dinner)))
    }

    @Test
    fun nextUp_cancelledMaybeAndWatchLater_areSkipped() {
        val cancelled = session("cancelled", "14:10", "15:00", cancelled = true)
        val maybe = session("maybe", "14:15", "15:00")
        val later = session("later", "14:15", "15:00")
        val talk = session("talk", "14:30", "15:00")
        val plan = Plan(
            picks = mapOf(
                cancelled.id to PlanFixtures.planned(cancelled),
                maybe.id to PlanFixtures.planned(maybe, PickState.Maybe),
                later.id to PlanFixtures.planned(later, PickState.WatchLater),
                talk.id to PlanFixtures.planned(talk),
            ),
            own = emptyList(),
            dismissed = emptySet(),
        )

        val next = nextUp(listOf(cancelled, maybe, later, talk), now, RoomId("here"), plan, walking)

        assertEquals(NextUp(going(talk), walk = null, overlapping = emptyList()), next)
    }

    @Test
    fun nextUp_movedPick_hasItsCurrentTime() {
        val planned = session("talk", "14:10", "15:00")
        val moved = session("talk", "18:00", "19:00")
        val plan = Plan(mapOf(planned.id to PlanFixtures.planned(planned)), emptyList(), emptySet())

        assertEquals(at("18:00"), nextUp(listOf(moved), now, null, plan, walking)?.leaveAt)
    }

    @Test
    fun nextUp_overlap_isTheOneToLeaveForFirst() {
        val near = session("near", "14:20", "15:00", room = "near")
        val far = session("far", "14:25", "15:10", room = "far")
        val apart = session("apart", "15:10", "16:00", room = "far")

        assertEquals(NextUp(going(far), 10.minutes, listOf(going(near))), next(near, far, apart))
    }

    @Test
    fun nextUp_overlapWithRunningItem_namesIt() {
        val running = session("running", "13:00", "15:00")
        val over = session("over", "13:00", "14:00")
        val talk = session("talk", "14:20", "15:00")

        assertEquals(listOf(going(running)), next(running, over, talk)?.overlapping)
    }

    @Test
    fun nextUp_justStarted_staysForFiveMinutes() {
        val talk = session("talk", "14:00", "15:00", room = "far")
        val next = session("next", "15:00", "16:00", room = "far")

        assertEquals(going(talk), next(talk, next, now = at("14:04"))?.item)
        assertEquals(going(next), next(talk, next, now = at("14:05"))?.item)
    }

    @Test
    fun nextUp_justStartedButTimeToLeaveForAnother_isTheOther() {
        val talk = session("talk", "14:03", "14:10", room = "far")
        val other = session("other", "14:14", "15:00", room = "far")

        assertEquals(going(other), next(talk, other)?.item)
    }

    @Test
    fun nextUp_ownEntryWithRoom_hasAWalk() {
        val lunch = own(1, "14:30", "15:00", room = "far")

        assertEquals(NextUp(lunch, 10.minutes, emptyList()), next(own = listOf(lunch)))
    }

    @Test
    fun nextUp_newRoomInKnownHall_isLeftForByAnEstimate() {
        val times = MeasuredWalks(
            minutes = mapOf(RoomId("here") to mapOf(RoomId("far") to 10)),
            halls = mapOf(RoomId("here") to Hall.A1, RoomId("far") to Hall.B1),
        ).among(listOf(Room(RoomId("new"), "New", Hall.B1, point = null)))
        val talk = session("talk", "14:20", "15:00", room = "new")
        val plan = Plan(mapOf(talk.id to PlanFixtures.planned(talk)), emptyList(), emptySet())

        val next = nextUp(listOf(talk), now, RoomId("here"), plan, times)

        assertEquals(NextUp(going(talk), 12.minutes, emptyList(), isWalkEstimate = true), next)
        assertEquals(Departure.LeaveIn(4.minutes), next?.departureAt(now))
    }

    @Test
    fun nextUp_nothingLeft_isNull() {
        assertNull(next())
        assertNull(next(session("over", "13:00", "14:00"), session("running", "13:30", "15:00")))
    }

    @Test
    fun plannedAhead_severalItems_hasTheWayToEachInOrder() {
        val far = session("far", "18:00", "19:00", room = "far")
        val near = session("near", "14:20", "15:00", room = "near")
        val cancelled = session("cancelled", "16:00", "17:00", cancelled = true)
        val over = session("over", "13:00", "14:00")
        val dinner = own(1, "14:50", "16:00")
        val sessions = listOf(far, near, cancelled, over)
        val plan = Plan(sessions.associate { it.id to PlanFixtures.planned(it) }, listOf(dinner), emptySet())

        val ahead = plannedAhead(sessions, now, RoomId("here"), plan, walking)

        val expected = listOf(
            NextUp(going(near), 2.minutes, listOf(dinner)),
            NextUp(dinner, null, listOf(going(near))),
            NextUp(going(far), 10.minutes, emptyList()),
        )
        assertEquals(expected, ahead)
        assertEquals(expected.first(), nextUp(sessions, now, RoomId("here"), plan, walking))
    }

    @Test
    fun plannedAhead_walkByTheHalls_isAnEstimate() {
        val times = MeasuredWalks(
            minutes = mapOf(RoomId("here") to mapOf(RoomId("near") to 6)),
            halls = mapOf(RoomId("here") to Hall.B1, RoomId("near") to Hall.B7),
        ).among(listOf(Room(RoomId("new"), "new", Hall.B7, point = null)))
        val sessions = listOf(session("known", "15:00", "16:00", room = "near"), session("added", "16:00", "17:00", room = "new"))
        val plan = Plan(sessions.associate { it.id to PlanFixtures.planned(it) }, emptyList(), emptySet())

        val (known, added) = plannedAhead(sessions, now, RoomId("here"), plan, times)

        assertEquals(false, known.isWalkEstimate)
        assertEquals(true, added.isWalkEstimate)
        assertEquals(times.minutes(RoomId("here"), RoomId("new"))?.minutes, added.walk)
    }

    private fun next(
        vararg going: Session,
        own: List<PlanItem.Own> = emptyList(),
        from: String? = "here",
        now: Instant = this.now,
    ): NextUp? {
        val plan = Plan(going.associate { it.id to PlanFixtures.planned(it) }, own, emptySet())
        return nextUp(going.toList(), now, from?.let(::RoomId), plan, walking)
    }
}
