package app.taktfahrplan.feature.plan.shortlist

import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.feature.plan.berlin
import app.taktfahrplan.feature.plan.fork
import app.taktfahrplan.feature.plan.session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class ShortlistViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private val savedState = SavedStateHandle()
    private val workshops = Topic.OfKind(SessionKind.Workshop)

    private val opening = session("opening", "27T12:30", "27T13:00", SessionKind.MainStage)
    private val keynote = session("keynote", "27T13:00", "27T14:00", SessionKind.MainStage).copy(track = Track.Society)
    private val exploit = session("exploit", "27T14:00", "27T15:00", SessionKind.MainStage).copy(track = Track.Security)
    private val yoga1 = session("yoga1", "27T14:00", "27T15:00", title = "Yoga")
    private val yoga2 = session("yoga2", "27T18:00", "27T19:00", title = "Yoga")
    private val yoga3 = session("yoga3", "28T10:00", "28T11:00", title = "Yoga")
    private val lego = session("lego", "27T16:00", "27T17:00", title = "Lego")

    private lateinit var schedule: FakeScheduleRepository
    private lateinit var plan: FakePlanRepository

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun uiState_opened_startsWithTheFirstOfTheMainStage() = runTest {
        given()
        assertEquals(ShortlistUiState.Loading, viewModel().uiState.value)

        val content = open().content
        assertEquals(Topic.Start, content.topic)
        assertEquals("keynote", content.cardId)
        assertEquals(2 to 2, content.openCount to content.totalCount)
        assertFalse(content.canUndo)
    }

    @Test
    fun card_showsOverlapsRepeatsAndTextWithoutLinks() = runTest {
        given(yoga1.copy(abstract = LocalizedText(de = null, en = "Bring a [mat](https://example.org)")), yoga3, keynote, exploit)
        plan.setPick(exploit.id, PickState.Going)
        plan.setPick(keynote.id, PickState.Maybe)
        plan.saveOwn(PlanItem.Own(0, "Coffee", berlin("27T14:30"), berlin("27T14:45")))
        val viewModel = open()
        viewModel.selectTopic(workshops)
        runCurrent()

        val card = checkNotNull(viewModel.content.card)
        assertEquals(listOf("Session exploit", "Coffee"), card.overlaps)
        assertEquals(listOf(yoga3.start), card.repeats)
        assertEquals(fork, card.room)
        val text = checkNotNull(card.germanText)
        assertEquals("Bring a mat", text.text)
        assertFalse(text.hasLinkAnnotations(0, text.length))
    }

    @Test
    fun shortlistViewModel_no_hidesRepeats() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        runCurrent()
        assertEquals("yoga1", viewModel.content.cardId)
        assertEquals(2, viewModel.content.openCount)

        viewModel.vote(yoga1.id, Vote.No)
        runCurrent()

        assertEquals("lego", viewModel.content.cardId)
        assertEquals(1 to 2, viewModel.content.openCount to viewModel.content.totalCount)
        assertEquals(setOf(yoga1.repeatKey), plan.plan.first().dismissed)
    }

    @Test
    fun vote_maybeAndGoing_arePicksAndEndTheTopic() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Maybe)
        runCurrent()
        viewModel.vote(exploit.id, Vote.Going)
        runCurrent()

        assertEquals(mapOf(keynote.id to PickState.Maybe, exploit.id to PickState.Going), states())
        assertNull(viewModel.content.card)
        assertEquals(workshops, viewModel.content.nextTopic)
    }

    @Test
    fun vote_doubleTap_countsOnce() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        viewModel.vote(keynote.id, Vote.No)
        runCurrent()
        viewModel.vote(keynote.id, Vote.No)
        runCurrent()

        assertEquals(mapOf(keynote.id to PickState.Going), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun shortlistViewModel_undo_bringsCardBack() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        runCurrent()
        viewModel.vote(exploit.id, Vote.Going)
        runCurrent()
        viewModel.selectTopic(workshops)
        runCurrent()

        viewModel.undo()
        runCurrent()
        assertEquals(Topic.Start, viewModel.content.topic)
        assertEquals("exploit", viewModel.content.cardId)
        assertTrue(viewModel.content.canUndo)

        viewModel.undo()
        runCurrent()
        assertEquals("keynote", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptyMap<SessionId, PickState>(), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun shortlistViewModel_filterByTrack_countsOnlyTrack() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(Topic.OfTrack(Track.Security))
        runCurrent()

        assertEquals("exploit", viewModel.content.cardId)
        assertEquals(1 to 1, viewModel.content.openCount to viewModel.content.totalCount)
    }

    @Test
    fun nextTopic_startsOverAtTheEndAndIsMissingWhenAllIsDone() = runTest {
        given(keynote, lego)
        val viewModel = open()
        viewModel.selectTopic(Topic.OfTrack(Track.Entertainment))
        runCurrent()
        assertNull(viewModel.content.card)
        assertEquals(Topic.Start, viewModel.content.nextTopic)

        plan.setPick(keynote.id, PickState.Going)
        plan.dismiss(lego.repeatKey)
        runCurrent()
        assertNull(viewModel.content.nextTopic)
    }

    @Test
    fun vote_storageFails_isReportedAndKeepsTheCard() = runTest {
        given()
        val viewModel = open()
        plan.failing = true
        Vote.entries.forEach { vote ->
            viewModel.vote(keynote.id, vote)
            runCurrent()
            assertEquals("keynote", viewModel.content.cardId)
            viewModel.onFailureShown(failureOf(viewModel))
            runCurrent()
            assertNull(viewModel.content.failure)
        }

        plan.failing = false
        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        assertEquals("exploit", viewModel.content.cardId)
    }

    @Test
    fun undo_storageFails_canBeTriedAgain() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        runCurrent()
        plan.failing = true
        viewModel.undo()
        runCurrent()
        assertTrue(failureOf(viewModel).canUndo)
        assertEquals("exploit", viewModel.content.cardId)

        plan.failing = false
        viewModel.undo()
        runCurrent()
        assertEquals("keynote", viewModel.content.cardId)
    }

    @Test
    fun position_processDeath_isKept() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        runCurrent()
        viewModel.vote(yoga1.id, Vote.No)
        runCurrent()

        val restored = open().content
        assertEquals(workshops, restored.topic)
        assertEquals("lego", restored.cardId)
    }

    @Test
    fun card_syncBringsAnEarlierSession_stays() = runTest {
        given()
        val viewModel = open()
        assertEquals("keynote", viewModel.content.cardId)

        sync(opening, keynote, exploit)
        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(3, viewModel.content.openCount)

        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        assertEquals("opening", viewModel.content.cardId)
    }

    @Test
    fun card_syncMovesItBehindOthers_stays() = runTest {
        given()
        val viewModel = open()

        sync(exploit, lego, keynote.copy(start = berlin("27T20:00"), end = berlin("27T21:00")))

        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(berlin("27T20:00"), viewModel.content.card?.session?.start)
    }

    @Test
    fun card_syncBringsAnEarlierRepeat_stays() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        runCurrent()
        assertEquals("yoga1", viewModel.content.cardId)

        sync(session("yoga0", "27T12:30", "27T13:30", title = "Yoga"), yoga1, yoga2, lego)

        assertEquals("yoga1", viewModel.content.cardId)
        assertEquals(2, viewModel.content.openCount)
    }

    @Test
    fun card_processDeathThenSync_stays() = runTest {
        given()
        open()
        val saved = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
        sync(opening, keynote, exploit)

        assertEquals("keynote", open(saved).content.cardId)
    }

    @Test
    fun card_cancelledOrStarted_makesRoomForTheNext() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        assertEquals("opening", viewModel.content.cardId)

        sync(keynote, exploit)
        assertEquals("keynote", viewModel.content.cardId)

        clock.advanceBy(1.hours)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals("exploit", viewModel.content.cardId)
    }

    private suspend fun TestScope.sync(vararg sessions: Session) {
        schedule.serve(sessions.toList())
        assertEquals(SyncResult.Updated, schedule.sync())
        runCurrent()
    }

    private fun failureOf(viewModel: ShortlistViewModel) = checkNotNull(viewModel.content.failure)

    private fun given(vararg sessions: Session = arrayOf(keynote, exploit, yoga1, yoga2, yoga3, lego)) {
        schedule = FakeScheduleRepository(sessions.toList(), mapOf(fork.id to fork), clock)
        plan = FakePlanRepository(schedule)
    }

    private suspend fun states() = plan.plan.first().picks.mapValues { it.value.state }

    private fun viewModel(savedState: SavedStateHandle = this.savedState) =
        ShortlistViewModel(CongressDay.Day1, savedState, schedule, plan, FakeSettingsRepository(), clock, dispatcher)

    private fun TestScope.open(savedState: SavedStateHandle = this@ShortlistViewModelTest.savedState): ShortlistViewModel {
        val viewModel = viewModel(savedState)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val ShortlistViewModel.content get() = uiState.value as ShortlistUiState.Content

    private val ShortlistUiState.Content.cardId get() = card?.session?.id?.value
}
