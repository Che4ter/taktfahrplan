package app.taktfahrplan.feature.plan.shortlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.taktfahrplan.core.data.PlanChange
import app.taktfahrplan.core.data.PlanDecisions
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.repeatKeyOf
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.feature.plan.LatePlanRepository
import app.taktfahrplan.feature.plan.berlin
import app.taktfahrplan.feature.plan.fork
import app.taktfahrplan.feature.plan.session
import app.taktfahrplan.feature.plan.settle
import app.taktfahrplan.feature.plan.untilPlanIsRead
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

    /** The topic and card of every state, to notice what is there only for a moment. */
    private val seen = mutableListOf<Pair<Topic, String?>>()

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
    fun uiState_firstStartFailed_saysWhyAndCanBeRetried() = runTest {
        schedule = FakeScheduleRepository(clock = clock)
        plan = FakePlanRepository(schedule)
        val viewModel = open()
        assertEquals(ShortlistUiState.Loading, viewModel.uiState.value)

        schedule.syncError = SyncError.Server
        schedule.sync()
        settle()
        assertEquals(ShortlistUiState.Offline(SyncError.Server, retrying = false), viewModel.uiState.value)

        schedule.syncError = null
        schedule.syncDuration = 1.seconds
        schedule.serve(listOf(keynote, exploit), mapOf(fork.id to fork))
        viewModel.retry()
        settle()
        assertEquals(ShortlistUiState.Offline(SyncError.Server, retrying = true), viewModel.uiState.value)

        advanceTimeBy(1.seconds)
        settle()
        assertEquals("keynote", viewModel.content.cardId)
    }

    @Test
    fun card_showsOverlapsRepeatsAndTextWithoutLinks() = runTest {
        val quiz = session("quiz", "27T14:50", "27T15:30")
        given(yoga1.copy(abstract = LocalizedText(de = null, en = "Bring a [mat](https://example.org)")), yoga3, exploit, quiz)
        plan.setPick(exploit.id, PickState.Going)
        plan.setPick(quiz.id, PickState.Maybe)
        plan.saveOwn(PlanItem.Own(0, "Coffee", berlin("27T14:30"), berlin("27T14:45")))
        val viewModel = open()
        viewModel.selectTopic(workshops)
        settle()

        val card = checkNotNull(viewModel.content.card)
        assertEquals(listOf("Session exploit", "Coffee"), card.overlaps.certain.map { it.title })
        assertEquals(listOf("Session quiz"), card.overlaps.possible.map { it.title })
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
        settle()
        assertEquals("yoga1", viewModel.content.cardId)
        assertEquals(2, viewModel.content.openCount)

        viewModel.vote(yoga1.id, Vote.No)
        settle()

        assertEquals("lego", viewModel.content.cardId)
        assertEquals(1 to 2, viewModel.content.openCount to viewModel.content.totalCount)
        assertEquals(setOf(yoga1.repeatKey), plan.plan.first().dismissed)
    }

    @Test
    fun vote_maybeAndGoing_arePicksAndEndTheTopic() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Maybe)
        settle()
        viewModel.vote(exploit.id, Vote.Going)
        settle()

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
        settle()
        viewModel.vote(keynote.id, Vote.No)
        settle()

        assertEquals(mapOf(keynote.id to PickState.Going), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun vote_leftRightAfterIt_isStored() = runTest {
        given()
        val stored = plan
        val slow = object : PlanRepository by stored {
            override suspend fun change(
                known: Collection<PlannedSession>,
                next: (PlanDecisions) -> PlanDecisions,
            ): PlanChange {
                delay(1.milliseconds)
                return stored.change(known, next)
            }
        }
        val viewModel = open(planRepository = slow)
        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        viewModel.vote(exploit.id, Vote.Maybe)
        runCurrent()

        viewModel.viewModelScope.cancel()
        settle()

        assertEquals(mapOf(keynote.id to PickState.Going, exploit.id to PickState.Maybe), states())
    }

    @Test
    fun skip_storesNothingAndGoesOnWithTheOthers() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.Skip)
        settle()

        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(3 to 3, viewModel.content.openCount to viewModel.content.totalCount)
        assertEquals(emptyMap<SessionId, PickState>(), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun skip_onlySkippedOnesLeft_saysSoOnceAPassAndShowsThemAgain() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.Skip)
        settle()
        viewModel.vote(keynote.id, Vote.Going)
        settle()
        viewModel.vote(exploit.id, Vote.Skip)
        settle()
        assertNull(viewModel.content.card)
        assertEquals(setOf(opening.repeatKey, exploit.repeatKey), viewModel.content.skipped)

        viewModel.showSkipped()
        settle()
        assertEquals("opening", viewModel.content.cardId)
        assertEquals(emptySet<String>(), viewModel.content.skipped)

        viewModel.vote(opening.id, Vote.No)
        settle()
        assertEquals("exploit", viewModel.content.cardId)
        viewModel.vote(exploit.id, Vote.Skip)
        settle()
        assertNull(viewModel.content.card)
        assertEquals(setOf(exploit.repeatKey), viewModel.content.skipped)
    }

    @Test
    fun skip_undone_returnsToTheCardInTheOrderOfTheAnswers() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.No)
        settle()
        viewModel.vote(keynote.id, Vote.Skip)
        settle()
        viewModel.vote(exploit.id, Vote.Going)
        settle()

        viewModel.undo()
        settle()
        assertEquals("exploit", viewModel.content.cardId)
        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(setOf(opening.repeatKey), plan.plan.first().dismissed)
        viewModel.undo()
        settle()
        assertEquals("opening", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_afterTheSkippedOnesAreBack_takesBackTheLastAnswer() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        settle()
        viewModel.vote(exploit.id, Vote.Skip)
        settle()
        viewModel.showSkipped()
        settle()

        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptyMap<SessionId, PickState>(), states())
    }

    @Test
    fun skip_doubleTap_skipsOneCard() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.Skip)
        viewModel.vote(opening.id, Vote.Skip)
        settle()

        assertEquals("keynote", viewModel.content.cardId)
        viewModel.undo()
        settle()
        assertFalse(viewModel.content.canUndo)
    }

    @Test
    fun skip_repeatedEvent_doesNotBringItsRepetition() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        settle()
        viewModel.vote(yoga1.id, Vote.Skip)
        settle()
        assertEquals("lego", viewModel.content.cardId)

        sync(yoga2, keynote, exploit, lego)
        viewModel.vote(lego.id, Vote.No)
        settle()
        assertNull(viewModel.content.card)
    }

    @Test
    fun nextTopic_skippedOnes_comeAfterTheOthers() = runTest {
        given(keynote, exploit, lego)
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.vote(exploit.id, Vote.Skip)
        settle()
        assertEquals(workshops, viewModel.content.nextTopic)

        viewModel.selectTopic(workshops)
        settle()
        viewModel.vote(lego.id, Vote.No)
        settle()
        assertEquals(Topic.OfTrack(Track.Security), viewModel.content.nextTopic)
    }

    @Test
    fun skip_rotationOrNewStart_isKeptOrForgotten() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Skip)
        settle()
        viewModel.vote(exploit.id, Vote.Skip)
        settle()
        // The screen comes back to the same view model after a rotation.
        assertNull(viewModel.uiState.first { it is ShortlistUiState.Content }.let { it as ShortlistUiState.Content }.card)

        val saved = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
        assertEquals(emptySet<String>(), open(saved).content.skipped)
    }

    @Test
    fun shortlistViewModel_undo_bringsCardBack() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.vote(exploit.id, Vote.Going)
        settle()
        viewModel.selectTopic(workshops)
        settle()

        viewModel.undo()
        settle()
        assertEquals(Topic.Start, viewModel.content.topic)
        assertEquals("exploit", viewModel.content.cardId)
        assertTrue(viewModel.content.canUndo)

        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptyMap<SessionId, PickState>(), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_twiceInARow_returnsToTheFirstCard() = runTest {
        given(opening, keynote, exploit, lego)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.No)
        settle()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        assertEquals("exploit", viewModel.content.cardId)

        viewModel.undo()
        viewModel.undo()
        settle()

        assertEquals("opening", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_fromAnotherTopic_showsNothingInBetween() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        settle()
        viewModel.vote(yoga1.id, Vote.Going)
        settle()
        assertEquals("lego", viewModel.content.cardId)
        sync(session("tea", "27T15:00", "27T15:30"), keynote, yoga1, yoga2, lego)
        viewModel.selectTopic(Topic.Start)
        settle()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.selectTopic(workshops)
        settle()
        seen.clear()

        viewModel.undo()
        settle()

        assertEquals(listOf(Topic.Start to "keynote"), seen.distinct())
    }

    @Test
    fun undo_anEarlierSessionIsNew_showsNothingInBetween() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        sync(opening, keynote, exploit)
        assertEquals("exploit", viewModel.content.cardId)
        seen.clear()

        viewModel.undo()
        settle()

        assertEquals(listOf("keynote"), seen.map { it.second }.distinct())
    }

    @Test
    fun undo_rightAfterTheVote_returnsToTheCard() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        viewModel.undo()
        settle()

        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_topicSelectedBeforeThePlanArrives_staysThere() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.undo()
        runCurrent()
        viewModel.selectTopic(workshops)
        settle()

        assertEquals(workshops to "yoga1", viewModel.content.topic to viewModel.content.cardId)
    }

    @Test
    fun undo_cardIsGoneMeanwhile_neitherWaitsNorBlocks() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.No)
        settle()
        sync(keynote, exploit)

        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)

        viewModel.vote(keynote.id, Vote.Going)
        settle()
        assertEquals("exploit", viewModel.content.cardId)
    }

    @Test
    fun vote_beforeThePlanArrives_takesNoSecondVoteAndDoesNotReturn() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        assertEquals("exploit", viewModel.content.cardId)
        assertEquals(1, viewModel.content.openCount)
        assertTrue(viewModel.content.canUndo)
        viewModel.vote(keynote.id, Vote.No)
        settle()

        assertEquals(listOf("keynote", "exploit"), seen.map { it.second }.distinct())
        assertEquals("exploit", seen.last().second)
        assertEquals(mapOf(keynote.id to PickState.Going), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_fromAnotherTopicBeforeThePlanArrives_returnsToTheCardForGood() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        untilPlanIsRead()
        viewModel.selectTopic(workshops)
        runCurrent()
        viewModel.undo()
        settle()

        assertEquals(Topic.Start to "keynote", viewModel.content.topic to viewModel.content.cardId)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun vote_topicLeftAndBackBeforeThePlanArrives_isNotAskedAgain() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        viewModel.selectTopic(workshops)
        runCurrent()
        viewModel.selectTopic(Topic.Start)
        runCurrent()

        assertEquals("exploit", viewModel.content.cardId)
        assertEquals(1, viewModel.content.openCount)
        viewModel.vote(keynote.id, Vote.No)
        settle()
        assertEquals(mapOf(keynote.id to PickState.Going), states())
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun vote_sessionRenamedBeforeThePlanArrives_canBeUndone() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        settle()
        viewModel.vote(yoga1.id, Vote.No)
        runCurrent()
        val title = "Morning yoga"
        val renamed = yoga1.copy(title = title, repeatKey = repeatKeyOf(yoga1.id, yoga1.kind, title))
        sync(renamed, keynote, exploit, lego)

        viewModel.undo()
        settle()
        assertEquals("yoga1", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun vote_pickRemovedElsewhereBeforeThePlanIsRead_doesNotBlock() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        runCurrent()
        plan.setPick(keynote.id, null)
        settle()
        assertEquals("exploit" to 2, viewModel.content.cardId to viewModel.content.openCount)

        viewModel.vote(exploit.id, Vote.No)
        settle()
        assertEquals("keynote", viewModel.content.cardId)
        viewModel.undo()
        settle()
        assertEquals("exploit", viewModel.content.cardId)
        assertEquals(emptySet<String>(), plan.plan.first().dismissed)
    }

    @Test
    fun undo_thenPickedElsewhere_showsTheNextCard() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)

        plan.setPick(keynote.id, PickState.Maybe)
        settle()
        assertEquals("exploit", viewModel.content.cardId)
    }

    @Test
    fun undo_theVoteWasNotStored_leavesTheOneBefore() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.Going)
        settle()
        plan.failing = true
        viewModel.vote(keynote.id, Vote.No)
        viewModel.undo()
        settle()
        plan.failing = false

        assertEquals("keynote", viewModel.content.cardId)
        assertEquals(mapOf(opening.id to PickState.Going), states())
        viewModel.undo()
        settle()
        assertEquals("opening", viewModel.content.cardId)
        assertEquals(emptyMap<SessionId, PickState>(), states())
    }

    @Test
    fun undo_twiceWhileStorageFails_canBothBeTriedAgain() = runTest {
        given(opening, keynote, exploit)
        val viewModel = open()
        viewModel.vote(opening.id, Vote.No)
        settle()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        plan.failing = true
        viewModel.undo()
        viewModel.undo()
        settle()
        assertEquals("exploit", viewModel.content.cardId)
        assertTrue(failureOf(viewModel).canUndo)

        plan.failing = false
        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)
        viewModel.undo()
        settle()
        assertEquals("opening", viewModel.content.cardId)
        assertFalse(viewModel.content.canUndo)
    }

    @Test
    fun undo_pickedDifferentlyMeanwhile_leavesThatAndTheCardAway() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.Going)
        settle()
        plan.setPick(keynote.id, PickState.Maybe)
        settle()

        viewModel.undo()
        settle()
        assertEquals(mapOf(keynote.id to PickState.Maybe), states())
        assertEquals("exploit", viewModel.content.cardId)
    }

    @Test
    fun undo_storageFailsFromAnotherTopic_staysInThatTopic() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.selectTopic(workshops)
        settle()
        plan.failing = true
        viewModel.undo()
        settle()

        assertEquals(workshops to "yoga1", viewModel.content.topic to viewModel.content.cardId)
        assertTrue(viewModel.content.canUndo)
    }

    @Test
    fun undo_processDeathBeforeThePlanArrives_returnsToTheCard() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        viewModel.selectTopic(workshops)
        settle()
        viewModel.undo()
        runCurrent()
        val saved = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })

        val restored = open(saved)
        settle()
        assertEquals(Topic.Start to "keynote", restored.content.topic to restored.content.cardId)
    }

    @Test
    fun shortlistViewModel_filterByTrack_countsOnlyTrack() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(Topic.OfTrack(Track.Security))
        settle()

        assertEquals("exploit", viewModel.content.cardId)
        assertEquals(1 to 1, viewModel.content.openCount to viewModel.content.totalCount)
    }

    @Test
    fun nextTopic_startsOverAtTheEndAndIsMissingWhenAllIsDone() = runTest {
        given(keynote, lego)
        val viewModel = open()
        viewModel.selectTopic(Topic.OfTrack(Track.Entertainment))
        settle()
        assertNull(viewModel.content.card)
        assertEquals(Topic.Start, viewModel.content.nextTopic)

        plan.setPick(keynote.id, PickState.Going)
        plan.dismiss(lego.repeatKey)
        settle()
        assertNull(viewModel.content.nextTopic)
    }

    @Test
    fun vote_storageFails_isReportedAndKeepsTheCard() = runTest {
        given()
        val viewModel = open()
        plan.failing = true
        (Vote.entries - Vote.Skip).forEach { vote ->
            viewModel.vote(keynote.id, vote)
            settle()
            assertEquals("keynote", viewModel.content.cardId)
            viewModel.onFailureShown(failureOf(viewModel))
            settle()
            assertNull(viewModel.content.failure)
        }

        plan.failing = false
        viewModel.vote(keynote.id, Vote.Going)
        settle()
        assertEquals("exploit", viewModel.content.cardId)
    }

    @Test
    fun undo_storageFails_canBeTriedAgain() = runTest {
        given()
        val viewModel = open()
        viewModel.vote(keynote.id, Vote.No)
        settle()
        plan.failing = true
        viewModel.undo()
        settle()
        assertTrue(failureOf(viewModel).canUndo)
        assertEquals("exploit", viewModel.content.cardId)

        plan.failing = false
        viewModel.undo()
        settle()
        assertEquals("keynote", viewModel.content.cardId)
    }

    @Test
    fun position_processDeath_isKept() = runTest {
        given()
        val viewModel = open()
        viewModel.selectTopic(workshops)
        settle()
        viewModel.vote(yoga1.id, Vote.No)
        settle()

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
        settle()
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
        settle()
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
        settle()
        assertEquals("exploit", viewModel.content.cardId)
    }

    private suspend fun TestScope.sync(vararg sessions: Session) {
        schedule.serve(sessions.toList())
        assertEquals(SyncResult.Updated, schedule.sync())
        settle()
    }

    private fun failureOf(viewModel: ShortlistViewModel) = checkNotNull(viewModel.content.failure)

    private fun given(vararg sessions: Session = arrayOf(keynote, exploit, yoga1, yoga2, yoga3, lego)) {
        schedule = FakeScheduleRepository(sessions.toList(), mapOf(fork.id to fork), clock)
        plan = FakePlanRepository(schedule)
    }

    private suspend fun states() = plan.plan.first().picks.mapValues { it.value.state }

    private fun viewModel(savedState: SavedStateHandle = this.savedState, planRepository: PlanRepository = plan) =
        ShortlistViewModel(
            CongressDay.Day1, savedState, schedule, LatePlanRepository(planRepository), FakeSettingsRepository(), clock, dispatcher,
        )

    private fun TestScope.open(
        savedState: SavedStateHandle = this@ShortlistViewModelTest.savedState,
        planRepository: PlanRepository = plan,
    ): ShortlistViewModel {
        val viewModel = viewModel(savedState, planRepository)
        backgroundScope.launch {
            viewModel.uiState.collect { if (it is ShortlistUiState.Content) seen += it.topic to it.cardId }
        }
        settle()
        return viewModel
    }

    private val ShortlistViewModel.content get() = uiState.value as ShortlistUiState.Content

    private val ShortlistUiState.Content.cardId get() = card?.session?.id?.value
}
