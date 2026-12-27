package app.taktfahrplan.feature.now

import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.StreamRoom
import org.junit.Assert.assertEquals
import org.junit.Test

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

    @Test
    fun liveStreams_cancelled_isLeftOut() {
        assertEquals(emptyList<String>(), streams(planOf(inFork), sessions = arrayOf(inFork.copy(cancelled = true))))
    }
}
