package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.own
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ReachableTest {
    private val now = at("15:00")

    private val walking = MeasuredWalks(
        mapOf(
            RoomId("here") to mapOf(RoomId("near") to 5, RoomId("mid") to 10, RoomId("far") to 30),
            RoomId("near") to mapOf(RoomId("far") to 20),
        ),
    ).among(emptyList())

    @Test
    fun reachable_tooFarAway_isExcluded() {
        val far = session("far", "15:20", "16:00", room = "far")
        val justInTime = session("justInTime", "15:30", "16:00", room = "far")

        assertEquals(listOf("justInTime"), soon(far, justInTime))
    }

    @Test
    fun reachable_walk_isReportedPerSession() {
        val near = session("near", "15:20", "16:00", room = "near")
        val unknown = session("unknown", "15:30", "16:00", room = "nowhere")

        assertEquals(
            listOf(ReachableSession(near, 5.minutes), ReachableSession(unknown, null)),
            result(listOf(near, unknown)).startingSoon,
        )
    }

    @Test
    fun reachable_unknownWalk_isIncluded() {
        val talk = session("talk", "15:05", "16:00", room = "far")

        assertEquals(listOf(ReachableSession(talk, null)), result(listOf(talk), from = null).startingSoon)
    }

    @Test
    fun reachable_startingNowOrEarlier_isNotStartingSoon() {
        assertEquals(emptyList(), soon(session("a", "15:00", "15:10"), session("b", "14:59", "15:10")))
    }

    @Test
    fun reachable_startAfterFreeTimeOrNinetyMinutes_isExcluded() {
        val atLimit = session("atLimit", "16:30", "17:00")
        val late = session("late", "16:31", "17:00")

        assertEquals(listOf("atLimit"), soon(atLimit, late, freeFor = 5.hours))
        assertEquals(emptyList(), soon(atLimit, freeFor = 1.hours))
    }

    @Test
    fun reachable_endingWellAfterFreeTime_isExcluded() {
        val fits = session("fits", "15:10", "16:15")
        val long = session("long", "15:10", "16:16")

        assertEquals(listOf("fits"), soon(fits, long, freeFor = 1.hours))
    }

    @Test
    fun reachable_order_isStartPlusWalkThenStartThenId() {
        val walked = session("walked", "15:20", "16:00", room = "mid")
        val later = session("later", "15:30", "16:00", room = "here")
        val b = session("b", "15:25", "16:00", room = "here")
        val a = session("a", "15:25", "16:00", room = "here")

        assertEquals(listOf("a", "b", "walked", "later"), soon(later, b, walked, a))
    }

    @Test
    fun reachable_unrecorded_ranksFirst() {
        val recorded = session("recorded", "15:20", "16:00")
        val unrecorded = session("unrecorded", "15:29", "16:00", recorded = false)

        assertEquals(listOf("unrecorded", "recorded"), soon(recorded, unrecorded))
    }

    @Test
    fun reachable_unrecordedOffTheMainStages_getsNoBonus() {
        val first = session("first", "15:20", "16:00")
        val workshop = session("workshop", "15:29", "16:00", recorded = false).copy(kind = SessionKind.Workshop)

        assertEquals(listOf("first", "workshop"), soon(first, workshop))
    }

    @Test
    fun reachable_maybe_ranksFirst() {
        val sooner = session("sooner", "15:10", "16:00")
        val maybe = session("maybe", "15:49", "16:30")

        assertEquals(listOf("maybe", "sooner"), soon(sooner, maybe, plan = plan(maybe to PickState.Maybe)))
    }

    @Test
    fun reachable_repeats_keepsBest() {
        val first = session("first", "15:10", "16:00", room = "far").copy(repeatKey = "yoga")
        val second = session("second", "15:30", "16:00", room = "far").copy(repeatKey = "yoga")
        val third = session("third", "15:40", "16:00", room = "far").copy(repeatKey = "yoga")

        assertEquals(listOf("second"), soon(third, second, first))
    }

    @Test
    fun reachable_cancelledOrDismissed_isExcluded() {
        val cancelled = session("cancelled", "15:10", "16:00", cancelled = true)
        val dismissed = session("dismissed", "15:10", "16:00")
        val running = session("running", "14:50", "16:00")
        val plan = plan(dismissed = setOf("dismissed", "running"))

        val result = result(listOf(cancelled, dismissed, running), plan = plan)

        assertEquals(ReachableSessions(emptyList(), emptyList()), result)
    }

    @Test
    fun reachable_dismissedButPicked_isIncluded() {
        val talk = session("talk", "15:10", "16:00")
        val plan = plan(talk to PickState.Maybe, dismissed = setOf("talk"))

        assertEquals(listOf("talk"), soon(talk, plan = plan))
    }

    @Test
    fun reachable_goingPick_isExcluded() {
        val soon = session("soon", "15:10", "16:00")
        val running = session("running", "14:50", "16:00")
        val plan = plan(soon to PickState.Going, running to PickState.Going)

        assertEquals(ReachableSessions(emptyList(), emptyList()), result(listOf(soon, running), plan = plan))
    }

    @Test
    fun reachable_otherKinds_areExcluded() {
        val talk = session("talk", "15:10", "16:00")
        val tour = session("tour", "15:10", "16:00").copy(kind = SessionKind.Tour)
        val running = session("running", "14:50", "16:00")

        val result = result(listOf(talk, tour, running), kinds = setOf(SessionKind.Tour))

        assertEquals(listOf("tour"), result.startingSoon.ids())
        assertEquals(emptyList(), result.stillWorthJoining)
    }

    @Test
    fun reachable_nextOwnEntry_limitsFreeTime() {
        val fits = session("fits", "15:10", "15:40")
        val long = session("long", "15:10", "15:41")
        val after = session("after", "15:41", "15:45")
        val plan = plan(own = listOf(own(1, "15:40", "17:00")))

        assertEquals(listOf("fits"), soon(fits, long, after, plan = plan))
    }

    @Test
    fun reachable_nextOwnEntryElsewhere_countsTheWay() {
        // Leaving for the entry takes 20 minutes from near.
        val fits = session("fits", "15:10", "15:40", room = "near")
        val long = session("long", "15:10", "15:41", room = "near")
        val running = session("running", "14:00", "17:00", room = "near")
        val dinner = own(1, "16:00", "17:00", room = "far")

        assertEquals(listOf("fits"), soon(fits, long, plan = plan(own = listOf(dinner))))
        assertEquals(
            emptyList(),
            result(listOf(running), plan = plan(own = listOf(dinner.copy(start = at("15:44"))))).stillWorthJoining.ids(),
        )
    }

    @Test
    fun reachable_severalOwnEntries_earliestLeaveWins() {
        val close = own(1, "15:50", "15:55", room = "near")
        val distant = own(2, "16:00", "17:00", room = "far")
        val fits = session("fits", "15:10", "15:40", room = "near")
        val over = session("over", "15:10", "15:41", room = "near")

        assertEquals(listOf("fits"), soon(fits, over, plan = plan(own = listOf(close, distant))))
    }

    @Test
    fun reachable_runningOwnEntry_doesNotLimit() {
        val talk = session("talk", "15:10", "16:00")

        assertEquals(listOf("talk"), soon(talk, plan = plan(own = listOf(own(1, "14:00", "15:30")))))
    }

    @Test
    fun reachable_nextGoingPick_limitsFreeTime() {
        val next = session("next", "16:00", "17:00", room = "far")
        // Leaving for the pick takes 20 minutes from near, so the free time ends at 15:40.
        val fits = session("fits", "15:10", "15:40", room = "near")
        val long = session("long", "15:10", "15:41", room = "near")

        assertEquals(listOf("fits"), soon(next, fits, long, plan = plan(next to PickState.Going)))
    }

    @Test
    fun reachable_overrunIntoGoingPick_isExcluded() {
        // The free time ends at 16:00, but the pick has to be left for at 16:10.
        val next = session("next", "16:30", "17:00", room = "far")
        val fits = session("fits", "15:10", "16:10", room = "near")
        val over = session("over", "15:10", "16:11", room = "near")

        assertEquals(listOf("fits"), soon(next, fits, over, freeFor = 1.hours, plan = plan(next to PickState.Going)))
    }

    @Test
    fun reachable_overrunIntoOwnEntry_isExcluded() {
        val fits = session("fits", "15:10", "16:10")
        val over = session("over", "15:10", "16:11")
        val plan = plan(own = listOf(own(1, "16:10", "17:00")))

        assertEquals(listOf("fits"), soon(fits, over, freeFor = 1.hours, plan = plan))
    }

    @Test
    fun reachable_joinBeforeNextPick_needsTwentyMinutes() {
        // Arriving at 15:05, and the way to the pick takes 20 minutes.
        val talk = session("talk", "14:00", "17:00", room = "near")
        fun joinable(pickStart: String): List<String> {
            val next = session("next", pickStart, "18:00", room = "far")
            return result(listOf(talk, next), plan = plan(next to PickState.Going)).stillWorthJoining.ids()
        }

        assertEquals(listOf("talk"), joinable("15:45"))
        assertEquals(emptyList(), joinable("15:44"))
    }

    @Test
    fun reachable_joinBeforeOwnEntry_needsTwentyMinutes() {
        val talk = session("talk", "14:00", "17:00", room = "near")
        fun joinable(entryStart: String): List<String> {
            val plan = plan(own = listOf(own(1, entryStart, "18:00")))
            return result(listOf(talk), plan = plan).stillWorthJoining.ids()
        }

        assertEquals(listOf("talk"), joinable("15:25"))
        assertEquals(emptyList(), joinable("15:24"))
    }

    @Test
    fun reachable_shortFreeTime_doesNotLimitJoining() {
        val talk = session("talk", "14:00", "17:00", room = "near")

        assertEquals(listOf("talk"), result(listOf(talk), freeFor = 1.minutes).stillWorthJoining.ids())
    }

    @Test
    fun reachable_movedGoingPick_limitsWithItsCurrentTime() {
        val planned = session("next", "15:20", "16:00")
        val moved = session("next", "17:00", "18:00")
        val talk = session("talk", "15:10", "16:00")

        assertEquals(listOf("talk"), soon(moved, talk, plan = plan(planned to PickState.Going)))
    }

    @Test
    fun reachable_cancelledGoingPick_doesNotLimit() {
        val cancelled = session("next", "15:20", "16:00", cancelled = true)
        val talk = session("talk", "15:10", "16:00")

        assertEquals(listOf("talk"), soon(cancelled, talk, plan = plan(cancelled to PickState.Going)))
    }

    @Test
    fun reachable_goingPickMissingInSchedule_doesNotLimit() {
        val gone = session("gone", "15:20", "16:00")
        val talk = session("talk", "15:10", "16:00")
        val running = session("running", "14:00", "16:00")

        val result = result(listOf(talk, running), plan = plan(gone to PickState.Going))

        assertEquals(listOf("talk"), result.startingSoon.ids())
        assertEquals(listOf("running"), result.stillWorthJoining.ids())
    }

    @Test
    fun reachable_goingPickInNewRoom_usesCurrentRoom() {
        val planned = session("next", "16:00", "17:00", room = "near")
        val moved = session("next", "16:00", "17:00", room = "far")
        // From near the way to the new room takes 20 minutes.
        val fits = session("fits", "15:10", "15:40", room = "near")
        val over = session("over", "15:10", "15:41", room = "near")

        assertEquals(listOf("fits"), soon(moved, fits, over, plan = plan(planned to PickState.Going)))
    }

    @Test
    fun reachable_maybeAndWatchLaterPicks_doNotLimit() {
        val maybe = session("maybe", "15:20", "16:00")
        val later = session("later", "15:20", "16:00")
        val talk = session("talk", "15:10", "16:00")
        val plan = plan(maybe to PickState.Maybe, later to PickState.WatchLater)

        assertEquals(listOf("maybe", "talk", "later"), soon(talk, maybe, later, plan = plan))
    }

    @Test
    fun reachable_watchLaterPick_isOffered() {
        val talk = session("talk", "15:10", "16:00")

        assertEquals(listOf("talk"), soon(talk, plan = plan(talk to PickState.WatchLater)))
    }

    @Test
    fun reachable_severalCommitments_earliestLeaveWins() {
        // From near the later pick has to be left for first, at 15:40.
        val close = session("close", "15:50", "17:00", room = "near")
        val distant = session("distant", "16:00", "17:00", room = "far")
        val fits = session("fits", "15:10", "15:40", room = "near")
        val over = session("over", "15:10", "15:41", room = "near")
        val plan = plan(close to PickState.Going, distant to PickState.Going, own = listOf(own(1, "16:30", "17:00")))

        assertEquals(listOf("fits"), soon(close, distant, fits, over, plan = plan))
    }

    @Test
    fun reachable_runningAlmostOver_isExcluded() {
        val enough = session("enough", "14:00", "15:25", room = "near")
        val over = session("over", "14:00", "15:24", room = "near")
        val ended = session("ended", "14:00", "15:00")

        assertEquals(listOf("enough"), result(listOf(enough, over, ended)).stillWorthJoining.ids())
    }

    @Test
    fun reachable_running_isSortedByWalkThenLaterStartThenId() {
        val far = session("far", "14:59", "17:00", room = "mid")
        val old = session("old", "14:00", "17:00", room = "near")
        val b = session("b", "14:30", "17:00", room = "near")
        val a = session("a", "14:30", "17:00", room = "near")
        val startingNow = session("now", "15:00", "17:00", room = "here")

        val result = result(listOf(far, old, b, a, startingNow))

        assertEquals(listOf("now", "a", "b", "old", "far"), result.stillWorthJoining.ids())
        assertEquals(emptyList(), result.startingSoon)
    }

    @Test
    fun reachable_running_putsUnknownWalksAfterKnownAndNoPlaceLast() {
        val noPlace = session("noPlace", "14:59", "17:00", room = null)
        val blank = session("blank", "14:58", "17:00", room = null).copy(locationText = " ")
        val assembly = session("assembly", "14:30", "17:00", room = null).copy(locationText = "SoS Prag")
        val unmeasured = session("unmeasured", "14:20", "17:00", room = "nowhere")
        val mid = session("mid", "14:00", "17:00", room = "mid")

        val sessions = listOf(noPlace, blank, assembly, unmeasured, mid)

        assertEquals(
            listOf("mid", "assembly", "unmeasured", "noPlace", "blank"),
            result(sessions).stillWorthJoining.ids(),
        )
        // Without a room every walk is unknown, and what has no place is still the last.
        assertEquals(
            listOf("assembly", "unmeasured", "mid", "noPlace", "blank"),
            result(sessions, from = null).stillWorthJoining.ids(),
        )
    }

    @Test
    fun reachable_startingSoon_putsUnknownWalksAfterKnownAndNoPlaceLast() {
        val noPlace = session("noPlace", "15:05", "16:00", room = null)
        val unmeasured = session("unmeasured", "15:10", "16:00", room = "nowhere")
        val mid = session("mid", "15:40", "16:30", room = "mid")

        assertEquals(listOf("mid", "unmeasured", "noPlace"), soon(noPlace, unmeasured, mid))
    }

    @Test
    fun reachable_repeats_keepsTheOneWithAKnownWalk() {
        val unknown = session("unknown", "14:50", "17:00", room = null).copy(repeatKey = "yoga")
        val known = session("known", "14:00", "17:00", room = "mid").copy(repeatKey = "yoga")

        assertEquals(listOf("known"), result(listOf(unknown, known)).stillWorthJoining.ids())
    }

    @Test
    fun reachable_newRoomInKnownHall_hasEstimatedWalk() {
        val walking = MeasuredWalks(
            minutes = mapOf(RoomId("here") to mapOf(RoomId("near") to 5, RoomId("far") to 30)),
            halls = mapOf(RoomId("here") to Hall.A1, RoomId("near") to Hall.B1, RoomId("far") to Hall.B1),
        ).among(listOf(Room(RoomId("new"), "New", Hall.B1, point = null)))
        val tooLate = session("tooLate", "15:31", "16:00", room = "new")
        val inTime = session("inTime", "15:32", "16:00", room = "new")

        val found = reachable(listOf(tooLate, inTime), now, RoomId("here"), 3.hours, plan(), walking)

        assertEquals(listOf(ReachableSession(inTime, 32.minutes, isWalkEstimate = true)), found.startingSoon)
    }

    @Test
    fun reachable_runningRepeats_keepsNearest() {
        val far = session("far", "14:50", "17:00", room = "mid").copy(repeatKey = "yoga")
        val near = session("near", "14:00", "17:00", room = "near").copy(repeatKey = "yoga")

        assertEquals(listOf("near"), result(listOf(far, near)).stillWorthJoining.ids())
    }

    private fun result(
        sessions: List<Session>,
        from: RoomId? = RoomId("here"),
        freeFor: Duration = 3.hours,
        plan: Plan = plan(),
        kinds: Set<SessionKind> = emptySet(),
    ): ReachableSessions = reachable(sessions, now, from, freeFor, plan, walking, kinds)

    private fun soon(vararg sessions: Session, freeFor: Duration = 3.hours, plan: Plan = plan()): List<String> =
        result(sessions.toList(), freeFor = freeFor, plan = plan).startingSoon.ids()

    private fun List<ReachableSession>.ids(): List<String> = map { it.session.id.value }

    private fun plan(
        vararg picks: Pair<Session, PickState>,
        own: List<PlanItem.Own> = emptyList(),
        dismissed: Set<String> = emptySet(),
    ): Plan = Plan(
        picks = picks.associate { (session, state) -> session.id to PlanFixtures.planned(session, state) },
        own = own,
        dismissed = dismissed,
    )
}
