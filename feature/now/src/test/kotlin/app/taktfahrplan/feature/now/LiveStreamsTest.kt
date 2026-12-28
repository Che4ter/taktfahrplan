package app.taktfahrplan.feature.now

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.StreamRoom
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class LiveStreamsTest {
    private val inFork = session("fork", "27T14:00", "27T15:00", fork)
    private val inLounge = session("lounge", "27T14:10", "27T15:00", lounge)
    private val inAccess = session("access", "27T13:50", "27T14:50", access)
    private val next = session("next", "27T15:00", "27T16:00", fork)
    private val media = Media(
        streams = listOf(access, fork).associate { it.id to StreamRoom("https://streaming.media.ccc.de/40c3/${it.name}", isStreaming = true, onAir = null) },
        streamsLoaded = null,
        recordings = emptyMap(),
    )

    private fun streams(plan: Plan, time: String = "27T14:30", vararg sessions: Session = arrayOf(inFork, inLounge, inAccess, next)) =
        liveStreamsOf(momentOf(at(time), sessions.toList(), plan).outlook, media, at(time)).map { it.id.value }

    @Test
    fun liveStreams_plannedAndOnNow_areThoseWithAStream() {
        assertEquals(listOf("access", "fork"), streams(planOf(inFork, inLounge, inAccess, next)))
        assertEquals(listOf("next"), streams(planOf(inFork, inLounge, inAccess, next), "27T15:00"))
        assertEquals(emptyList<String>(), streams(planOf(inFork), "27T13:59"))
    }

    @Test
    fun liveStreams_notAttended_isLeftOut() {
        val plan = planOf(inFork, inAccess)
        val later = plan.copy(picks = plan.picks + (inFork.id to plan.picks.getValue(inFork.id).copy(state = PickState.WatchLater)))

        assertEquals(listOf("access"), streams(later))
        assertEquals(emptyList<String>(), streams(planOf()))
    }

    /** The visitor is in access, 10 minutes from fork. */
    private fun content(time: String, plan: Plan = planOf(), input: NowInput = NowInput()): NowUiState.Content {
        val moment = momentOf(at(time), listOf(inFork, inLounge, inAccess, next), plan, access)
        return contentOf(moment, emptyMap(), emptyList(), ColorMode.Kind, input, media)
    }

    private fun live(time: String, plan: Plan = planOf(), input: NowInput = NowInput()): List<String> =
        checkNotNull(content(time, plan, input).spontaneous).otherStreams(showsAllSoon = false, showsAllRunning = false).map { it.id.value }

    private fun NowUiState.Content.allIds(): List<String> = spontaneous.let(::checkNotNull)
        .run { startingSoon.shown(false) + running.shown(false) + otherStreams(showsAllSoon = false, showsAllRunning = false) }.map { it.id.value } + streams.map { it.id.value } + listOfNotNull(next?.id?.value)

    /** The two talks in fork follow each other, and everything is over at 16:00. */
    @Test
    fun content_anyMinuteAndPick_hasEveryStreamExactlyOnce() {
        val plans = listOf(planOf()) + PickState.entries.flatMap { state ->
            listOf(planOf(inFork, state = state), planOf(next, state = state), planOf(inFork, inAccess, next, state = state))
        }
        val streamed = listOf(inFork, inAccess, next)
        for (plan in plans) for (minute in 0..159) {
            val now = at("27T13:30") + minute.minutes
            val content = contentOf(
                momentOf(now, listOf(inFork, inLounge, inAccess, next), plan, access), emptyMap(), emptyList(), ColorMode.Kind, NowInput(), media,
            )
            val ids = content.allIds()
            val expected = streamed.filter { it.start - 10.minutes <= now && now < it.end }.map { it.id.value }
            assertEquals("$now ${plan.picks}", expected, expected.filter { id -> ids.count { it == id } == 1 })
            assertEquals("$now ${plan.picks}", ids.distinct(), ids)
        }
    }

    @Test
    fun live_notWorthTheWay_isOffered() {
        assertEquals(listOf("access", "fork"), live("27T14:45"))
        assertEquals(listOf("next"), live("27T15:45"))
    }

    @Test
    fun live_stillWorthTheWay_isOnlyInTheOtherList() {
        assertEquals(emptyList<String>(), live("27T14:20"))
    }

    @Test
    fun live_plannedTurnedDownOrOtherKind_isLeftOut() {
        assertEquals(listOf("access"), live("27T14:45", planOf(inFork)))
        assertEquals(listOf("access"), live("27T14:45", planOf(inFork, state = PickState.Maybe)))
        assertEquals(listOf("access", "fork"), live("27T14:45", planOf(inFork, state = PickState.WatchLater)))
        assertEquals(listOf("access"), live("27T14:45", planOf().copy(dismissed = setOf(inFork.repeatKey))))
        assertEquals(emptyList<String>(), live("27T14:45", input = NowInput(kinds = setOf(SessionKind.Tour))))
    }

    @Test
    fun liveStreams_cancelled_isLeftOut() {
        assertEquals(emptyList<String>(), streams(planOf(inFork), sessions = arrayOf(inFork.copy(cancelled = true))))
    }
}
