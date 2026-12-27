package app.taktfahrplan.feature.widget

import app.taktfahrplan.feature.widget.NextUpWidgetState.Next
import app.taktfahrplan.feature.widget.NextUpWidgetState.NothingNext
import app.taktfahrplan.feature.widget.NextUpWidgetState.Reason
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextUpWidgetStateTest {
    private val talk = session("talk", "27T14:20", "27T15:00")
    private val workshop = session("workshop", "27T15:00", "27T16:00", access)
    private val late = session("late", "27T20:00", "27T21:00")
    private val tomorrow = session("tomorrow", "28T11:00", "28T12:00")
    private val sessions = listOf(talk, workshop, late, tomorrow)

    @Test
    fun widgetState_nextGoing_showsLeavingTime() {
        val state = outlookOf(sessions, planOf(talk, late), room = access).stateAt("27T13:00") as Next

        assertEquals("Session talk", state.event.title)
        assertEquals(fork, state.event.room)
        assertEquals(Lead.LeaveAt(at("27T14:11"), isEstimate = false), state.lead)
    }

    @Test
    fun widgetState_timeToLeaveIsOver_staysTheSameUntilTheStart() {
        val outlook = outlookOf(sessions, planOf(talk), room = access)

        assertEquals(outlook.stateAt("27T14:00"), outlook.stateAt("27T14:11"))
        assertEquals(outlook.stateAt("27T14:00"), outlook.stateAt("27T14:19"))
    }

    @Test
    fun widgetState_wayFromAnotherEvent_isAnEstimate() {
        val state = outlookOf(sessions, planOf(workshop, late), room = null).stateAt("27T15:30") as Next

        assertEquals(Lead.LeaveAt(at("27T19:51"), isEstimate = true), state.lead)
    }

    @Test
    fun widgetState_unknownWay_showsTheStart() {
        val state = outlookOf(sessions, planOf(talk), room = null).stateAt("27T13:00") as Next

        assertEquals(Lead.StartsAt(at("27T14:20")), state.lead)
    }

    @Test
    fun widgetState_alreadyThere_showsTheStart() {
        val state = outlookOf(sessions, planOf(talk), room = fork).stateAt("27T13:00") as Next

        assertEquals(Lead.StartsAt(at("27T14:20")), state.lead)
    }

    @Test
    fun widgetState_justStarted_saysSinceWhen() {
        val state = outlookOf(sessions, planOf(talk), room = access).stateAt("27T14:22") as Next

        assertEquals(Lead.RunningSince(at("27T14:20")), state.lead)
    }

    @Test
    fun widgetState_overlap_showsTheOneToLeaveForFirst() {
        // The other one begins earlier, but in the room where the visitor is.
        val here = session("here", "27T14:15", "27T15:00", access)
        val outlook = outlookOf(listOf(here, talk), planOf(here, talk), room = access)

        val state = outlook.stateAt("27T14:00") as Next

        assertEquals("Session talk", state.event.title)
        assertEquals(listOf("Session here", "Session talk"), state.titles())
    }

    @Test
    fun widgetState_restOfDay_hasGapsAndNothingOfTomorrow() {
        val state = outlookOf(sessions, planOf(talk, workshop, late, tomorrow)).stateAt("27T13:00") as Next

        assertEquals(listOf("Session talk", "Session workshop", "240 min", "Session late"), state.titles())
    }

    @Test
    fun widgetState_runningEvent_staysInTheRestOfDay() {
        val state = outlookOf(sessions, planOf(talk, workshop)).stateAt("27T14:40") as Next

        assertEquals("Session workshop", state.event.title)
        assertEquals(listOf("Session talk", "Session workshop"), state.titles())
        assertEquals(listOf(true, false), state.today.map { (it as WidgetRow.Event).isRunning })
    }

    @Test
    fun widgetState_runningEventWithMaybeAfterIt_hasBoth() {
        val outlook = outlookOf(sessions, planOf(talk, maybe = listOf(workshop, late)), room = access)

        assertEquals(listOf("Session talk", "Session workshop", "Session late"), (outlook.stateAt("27T14:22") as Next).titles())
        assertEquals(at("27T15:00"), outlook.nextChangeAfter(at("27T14:59")))
    }

    @Test
    fun widgetState_ownEntry_isLikeAnEventWithoutId() {
        val dinner = own("Dinner", "27T18:00", "27T19:00")

        val state = outlookOf(sessions, planOf(own = listOf(dinner))).stateAt("27T13:00") as Next

        assertEquals("Dinner", state.event.title)
        assertNull(state.event.id)
    }

    @Test
    fun widgetState_cancelledEvent_isLeftOut() {
        val cancelled = talk.copy(cancelled = true)

        val state = outlookOf(listOf(cancelled, late), planOf(cancelled, late)).stateAt("27T13:00") as Next

        assertEquals(listOf("Session late"), state.titles())
    }

    @Test
    fun widgetState_movedEvent_hasTheNewTime() {
        val moved = talk.copy(start = at("27T17:00"), end = at("27T17:40"))

        val state = outlookOf(listOf(moved), planOf(talk), room = access).stateAt("27T13:00") as Next

        assertEquals(at("27T17:00"), state.event.start)
        assertEquals(at("27T16:51"), state.lead.time)
    }

    @Test
    fun widgetState_emptyPlan_offersProgramme() {
        assertEquals(NothingNext(Reason.EmptyPlan), outlookOf(sessions, planOf()).stateAt("27T13:00"))
        assertEquals(NothingNext(Reason.EmptyPlan), outlookOf(sessions, planOf()).stateAt("20T13:00"))
    }

    @Test
    fun widgetState_beforeCongress_showsWhatComesFirst() {
        val state = outlookOf(sessions, planOf(talk)).stateAt("20T13:00") as NothingNext

        assertEquals(Reason.BeforeCongress, state.reason)
        assertEquals("Session talk", state.later?.title)
    }

    @Test
    fun widgetState_afterCongress_isQuiet() {
        val state = outlookOf(sessions, planOf(talk, maybe = listOf(late))).stateAt("31T06:00")

        assertEquals(NothingNext(Reason.AfterCongress), state)
    }

    @Test
    fun widgetState_nothingLeftToday_showsWhatComesTomorrow() {
        val state = outlookOf(sessions, planOf(talk, tomorrow)).stateAt("27T16:00") as NothingNext

        assertEquals(Reason.NothingLeft, state.reason)
        assertEquals("Session tomorrow", state.later?.title)
    }

    @Test
    fun widgetState_onlyMaybes_countsThoseOfToday() {
        val plan = planOf(maybe = listOf(talk, workshop, late, tomorrow))

        fun maybesAt(time: String) = (outlookOf(sessions, plan).stateAt(time) as NothingNext).let { it.reason to it.maybes.size }
        assertEquals(Reason.NothingLeft to 3, maybesAt("27T13:00"))
        assertEquals(Reason.NothingLeft to 1, maybesAt("27T16:00"))
        assertEquals(Reason.BeforeCongress to 4, maybesAt("20T13:00"))
    }

    @Test
    fun widgetState_goingAndMaybe_hasBothInTheRestOfDay() {
        val state = outlookOf(sessions, planOf(late, maybe = listOf(talk, tomorrow))).stateAt("27T13:00") as Next

        assertEquals("Session late", state.event.title)
        assertEquals(listOf("Session talk", "Session late"), state.titles())
        assertEquals(listOf(true, false), state.today.map { (it as WidgetRow.Event).isMaybe })
    }

    @Test
    fun widgetState_withoutSchedule_saysSo() {
        assertEquals(NothingNext(Reason.NoSchedule), outlookOf(emptyList(), planOf()).stateAt("27T13:00"))
    }

    @Test
    fun widgetState_planOrScheduleNotRead_doesNotCallThePlanEmpty() {
        assertEquals(NothingNext(Reason.Unreadable), outlookOf(sessions, planOf(), isPlanRead = false).stateAt("27T13:00"))
        assertEquals(NothingNext(Reason.Unreadable), outlookOf(emptyList(), planOf(talk)).stateAt("27T13:00"))
    }

    @Test
    fun widgetState_dayChangesAtSix_bringsTheNextDay() {
        val outlook = outlookOf(sessions, planOf(tomorrow))

        assertEquals(Reason.NothingLeft, (outlook.stateAt("28T05:59") as NothingNext).reason)
        assertEquals("Session tomorrow", (outlook.stateAt("28T06:00") as Next).event.title)
        assertEquals(at("28T06:00"), outlook.nextChangeAfter(at("27T22:00")))
    }

    @Test
    fun nextChange_ofADay_areTheMomentsAtWhichItLooksDifferent() {
        val outlook = outlookOf(sessions, planOf(talk, workshop), room = access, setAt = "27T14:00")

        val changes = generateSequence(at("27T14:00")) { outlook.nextChangeAfter(it) }.drop(1).takeWhile { it < at("27T16:30") }

        // The talk starts, is no longer the next one and ends, just when the workshop starts. Then nothing is left.
        assertEquals(
            listOf("27T14:20", "27T14:25", "27T15:00", "27T15:05").map(::at),
            changes.toList(),
        )
    }

    @Test
    fun nextChange_position_countsUntilItIsTooOld() {
        val outlook = outlookOf(sessions, planOf(late), room = access, setAt = "27T12:00")

        assertEquals(at("27T15:00"), outlook.nextChangeAfter(at("27T13:00")))
    }

    /** Afterwards the way counts from the room of the session that has begun. */
    @Test
    fun nextChange_positionFromNavi_countsForFifteenMinutes() {
        val outlook = outlookOf(listOf(talk, late), planOf(talk, late), room = access, setAt = null, measuredAt = "27T14:15")

        assertEquals(at("27T14:30"), outlook.nextChangeAfter(at("27T14:25")))
    }

    @Test
    fun nextChange_roomChosenBeforeNaviMeasured_isWhenEachOfThemNoLongerCounts() {
        val outlook = outlookOf(listOf(late), planOf(late), room = access, setAt = "27T12:00", measuredAt = "27T14:55")

        assertEquals(at("27T15:00"), outlook.nextChangeAfter(at("27T14:56")))
        assertEquals(at("27T15:10"), outlook.nextChangeAfter(at("27T15:00")))
    }

    /** Where the visitor probably is follows from the last session for some time, and with it the time to leave. */
    @Test
    fun nextChange_afterTheEndOfASession_isWhenItsPlaceNoLongerCounts() {
        val first = session("first", "27T14:00", "27T15:00", access)
        val outlook = outlookOf(listOf(first, late), planOf(first, late))

        assertEquals(at("27T18:00"), outlook.nextChangeAfter(at("27T15:00")))
    }

    @Test
    fun nextChange_afterCongress_neverComes() {
        assertNull(outlookOf(sessions, planOf(talk)).nextChangeAfter(at("31T06:00")))
    }

    private fun Next.titles() = today.map {
        when (it) {
            is WidgetRow.Event -> it.event.title
            is WidgetRow.Free -> "${it.time / 1.minutes}".removeSuffix(".0") + " min"
        }
    }
}
