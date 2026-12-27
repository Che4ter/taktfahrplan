package app.taktfahrplan.feature.schedule

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.savedstate.SavedState
import androidx.savedstate.read
import androidx.savedstate.serialization.encodeToSavedState
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.feature.schedule.calendar.SessionItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class) // reason: control of virtual time has no stable API
@RunWith(RobolectricTestRunner::class) // For the real Bundle behind the saved state.
class ScheduleViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val lounge = Room(RoomId("lounge"), "c3lounge", Hall.A2, point = null)
    private val sessions = listOf(
        session("d1", "27T14:00"),
        session("d2", "28T14:00", kind = SessionKind.MainStage, track = Track.Security),
        session("d2night", "29T01:30"),
        session("d4", "30T14:00"),
    )

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    /** The screen that shows a ViewModel over fakes. */
    private inner class Screen(
        private val scope: TestScope,
        val clock: FakeClock = clockAt("28T12:00"),
        val schedule: FakeScheduleRepository = FakeScheduleRepository(sessions, rooms, clock),
        val plan: FakePlanRepository = FakePlanRepository(schedule),
        savedState: SavedStateHandle = SavedStateHandle(),
        val settings: FakeSettingsRepository = FakeSettingsRepository(),
        val news: FakePlanNewsRepository = FakePlanNewsRepository(),
        whatsNext: WhatsNext = whatsNext(schedule, plan, clock, dispatcher),
    ) {
        val viewModel = ScheduleViewModel(schedule, plan, settings, news, whatsNext, clock, savedState, dispatcher)
        private var collection = scope.backgroundScope.launch { viewModel.uiState.collect {} }

        init {
            scope.runCurrent()
        }

        val state: ScheduleUiState
            get() = viewModel.uiState.value

        val content: ScheduleUiState.Content
            get() = state as ScheduleUiState.Content

        val ids: List<String>
            get() = content.listGroups.flatMap { group -> group.rows.map { it.id.value } }

        fun act(action: ScheduleViewModel.() -> Unit) {
            viewModel.action()
            scope.runCurrent()
        }

        fun hide() = collection.cancel()

        /** The screen off and on again after [duration], most of which the phone slept through with all its timers. */
        fun sleep(duration: Duration) {
            hide()
            scope.advanceTimeBy(2.seconds)
            clock.advanceBy(duration)
            clock.onAppVisible()
            collection = scope.backgroundScope.launch { viewModel.uiState.collect {} }
            scope.runCurrent()
        }
    }

    @Test
    fun day_duringTheCongress_isToday() = runTest(dispatcher) {
        assertEquals(CongressDay.Day2, Screen(this, clockAt("29T05:00")).content.day)
    }

    @Test
    fun day_beforeAndAfterTheCongress_isTheFirstOrLast() = runTest(dispatcher) {
        assertEquals(CongressDay.Day1, Screen(this, clockAt("26T12:00")).content.day)
        assertEquals(CongressDay.Day4, Screen(this, clockAt("31T06:00")).content.day)
    }

    @Test
    fun selectDay_otherDay_clearsOnlyTheStartWindow() = runTest(dispatcher) {
        val screen = Screen(this)
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), startFrom = LocalTime(12, 0))
        screen.act { setFilter(filter) }

        screen.act { selectDay(CongressDay.Day2) }
        assertEquals(filter, screen.content.filter)

        screen.act { selectDay(CongressDay.Day1) }
        assertEquals(filter.copy(startFrom = null), screen.content.filter)
        assertEquals(listOf("d1"), screen.ids)
    }

    @Test
    fun showNow_otherDayWithQueryAndWindow_showsTheRunningGroup() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("28T14:30"))
        screen.act {
            selectDay(CongressDay.Day4)
            setFilter(ScheduleFilter(startUntil = LocalTime(12, 0)))
            search("nothing like this")
        }

        screen.act { showNow() }

        assertEquals(CongressDay.Day2, screen.content.day)
        assertEquals(ScheduleFilter(), screen.content.filter)
        val now = screen.content.listGroups.single { it.id == screen.content.nowGroupId }
        assertEquals(listOf("d2"), now.rows.map { it.id.value })
    }

    @Test
    fun showNow_nextMorning_showsTheNewDay() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("29T05:59"))
        screen.act { selectDay(CongressDay.Day4) }
        screen.act { showNow() }
        assertEquals(CongressDay.Day2, screen.content.day)

        screen.clock.advanceBy(1.minutes)
        advanceTimeBy(61.seconds)
        assertEquals(CongressDay.Day3, screen.content.day)
    }

    @Test
    fun selectDay_currentDay_goesOnWithTheDate() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val screen = Screen(this, clockAt("28T23:00"), savedState = handle)
        screen.act { selectDay(CongressDay.Day2) }
        assertEquals(CongressDay.Day2, screen.content.day)

        screen.sleep(7.hours)
        assertEquals(CongressDay.Day3, screen.content.day)
        assertEquals(CongressDay.Day3, Screen(this, screen.clock, savedState = handle.afterProcessDeath()).content.day)
    }

    @Test
    fun selectDay_anotherDay_countsUntilTheCurrentOneIsOver() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val screen = Screen(this, clockAt("28T23:00"), savedState = handle)
        screen.act { selectDay(CongressDay.Day4) }

        screen.sleep(6.hours + 59.minutes)
        assertEquals(CongressDay.Day4, screen.content.day)
        assertEquals(CongressDay.Day4, Screen(this, screen.clock, savedState = handle.afterProcessDeath()).content.day)

        screen.sleep(1.minutes)
        assertEquals(CongressDay.Day3, screen.content.day)
        assertEquals(CongressDay.Day3, Screen(this, screen.clock, savedState = handle.afterProcessDeath()).content.day)
    }

    @Test
    fun startWindow_nextCongressDay_isGoneWithoutTheRestOfTheFilter() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val screen = Screen(this, clockAt("28T20:00"), savedState = handle)
        val evening = ScheduleFilter(kinds = setOf(SessionKind.Workshop), startFrom = LocalTime(18, 0), startUntil = LocalTime(22, 0))
        screen.act { setFilter(evening) }

        screen.sleep(9.hours + 59.minutes)
        assertEquals(evening, screen.content.filter)
        assertEquals(evening, Screen(this, screen.clock, savedState = handle.afterProcessDeath()).content.filter)

        screen.sleep(1.minutes)
        assertEquals(CongressDay.Day3, screen.content.day)
        assertEquals(evening.with(StartWindow.Any), screen.content.filter)
        val restored = Screen(this, screen.clock, savedState = handle.afterProcessDeath())
        assertEquals(evening.with(StartWindow.Any), restored.content.filter)

        restored.act { toggleKind(SessionKind.Tour) }
        assertEquals(StartWindow.Any, restored.content.filter.startWindow)
    }

    @Test
    fun nextTwoHours_nextCongressDay_areGone() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("28T23:00"))
        screen.act { setFilter(ScheduleFilter(), followsNow = true) }

        screen.sleep(11.hours)

        assertEquals(ScheduleFilter(), screen.content.filter)
        assertEquals(false, screen.content.followsNow)
    }

    @Test
    fun showNow_outsideTheCongress_isNotOffered() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("26T12:00"))

        assertNull(screen.content.today)
        screen.act { showNow() }
        assertEquals(CongressDay.Day1, screen.content.day)
    }

    @Test
    fun setFilter_whileSearching_keepsTheQuery() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.act { search("session d2") }
        assertEquals(listOf("d2", "d2night"), screen.ids)

        screen.act { setFilter(ScheduleFilter(tracks = setOf(Track.Security))) }
        assertEquals(listOf("d2"), screen.ids)

        screen.act { resetFilter() }
        assertEquals(ScheduleFilter(query = "session d2"), screen.content.filter)
    }

    @Test
    fun toggleKind_twiceQuickly_countsBoth() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.act {
            toggleKind(SessionKind.Workshop)
            toggleKind(SessionKind.Tour)
            toggleTrack(Track.Art)
            toggleKind(SessionKind.Workshop)
        }

        assertEquals(ScheduleFilter(kinds = setOf(SessionKind.Tour), tracks = setOf(Track.Art)), screen.content.filter)
    }

    @Test
    fun setColorMode_track_isStored() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.act { setColorMode(ColorMode.Track) }

        assertEquals(ColorMode.Track, screen.content.colorMode)
        assertEquals(ColorMode.Track, screen.settings.settings.first().colorMode)
    }

    @Test
    fun setColorMode_storageFails_keepsTheModeAndSaysSo() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.settings.failing = true

        screen.act { setColorMode(ColorMode.Track) }

        assertEquals(ColorMode.Kind, screen.content.colorMode)
        assertTrue(screen.content.lastChange is PickChange.Failed)
    }

    @Test
    fun scheduleViewModel_pickInList_updatesPlan() = runTest(dispatcher) {
        val screen = Screen(this)
        val id = SessionId("d2")

        screen.act { setPick(id, PickState.Going) }

        assertEquals(PickState.Going, screen.plan.plan.first().picks[id]?.state)
        assertEquals(PickState.Going, screen.content.listGroups.first().rows.single().pick)
        assertEquals(PickState.Going, (screen.content.lastChange as PickChange.Saved).state)
    }

    @Test
    fun setPick_twice_keepsThePick() = runTest(dispatcher) {
        val screen = Screen(this)
        val id = SessionId("d2")
        screen.act {
            setPick(id, PickState.Maybe)
            setPick(id, PickState.Maybe)
        }
        assertEquals(PickState.Maybe, screen.plan.plan.first().picks[id]?.state)

        screen.act { setPick(id, null) }
        assertTrue(screen.plan.plan.first().picks.isEmpty())
    }

    @Test
    fun turnDown_pickedSession_leavesTheListUntilUndone() = runTest(dispatcher) {
        val screen = Screen(this)
        val id = SessionId("d2")
        screen.act { setPick(id, PickState.Maybe) }

        screen.act { setTurnedDown(id, true) }
        assertTrue(screen.plan.plan.first().picks.isEmpty())
        assertTrue("d2" !in screen.ids)

        screen.act { undo() }
        assertEquals(PickState.Maybe, screen.content.listGroups.first().rows.first().pick)
    }

    @Test
    fun setTurnedDown_false_bringsTheSessionBackUntilUndone() = runTest(dispatcher) {
        val screen = Screen(this)
        val id = SessionId("d2")
        screen.act { setTurnedDown(id, true) }
        screen.act { setFilter(ScheduleFilter(showDismissed = true)) }
        assertTrue(screen.content.row(id).turnedDown)

        screen.act { setTurnedDown(id, false) }
        assertFalse(screen.content.row(id).turnedDown)
        assertTrue(screen.plan.plan.first().dismissed.isEmpty())

        screen.act { undo() }
        assertTrue(screen.content.row(id).turnedDown)
    }

    @Test
    fun setPick_turnedDownSession_bringsItBack() = runTest(dispatcher) {
        val screen = Screen(this)
        val id = SessionId("d2")
        screen.act { setTurnedDown(id, true) }

        screen.act { setPick(id, PickState.Maybe) }
        assertTrue(screen.plan.plan.first().dismissed.isEmpty())

        screen.act { setPick(id, null) }
        assertFalse(screen.content.row(id).turnedDown)
    }

    private fun ScheduleUiState.Content.row(id: SessionId) = listGroups.flatMap { it.rows }.single { it.id == id }

    @Test
    fun hint_seenInOneView_isGoneInBoth() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.act { setView(ScheduleView.List) }
        assertEquals(PickHint.Swipe, screen.content.hint)
        screen.act { setView(ScheduleView.Calendar) }
        assertEquals(PickHint.LongPress, screen.content.hint)

        screen.act { endPickHint() }
        assertNull(screen.content.hint)
        screen.act { setView(ScheduleView.List) }
        assertNull(screen.content.hint)
        assertTrue(screen.settings.settings.first().pickHintShown)
    }

    @Test
    fun hint_storageFails_staysForTheNextTime() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.settings.failing = true

        screen.act { endPickHint() }

        assertNotNull(screen.content.hint)
    }

    @Test
    fun onChangeShown_lastChange_isGone() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.act { setPick(SessionId("d2"), PickState.Going) }

        screen.act { onChangeShown(checkNotNull(screen.content.lastChange)) }

        assertNull(screen.content.lastChange)
        assertEquals(1, screen.plan.plan.first().picks.size)
    }

    @Test
    fun uiState_firstStart_isLoading() = runTest(dispatcher) {
        assertEquals(ScheduleUiState.Loading, Screen(this, schedule = FakeScheduleRepository()).state)
    }

    @Test
    fun uiState_noCacheAndOffline_showsRetry() = runTest(dispatcher) {
        val schedule = FakeScheduleRepository(rooms = rooms).apply {
            syncError = SyncError.Offline
            syncDuration = 3.seconds
        }
        schedule.sync()
        val screen = Screen(this, schedule = schedule)
        assertEquals(ScheduleUiState.Offline(SyncError.Offline, retrying = false), screen.state)

        schedule.syncError = null
        schedule.serve(sessions)
        screen.act { refresh() }
        assertEquals(ScheduleUiState.Offline(SyncError.Offline, retrying = true), screen.state)

        advanceTimeBy(4.seconds)
        assertEquals(listOf("d2", "d2night"), screen.ids)
    }

    @Test
    fun uiState_planButNoSchedule_isNotAnEmptyList() = runTest(dispatcher) {
        val schedule = FakeScheduleRepository().apply { syncError = SyncError.Server }
        val plan = FakePlanRepository(schedule)
        val picked = FakePlanRepository(FakeScheduleRepository(sessions)).apply { setPick(SessionId("d1"), PickState.Going) }
        val known = picked.plan.first().picks.values
        plan.change(known) { it.withPick(SessionId("d1"), known.single().state) }
        schedule.sync()

        assertEquals(
            ScheduleUiState.Offline(SyncError.Server, retrying = false),
            Screen(this, schedule = schedule, plan = plan).state,
        )
    }

    @Test
    fun refresh_offline_keepsTheListAndSaysHowOldItIs() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.schedule.syncError = SyncError.Offline
        screen.schedule.syncDuration = 3.seconds

        screen.act {
            refresh()
            refresh()
        }
        assertTrue(screen.content.refreshing)
        assertNull(screen.content.lastUpdate?.error)

        advanceTimeBy(4.seconds)
        assertEquals(false, screen.content.refreshing)
        assertEquals(LastUpdate(at("28T12:00"), isToday = true, SyncError.Offline), screen.content.lastUpdate)
        assertEquals(listOf("d2", "d2night"), screen.ids)
        assertEquals(1, screen.schedule.syncCount)
    }

    @Test
    fun clock_nextMinute_movesTheListOnlyWhileVisible() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("28T13:59"))
        assertNotNull(screen.content.listGroups.first().start)

        screen.clock.advanceBy(1.minutes)
        advanceTimeBy(61.seconds)
        assertNull(screen.content.listGroups.first().start)

        screen.hide()
        advanceTimeBy(10.seconds)
        screen.clock.advanceBy(60.minutes)
        advanceTimeBy(120.seconds)
        assertNull(screen.content.earlier)
    }

    /** So the screen composes no block again only because a minute is over. */
    @Test
    fun clock_nextMinute_keepsTheCalendarAsItIs() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("28T14:10"))
        val before = screen.content

        screen.clock.advanceBy(1.minutes)
        advanceTimeBy(61.seconds)

        assertSame(checkNotNull(before.calendar), screen.content.calendar)
        assertEquals(1f, checkNotNull(screen.content.closestToNow) - checkNotNull(before.closestToNow), 0.001f)
    }

    @Test
    fun clock_phoneSlept_isReadAgainAtOnce() = runTest(dispatcher) {
        val screen = Screen(this, clockAt("28T13:50"))
        assertNotNull(screen.content.listGroups.first().start)

        screen.sleep(50.minutes)
        assertNull(screen.content.listGroups.first().start)

        screen.sleep((-50).minutes)
        assertNotNull(screen.content.listGroups.first().start)
    }

    @Test
    fun onlyNew_openedOrOld_leavesTheList() = runTest(dispatcher) {
        val screen = Screen(this)
        val added = listOf(session("new1", "28T15:00"), session("new2", "28T16:00"))
        screen.schedule.serve(sessions + added, rooms)
        screen.act { refresh() }
        assertEquals(2, screen.content.counts.new)

        screen.act { setFilter(ScheduleFilter(onlyNew = true)) }
        assertEquals(listOf("new1", "new2"), screen.ids)

        screen.schedule.markOpened(SessionId("new1"))
        runCurrent()
        assertEquals(listOf("new2"), screen.ids)
        assertEquals(1, screen.content.counts.new)
    }

    /** Versions before new sessions were marked did not save whether only those are shown. */
    @Test
    fun savedState_onlyNew_isKeptAndOffWithoutIt() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act { setFilter(ScheduleFilter(halls = setOf(Hall.A1), onlyNew = true)) }
        assertEquals(ScheduleFilter(halls = setOf(Hall.A1), onlyNew = true), handle.afterProcessDeath().restoreInput().filter)

        checkNotNull(handle.get<Bundle>("schedule")).remove("onlyNew")
        assertEquals(ScheduleFilter(halls = setOf(Hall.A1)), handle.afterProcessDeath().restoreInput().filter)
    }

    /** A new entry must not shift those that an older version of the app saved. */
    @Test
    fun savedState_enums_areSavedByName() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act {
            selectDay(CongressDay.Day4)
            setFilter(ScheduleFilter(kinds = setOf(SessionKind.Tour), tracks = setOf(Track.Art), stages = setOf("fork"), halls = setOf(Hall.B7)))
            toggleHall(CalendarGroup.InHall(Hall.B1))
        }

        val saved = checkNotNull(handle.get<SavedState>("schedule")).read { contentDeepToString() }
        listOf("Day4", "Tour", "Art", "fork", "B7", "B1").forEach { assertTrue(saved, it in saved) }
    }

    @Test
    fun savedState_unknownNames_areIgnored() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act {
            selectDay(CongressDay.Day4)
            setFilter(ScheduleFilter(kinds = setOf(SessionKind.Tour), tracks = setOf(Track.Art), stages = setOf("fork"), halls = setOf(Hall.B7)))
            toggleHall(CalendarGroup.InHall(Hall.B1))
        }
        checkNotNull(handle.get<Bundle>("schedule")).apply {
            putString("dayName", "Day5")
            checkNotNull(getBundle("kindNames")).putString("1", "Parade")
            checkNotNull(getBundle("trackNames")).putString("0", "Cooking")
            checkNotNull(getBundle("hallNames")).putString("0", "C1")
            checkNotNull(getBundle("stageNames")).putString("0", "adams")
            checkNotNull(getBundle("unfoldedHallNames")).putString("0", "C1")
        }

        val restored = Screen(this, savedState = handle.afterProcessDeath())

        assertEquals(CongressDay.Day2, restored.content.day)
        assertEquals(ScheduleFilter(kinds = setOf(SessionKind.Tour)), restored.content.filter)
        assertEquals(emptySet<CalendarGroup>(), handle.afterProcessDeath().restoreInput().unfolded)
    }

    /** Versions before the stages could be chosen did not save any. */
    @Test
    fun savedState_withoutStages_keepsTheRest() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act { setFilter(ScheduleFilter(halls = setOf(Hall.A1))) }
        checkNotNull(handle.get<Bundle>("schedule")).remove("stageNames")

        assertEquals(ScheduleFilter(halls = setOf(Hall.A1)), handle.afterProcessDeath().restoreInput().filter)
    }

    /** The halls with nothing but main stages stood for these. */
    @Test
    fun savedState_hallsFromBeforeTheStages_becomeStages() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act { setFilter(ScheduleFilter(halls = setOf(Hall.A1, Hall.A4, Hall.B7))) }
        checkNotNull(handle.get<Bundle>("schedule")).remove("stageNames")

        val expected = ScheduleFilter(stages = setOf("access", "distribute", "fork"), halls = setOf(Hall.A1))
        assertEquals(expected, handle.afterProcessDeath().restoreInput().filter)
    }

    @Test
    fun savedState_fromVersion002_startsWithDefaults() = runTest(dispatcher) {
        val old = SavedInput002(day = CongressDay.Day4, kinds = setOf(SessionKind.Tour), halls = setOf(Hall.B7))
        val handle = SavedStateHandle(mapOf("schedule" to encodeToSavedState(SavedInput002.serializer(), old)))

        val screen = Screen(this, savedState = handle.afterProcessDeath())

        assertEquals(CongressDay.Day2, screen.content.day)
        assertEquals(ScheduleFilter(), screen.content.filter)
    }

    @Test
    fun savedState_afterProcessDeath_restoresDayAndFilter() = runTest(dispatcher) {
        val clock = clockAt("27T14:30")
        val large = List(9) { session("big$it", "27T16:00", title = "Big", room = lounge) }
        val schedule = FakeScheduleRepository(
            sessions + large + session("over", "27T10:00", room = lounge),
            rooms + (lounge.id to lounge),
            clock,
        )
        val handle = SavedStateHandle()
        val before = Screen(this, clock, schedule, savedState = handle)
        val group = before.content.listGroups.single { it.hiddenCount > 0 }.id
        val filter = ScheduleFilter(
            kinds = setOf(SessionKind.Workshop),
            tracks = setOf(Track.Art),
            languages = setOf("en"),
            stages = setOf("fork"),
            otherRooms = setOf(lounge.name),
            halls = setOf(Hall.A2),
            startFrom = LocalTime(9, 30),
            startUntil = LocalTime(2, 0),
            onlyFittingPlan = true,
            showDismissed = true,
        )
        before.act {
            expandGroup(group)
            toggleEarlier()
            setFilter(filter)
        }

        val restored = handle.afterProcessDeath()
        val after = Screen(this, clock, schedule, savedState = restored)
        assertEquals(before.content, after.content)
        assertEquals(filter, after.content.filter)
        assertEquals(0, after.content.listGroups.single { it.id == group }.hiddenCount)
        assertEquals(true, after.content.earlier?.shown)

        after.act {
            selectDay(CongressDay.Day4)
            search("d4")
        }
        val last = Screen(this, clock, schedule, savedState = restored.afterProcessDeath())
        assertEquals(CongressDay.Day4, last.content.day)
        assertEquals("d4", last.content.filter.query)
    }

    @Test
    fun savedState_nextTwoHours_keepFollowingTheTime() = runTest(dispatcher) {
        val clock = clockAt("28T13:00")
        val handle = SavedStateHandle()
        Screen(this, clock, savedState = handle).act { setFilter(ScheduleFilter(), followsNow = true) }
        clock.advanceBy(10.minutes)

        val restored = Screen(this, clock, savedState = handle.afterProcessDeath())
        assertTrue(restored.content.followsNow)
        assertEquals(StartWindow(LocalTime(13, 10), LocalTime(15, 10)), restored.content.filter.startWindow)

        restored.act { selectDay(CongressDay.Day4) }
        restored.act { selectDay(CongressDay.Day2) }
        assertEquals(ScheduleFilter(), restored.content.filter)
    }

    @Test
    fun savedState_afterProcessDeath_restoresUnfoldedHalls() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        Screen(this, savedState = handle).act {
            toggleHall(CalendarGroup.InHall(Hall.B1))
            toggleHall(CalendarGroup.NoRoom)
        }

        val input = handle.afterProcessDeath().restoreInput()

        assertEquals(setOf(CalendarGroup.InHall(Hall.B1), CalendarGroup.NoRoom), input.unfolded)
    }

    @Test
    fun scheduleViewModel_expandHall_showsItsRooms() = runTest(dispatcher) {
        val clock = clockAt("28T14:00")
        val hall = CalendarGroup.InHall(Hall.B1)
        val screen = Screen(this, clock, FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        fun group() = checkNotNull(screen.content.calendar).layout.groups.first { it.group == hall }
        assertTrue(group() is HallGroup.Collapsed)

        screen.act { toggleHall(hall) }
        assertTrue((group() as HallGroup.Expanded).rooms.size > 1)

        screen.act { toggleHall(hall) }
        assertTrue(group() is HallGroup.Collapsed)
    }

    @Test
    fun firstStart_successBeforeTheSessions_staysLoading() = runTest(dispatcher) {
        val clock = clockAt("28T12:00")
        val fake = FakeScheduleRepository(sessions, rooms, clock)
        val loaded = MutableStateFlow(emptyList<Session>())
        val late = object : ScheduleRepository by fake {
            override val sessions: Flow<List<Session>> = loaded
        }
        val plan = FakePlanRepository(fake)
        val viewModel = ScheduleViewModel(
            late, plan, FakeSettingsRepository(), FakePlanNewsRepository(), whatsNext(late, plan, clock, dispatcher), clock, SavedStateHandle(), dispatcher,
        )
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals(ScheduleUiState.Loading, viewModel.uiState.value)

        loaded.value = sessions
        runCurrent()
        assertTrue(viewModel.uiState.value is ScheduleUiState.Content)
    }

    @Test
    fun next_overlappingEvents_isTheOneToLeaveForFirst() = runTest(dispatcher) {
        val clock = clockAt("28T14:00")
        val near = session("near", "28T14:30", room = fork)
        val far = session("far", "28T14:40", room = access)
        val schedule = FakeScheduleRepository(listOf(near, far), rooms, clock)
        val plan = FakePlanRepository(schedule)
        listOf(near, far).forEach { plan.setPick(it.id, PickState.Going) }
        val position = FakePositionRepository(clock).apply { setRoom(fork.id) }
        val walks = MeasuredWalks(mapOf(fork.id to mapOf(access.id to 20)))

        val screen = Screen(this, clock, schedule, plan, whatsNext = whatsNext(schedule, plan, clock, dispatcher, position, walks))

        val next = checkNotNull(screen.content.calendar).items.filterIsInstance<SessionItem>().filter { it.isNext }
        assertEquals(listOf("far"), next.map { it.key })
    }

    @Test
    fun setView_list_leavesOutTheCalendar() = runTest(dispatcher) {
        val screen = Screen(this)
        assertNotNull(screen.content.calendar)

        screen.act { setView(ScheduleView.List) }

        assertNull(screen.content.calendar)
        assertEquals(listOf("d2", "d2night"), screen.ids)
    }

    @Test
    fun setView_list_isThereAgainAfterARestart() = runTest(dispatcher) {
        val settings = FakeSettingsRepository()
        Screen(this, settings = settings).act { setView(ScheduleView.List) }

        val restarted = Screen(this, settings = settings)

        assertNull(restarted.content.calendar)
        restarted.act { setView(ScheduleView.Calendar) }
        assertNotNull(Screen(this, settings = settings).content.calendar)
    }

    @Test
    fun setView_storageFails_switchesAllTheSameAndSaysSo() = runTest(dispatcher) {
        val screen = Screen(this)
        screen.settings.failing = true

        screen.act { setView(ScheduleView.List) }

        assertNull(screen.content.calendar)
        assertTrue(screen.content.lastChange is PickChange.Failed)
    }

    /** What is left of the saved state after the system wrote it down and read it again. */
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle {
        val parcel = Parcel.obtain()
        try {
            Bundle().also { bundle -> keys().forEach { bundle.putBundle(it, get<Bundle>(it)) } }.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return SavedStateHandle.createHandle(Bundle.CREATOR.createFromParcel(parcel), null)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun savedState_unreadable_startsWithDefaults() = runTest(dispatcher) {
        val screen = Screen(this, savedState = SavedStateHandle(mapOf("schedule" to Bundle())))

        assertEquals(ScheduleFilter(), screen.content.filter)
    }
}

/** What version 0.0.2 saved, with the positions of the enums. */
@Serializable
private class SavedInput002(
    val day: CongressDay?,
    val kinds: Set<SessionKind>,
    val tracks: Set<Track> = setOf(Track.Art),
    val languages: Set<String> = setOf("en"),
    val halls: Set<Hall>,
    val startFrom: LocalTime? = LocalTime(12, 0),
    val startUntil: LocalTime? = null,
    val onlyWithoutRecording: Boolean = true,
    val onlyFittingPlan: Boolean = false,
    val showDismissed: Boolean = false,
    val query: String = "talk",
    val expandedGroups: Set<String> = emptySet(),
    val showEarlier: Boolean = true,
    val followsNow: Boolean = false,
)
