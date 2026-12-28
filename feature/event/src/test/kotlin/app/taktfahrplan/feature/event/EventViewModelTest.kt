package app.taktfahrplan.feature.event

import androidx.compose.ui.text.AnnotatedString
import app.taktfahrplan.core.data.PlanDecisions
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanOverlaps
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.data.PlanChange as StoredChange
import app.taktfahrplan.core.data.SessionWithRoom
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class EventViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private val talk = session("talk", "27T14:00", "27T15:00", SessionKind.MainStage).copy(recordingPlanned = true)

    private val media = FakeMediaRepository(clock = clock)
    private val news = FakePlanNewsRepository()

    private lateinit var schedule: FakeScheduleRepository
    private lateinit var plan: FakePlanRepository
    private lateinit var storage: FailingPlanRepository

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun uiState_beforeTheFirstData_isLoading() = runTest {
        given(talk)

        assertEquals(EventUiState.Loading, viewModel().uiState.value)
    }

    @Test
    fun uiState_openedFromAListWithTheSession_showsItAtOnce() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)

        backgroundScope.launch { schedule.sessions.collect {} }
        runCurrent()

        val viewModel = viewModel(known = schedule.knownSession(talk.id))
        assertEquals(talk, viewModel.content.session)
        assertEquals(ColorMode.Track, viewModel.content.colorMode)
        assertEquals(fork, viewModel.content.room)

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals(PickState.Going, viewModel.content.pick)
        assertEquals(ColorMode.Track, viewModel.content.colorMode)
    }

    @Test
    fun uiState_knownId_showsSessionAndRoom() = runTest {
        given(talk)
        val content = open("talk").content

        assertEquals(talk, content.session)
        assertEquals(fork, content.room)
        assertNull(content.pick)
        assertEquals(ColorMode.Track, content.colorMode)
    }

    @Test
    fun open_newSession_isNoLongerNew() = runTest {
        given(talk)
        val added = listOf("one", "two").map { talk.copy(id = SessionId(it)) }
        schedule.serve(added + talk)
        schedule.sync()

        open("one")

        assertEquals(setOf(SessionId("two")), schedule.newSessions.first())
    }

    /** The host deleted it and entered it again while the screen was open, or before a tap on an old link. */
    @Test
    fun uiState_plannedSessionEnteredAgain_showsTheNewOne() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)
        val open = open("talk")
        val again = talk.copy(id = SessionId("again"))
        schedule.serve(listOf(again))
        schedule.sync()
        runCurrent()

        for (viewModel in listOf(open, open("talk"))) {
            assertEquals(again, viewModel.content.session)
            assertEquals(PickState.Going, viewModel.content.pick)
        }

        open.togglePick(PickState.Going)
        runCurrent()
        assertEquals(emptyMap<SessionId, PickState>(), plan.plan.first().picks)
        assertEquals(again, open.content.session)
        assertNull(open.content.pick)
    }

    @Test
    fun uiState_enteredAgainButListedToo_showsTheOneThatWasTapped() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)
        val again = talk.copy(id = SessionId("again"))
        schedule.serve(listOf(again))
        schedule.sync()
        schedule.serve(listOf(talk, again))
        schedule.sync()

        assertEquals(talk, open("talk").content.session)
        assertEquals(again, open("again").content.session)
    }

    @Test
    fun uiState_unknownId_showsNotFound() = runTest {
        given(talk)

        assertEquals(EventUiState.NotFound, open("unknown").uiState.value)
    }

    @Test
    fun uiState_unknownIdDuringFirstLoad_waitsForTheSchedule() = runTest {
        given()
        schedule.serve(listOf(talk), mapOf(fork.id to fork))
        schedule.syncDuration = 1.minutes
        val viewModel = open("talk")
        backgroundScope.launch { schedule.sync() }

        runCurrent()
        assertEquals(EventUiState.Loading, viewModel.uiState.value)
        advanceTimeBy(2.minutes)
        assertEquals(talk, viewModel.content.session)
    }

    @Test
    fun uiState_unknownIdBeforeTheFirstLoad_isLoading() = runTest {
        given()

        assertEquals(EventUiState.Loading, open("talk").uiState.value)
    }

    @Test
    fun uiState_unknownIdAndFirstLoadFailed_saysWhyAndCanBeRetried() = runTest {
        given()
        val viewModel = open("talk")
        schedule.syncError = SyncError.Offline
        schedule.sync()
        runCurrent()
        assertEquals(EventUiState.NotLoaded(SyncError.Offline, retrying = false), viewModel.uiState.value)

        schedule.syncError = SyncError.Server
        schedule.sync()
        runCurrent()
        assertEquals(EventUiState.NotLoaded(SyncError.Server, retrying = false), viewModel.uiState.value)

        schedule.syncError = null
        schedule.syncDuration = 1.minutes
        schedule.serve(listOf(talk), mapOf(fork.id to fork))
        viewModel.retry()
        runCurrent()
        assertEquals(EventUiState.NotLoaded(SyncError.Server, retrying = true), viewModel.uiState.value)
        advanceTimeBy(2.minutes)
        assertEquals(talk, viewModel.content.session)
    }

    @Test
    fun uiState_unknownIdAndLaterLoadFailed_showsNotFound() = runTest {
        given(talk)
        schedule.syncError = SyncError.Offline
        schedule.sync()

        assertEquals(EventUiState.NotFound, open("unknown").uiState.value)
    }

    @Test
    fun texts_appLanguageFirst_otherwiseTheOther() = runTest {
        given(talk.copy(abstract = LocalizedText(de = "Kurz", en = "Short"), description = LocalizedText(de = "Mehr *dazu*", en = " ")))
        val content = open("talk").content

        assertEquals(listOf("Kurz", "Mehr dazu"), content.germanTexts.shown())
        assertEquals(listOf("Short", "Mehr dazu"), content.englishTexts.shown())
        assertEquals("en", content.englishTexts.abstract!!.language())
        assertEquals("de", content.englishTexts.description!!.language())
    }

    @Test
    fun texts_descriptionRepeatsTheAbstract_abstractIsLeftOut() = runTest {
        given(talk.copy(abstract = LocalizedText(de = null, en = "Short"), description = LocalizedText(de = null, en = "Short and long")))

        assertEquals(listOf(null, "Short and long"), open("talk").content.englishTexts.shown())
    }

    private fun EventTexts.shown() = listOf(abstract?.text, description?.text)

    private fun AnnotatedString.language() = spanStyles.firstNotNullOf { it.item.localeList }.single().language

    @Test
    fun eventViewModel_setWatchLater_updatesPlan() = runTest {
        given(talk)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.WatchLater)
        runCurrent()

        assertEquals(PickState.WatchLater, plan.plan.first().picks[talk.id]?.state)
        assertEquals(PickState.WatchLater, viewModel.content.pick)
        assertEquals(PickState.WatchLater, (viewModel.content.lastChange as PickChange.Saved).state)
    }

    @Test
    fun togglePick_activeState_removesThePick() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Going)
        runCurrent()

        assertNull(viewModel.content.pick)
        assertTrue(plan.plan.first().picks.isEmpty())
    }

    @Test
    fun undo_removedPick_bringsItBack() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Maybe)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Maybe)
        runCurrent()
        viewModel.undo()
        runCurrent()

        assertEquals(PickState.Maybe, viewModel.content.pick)
        assertNull(viewModel.content.lastChange)
    }

    @Test
    fun togglePick_sessionThatWasTurnedDown_bringsItBack() = runTest {
        given(talk)
        plan.dismiss(talk.repeatKey)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Maybe)
        runCurrent()

        assertEquals(PickState.Maybe, viewModel.content.pick)
        assertTrue(plan.plan.first().dismissed.isEmpty())
    }

    @Test
    fun togglePick_storageFails_isReportedAndKeepsThePick() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Maybe)
        val viewModel = open("talk")
        storage.isFailing = true
        viewModel.togglePick(PickState.Going)
        runCurrent()

        assertFalse((viewModel.content.lastChange as PickChange.Failed).canUndo)
        assertEquals(PickState.Maybe, viewModel.content.pick)
    }

    @Test
    fun undo_storageFails_canBeTriedAgain() = runTest {
        given(talk)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Going)
        runCurrent()
        storage.isFailing = true
        viewModel.undo()
        runCurrent()
        assertTrue((viewModel.content.lastChange as PickChange.Failed).canUndo)

        storage.isFailing = false
        viewModel.undo()
        runCurrent()
        assertNull(viewModel.content.pick)
        assertNull(viewModel.content.lastChange)
    }

    @Test
    fun onChangeShown_lastChange_disappears() = runTest {
        given(talk)
        val viewModel = open("talk")
        viewModel.togglePick(PickState.Going)
        runCurrent()
        viewModel.onChangeShown(checkNotNull(viewModel.content.lastChange))
        runCurrent()

        assertNull(viewModel.content.lastChange)
        assertEquals(PickState.Going, viewModel.content.pick)
    }

    @Test
    fun overlaps_goingAndOwn_areApartFromMaybe() = runTest {
        val going = session("going", "27T14:30", "27T15:30")
        val maybe = session("maybe", "27T13:30", "27T14:01")
        val later = session("later")
        given(talk, going, maybe, later, session("unplanned"))
        plan.setPick(going.id, PickState.Going)
        plan.setPick(maybe.id, PickState.Maybe)
        plan.setPick(later.id, PickState.WatchLater)
        plan.setPick(talk.id, PickState.Going)
        plan.saveOwn(PlanItem.Own(0, "Dinner", berlin("27T14:10"), berlin("27T14:20")))

        val overlaps = open("talk").content.overlaps
        assertEquals(listOf("Dinner", "Session going"), overlaps.certain.map { it.title })
        assertEquals(listOf("Session maybe"), overlaps.possible.map { it.title })
    }

    @Test
    fun overlaps_movedAndCancelledPicks_useTheCurrentSchedule() = runTest {
        val away = session("away")
        val moved = session("moved", "27T18:00", "27T19:00")
        val gone = session("gone")
        given(talk, away, moved, gone)
        listOf(away, moved, gone).forEach { plan.setPick(it.id, PickState.Going) }
        val viewModel = open("talk")
        assertEquals(listOf("Session away", "Session gone"), viewModel.content.overlaps.certain.map { it.title })

        val nowHere = moved.copy(start = berlin("27T14:30"), end = berlin("27T15:30"))
        schedule.serve(listOf(talk, away.copy(start = berlin("28T14:00"), end = berlin("28T15:00")), nowHere))
        schedule.sync()
        runCurrent()

        assertEquals(listOf(PlanItem.Picked(nowHere, PickState.Going)), viewModel.content.overlaps.certain)
    }

    @Test
    fun overlaps_cancelledSession_hasNone() = runTest {
        val going = session("going")
        given(talk, going)
        plan.setPick(going.id, PickState.Going)
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        schedule.serve(listOf(going))
        schedule.sync()
        runCurrent()

        assertTrue(viewModel.content.session.cancelled)
        assertEquals(PlanOverlaps.None, viewModel.content.overlaps)
    }

    @Test
    fun uiState_repeats_listsOnlyFuture() = runTest {
        val runs = listOf("27T11:00", "28T10:00", "27T14:00", "29T10:00", "29T12:00", "30T10:00", "30T12:00")
            .mapIndexed { index, start -> session("run$index", start, start, title = "Yoga #$index") }
        given(*runs.toTypedArray(), session("other"))

        assertEquals(listOf("run2", "run3", "run4", "run5"), open("run1").content.repeats.map { it.id.value })
    }

    @Test
    fun repeats_timePasses_areLeftOutWhileOpen() = runTest {
        given(session("a", title = "Yoga"), session("b", "28T10:00", "28T11:00", title = "Yoga"))
        val viewModel = open("a")
        assertEquals(1, viewModel.content.repeats.size)

        clock.advanceBy(24.hours)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(emptyList<Session>(), viewModel.content.repeats)
    }

    @Test
    fun uiState_nobodyCollects_theTimeStandsStill() = runTest {
        given(session("a", title = "Yoga"), session("b", "28T10:00", "28T11:00", title = "Yoga"))
        val viewModel = viewModel("a")
        val screen = launch { viewModel.uiState.collect {} }
        runCurrent()
        screen.cancel()
        advanceTimeBy(1.minutes)

        clock.advanceBy(24.hours)
        advanceTimeBy(10.minutes)
        runCurrent()
        assertEquals(1, viewModel.content.repeats.size)
    }

    @Test
    fun uiState_cancelledPickRemoved_staysOpenAndCanBeUndone() = runTest {
        given(talk, session("other"))
        plan.setPick(talk.id, PickState.Going)
        val viewModel = open("talk")
        schedule.serve(listOf(session("other")))
        schedule.sync()
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)

        viewModel.togglePick(PickState.Going)
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)
        assertNull(viewModel.content.pick)
        assertNotNull(viewModel.content.lastChange)

        viewModel.undo()
        runCurrent()
        assertEquals(PickState.Going, viewModel.content.pick)
    }

    @Test
    fun uiState_openSessionReinstated_isNoLongerCancelled() = runTest {
        given(talk, session("other"))
        val viewModel = open("talk")
        schedule.serve(listOf(session("other")))
        schedule.sync()
        runCurrent()
        assertTrue(viewModel.content.session.cancelled)

        schedule.serve(listOf(talk, session("other")))
        schedule.sync()
        runCurrent()
        assertFalse(viewModel.content.session.cancelled)
    }

    @Test
    fun change_ofThisSession_isShown() = runTest {
        given(talk)
        val viewModel = open("talk")
        val change = UnseenChange(PlanChange.Reinstated(talk.id, talk.title, talk.start, talk.end, SessionPlace(fork.id, null)), null)
        news.report(listOf(UnseenChange(PlanChange.Cancelled(SessionId("other"), "Other"), null), change))
        runCurrent()

        assertEquals(change, viewModel.content.change)
    }

    @Test
    fun media_duringSession_isLive() = runTest {
        given(talk)
        val page = "https://streaming.media.ccc.de/40c3/fork"
        media.serve(Media(mapOf(fork.id to StreamRoom(page, isStreaming = true, onAir = talk.id)), streamsLoaded = null, emptyMap()))
        val viewModel = open("talk")
        assertEquals(MediaState.None, viewModel.content.media)

        media.refreshStreams()
        runCurrent()
        assertEquals(MediaState.StreamFrom(talk.start), viewModel.content.media)

        clock.advanceBy(talk.start - 10.minutes - clock.now())
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(MediaState.StreamFrom(talk.start, page), viewModel.content.media)

        clock.advanceBy(talk.start - clock.now())
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(MediaState.Live(page), viewModel.content.media)
    }

    @Test
    fun watched_fromTheStartOn_canBeMarkedAndTakenBack() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.WatchLater)
        val viewModel = open("talk")
        assertNull(viewModel.content.isWatched)

        clock.advanceBy(talk.start - clock.now())
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(false, viewModel.content.isWatched)

        viewModel.setWatched(true)
        runCurrent()
        assertEquals(true, viewModel.content.isWatched)

        viewModel.undo()
        runCurrent()
        assertEquals(false, viewModel.content.isWatched)
    }

    @Test
    fun watched_attendedSession_onlyOnceThereIsARecording() = runTest {
        given(talk)
        plan.setPick(talk.id, PickState.Going)
        clock.advanceBy(talk.end - clock.now())
        val viewModel = open("talk")
        assertNull(viewModel.content.isWatched)

        media.serve(Media(emptyMap(), streamsLoaded = null, mapOf(talk.id to "https://media.ccc.de/v/40c3-talk")))
        media.refreshRecordings()
        runCurrent()

        assertEquals(false, viewModel.content.isWatched)
    }

    @Test
    fun media_loadedBetweenTwoMinutes_countsAtOnce() = runTest {
        given(talk)
        clock.advanceBy(talk.start + 10.minutes - clock.now())
        val stream = StreamRoom("https://streaming.media.ccc.de/40c3/fork", isStreaming = true, onAir = null)
        media.serve(Media(mapOf(fork.id to stream), streamsLoaded = null, emptyMap()))
        val viewModel = open("talk")

        // The screen still has the time of the last full minute.
        clock.advanceBy(45.seconds)
        media.refreshStreams()
        runCurrent()

        assertEquals(MediaState.RecordingPending, viewModel.content.media)
    }

    private fun given(vararg sessions: Session) {
        schedule = FakeScheduleRepository(sessions.toList(), mapOf(fork.id to fork), clock)
        plan = FakePlanRepository(schedule)
        storage = FailingPlanRepository(plan)
    }

    private fun viewModel(id: String = "talk", known: SessionWithRoom? = null) = EventViewModel(
        sessionId = SessionId(id),
        scheduleRepository = schedule,
        planRepository = storage,
        settingsRepository = FakeSettingsRepository(Settings(colorMode = ColorMode.Track)),
        mediaRepository = media,
        planNews = news,
        clock = clock,
        known = known,
        dispatcher = dispatcher,
    )

    private fun TestScope.open(id: String): EventViewModel {
        val viewModel = viewModel(id)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private val EventViewModel.content get() = uiState.value as EventUiState.Content
}

/** Passes everything on to [delegate], unless the device is told to fail. */
private class FailingPlanRepository(private val delegate: PlanRepository) : PlanRepository by delegate {
    var isFailing = false

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): StoredChange {
        if (isFailing) throw StorageException(IllegalStateException("The test asked for it"))
        return delegate.change(known, next)
    }
}
