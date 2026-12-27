package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.going
import app.taktfahrplan.core.model.PlanFixtures.maybe
import app.taktfahrplan.core.model.PlanFixtures.own
import app.taktfahrplan.core.model.PlanFixtures.planned
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals

class PlanOverlapsTest {
    private val talk = session("talk", "14:00", "15:00")

    @Test
    fun overlapsWith_goingAndOwn_areCertainAndMaybeIsPossible() {
        val late = session("late", "14:30", "15:30")
        val early = session("early", "13:30", "14:01")
        val dinner = own(1, "14:10", "14:20")
        val plan = plan(planned(late), planned(early, PickState.Maybe), own = listOf(dinner))

        assertEquals(
            PlanOverlaps(certain = listOf(dinner, going(late)), possible = listOf(maybe(early))),
            plan.overlapsWith(talk, listOf(talk, late, early, session("unplanned", "14:00", "15:00"))),
        )
    }

    @Test
    fun overlapsWith_itselfTouchingTimesAndWatchLater_isNothing() {
        val before = session("before", "13:00", "14:00")
        val after = session("after", "15:00", "16:00")
        val later = session("later", "14:00", "15:00")
        val plan = plan(planned(talk), planned(before), planned(after), planned(later, PickState.WatchLater))

        assertEquals(PlanOverlaps.None, plan.overlapsWith(talk, listOf(talk, before, after, later)))
    }

    @Test
    fun overlapsWith_movedPick_countsWithItsCurrentTime() {
        val moved = session("moved", "18:00", "19:00")
        val nowHere = moved.copy(start = at("14:30"), end = at("15:30"))

        assertEquals(listOf(going(nowHere)), plan(planned(moved)).overlapsWith(talk, listOf(talk, nowHere)).certain)
        assertEquals(PlanOverlaps.None, plan(planned(nowHere)).overlapsWith(talk, listOf(talk, moved)))
    }

    @Test
    fun overlapsWith_cancelledSessions_isNothing() {
        val other = session("other", "14:00", "15:00")

        assertEquals(PlanOverlaps.None, plan(planned(other)).overlapsWith(talk, listOf(talk, other.copy(cancelled = true))))
        assertEquals(PlanOverlaps.None, plan(planned(other)).overlapsWith(talk.copy(cancelled = true), listOf(other)))
    }

    private fun plan(vararg picks: PlannedSession, own: List<PlanItem.Own> = emptyList()) =
        Plan(picks.associateBy { it.id }, own, dismissed = emptySet())
}
