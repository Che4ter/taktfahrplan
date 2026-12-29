package app.taktfahrplan.feature.schedule

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.IsTraversalGroup
import androidx.compose.ui.semantics.SemanticsProperties.TraversalIndex
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.startShareProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import android.provider.Settings as SystemSettings

private const val CALENDAR_HINT = "Press and hold an event to plan it"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ScheduleRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clock = clockAt("27T14:05")
    private val sessions = listOf(
        session("early", "27T10:00", title = "Early talk"),
        session("running", "27T14:00", title = "Running talk"),
        session("later", "27T18:00", title = "Later tour", kind = SessionKind.Tour),
        session("tomorrow", "28T10:00", title = "Tomorrow talk"),
    )
    private val schedule = FakeScheduleRepository(sessions, rooms, clock)
    private val opened = mutableListOf<SessionId>()
    private lateinit var pressBack: () -> Unit

    private fun show(
        schedule: FakeScheduleRepository = this.schedule,
        plan: PlanRepository = FakePlanRepository(schedule),
        clock: FakeClock = this.clock,
        view: ScheduleView = ScheduleView.List,
        settings: FakeSettingsRepository = FakeSettingsRepository(Settings(scheduleView = view, pickHintShown = true)),
        search: MutableState<String?> = mutableStateOf(null),
        setContent: (content: @Composable () -> Unit) -> Unit = composeRule::setContent,
    ) {
        val viewModel = ScheduleViewModel(
            schedule, plan, settings, FakePlanNewsRepository(), whatsNext(schedule, plan, clock), clock, SavedStateHandle(), Dispatchers.Main,
        )
        setContent {
            val back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            pressBack = back::onBackPressed
            TaktfahrplanTheme {
                ScheduleRoute(
                    viewModel,
                    onOpenSession = { opened += it },
                    search = search.value,
                    onSearchShown = { search.value = null },
                )
            }
        }
    }

    private fun list() = composeRule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(VerticalScrollAxisRange))

    private fun pickOf(plan: PlanRepository, id: String): PickState? {
        composeRule.waitForIdle()
        return runBlocking { plan.plan.first().picks[SessionId(id)]?.state }
    }

    @Test
    fun list_wholeCongressDay_scrollsToItsLastSession() {
        val sessions = congressSessions()
        show(FakeScheduleRepository(sessions, congressRooms(), clock))
        val last = lastOfDay(sessions)

        composeRule.onNodeWithText("Show 42 earlier events").performClick()
        list().performScrollToNode(hasText(last.title))

        composeRule.onNodeWithText(last.title).assertIsDisplayed()
        composeRule.onNodeWithText(last.title).performClick()
        assertEquals(listOf(last.id), opened)
    }

    @Test
    fun list_restoredWhileScrolled_staysWhereItWas() {
        val restoration = StateRestorationTester(composeRule)
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock), setContent = restoration::setContent)
        list().performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("Filter").assertIsNotDisplayed()
        val position = scrollPosition()

        restoration.emulateSavedInstanceStateRestore()

        assertTrue(position > 0)
        assertEquals(position, scrollPosition())
        composeRule.onNodeWithContentDescription("Filter").assertIsNotDisplayed()
    }

    /** The search field makes the part of the header that was scrolled away higher. */
    private fun openSearchWhileScrolled(view: ScheduleView) {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock), view = view)
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 600f)) }
        composeRule.onNodeWithContentDescription("Filter").assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Search").performClick()

        for (node in listOf(composeRule.onNode(hasSetTextAction()), composeRule.onNodeWithContentDescription("Filter"))) {
            val shown = node.assertIsDisplayed().fetchSemanticsNode()
            assertEquals(shown.size.height.toFloat(), shown.boundsInRoot.height, 1f)
        }
    }

    @Test
    fun search_openedInTheScrolledList_isNotCutOff() = openSearchWhileScrolled(ScheduleView.List)

    @Test
    fun search_openedInTheScrolledCalendar_isNotCutOff() = openSearchWhileScrolled(ScheduleView.Calendar)

    private fun lastOfDay(sessions: List<Session>) = sessions
        .filter { it.start < at("28T06:00") }
        .maxBy { it.start }

    /** A schedule that has two more events than the first one. */
    private fun grown() = FakeScheduleRepository(sessions, rooms, clock).also {
        val added = listOf(session("new1", "27T19:00", title = "New talk"), session("new2", "27T20:00", title = "Other new talk"))
        it.serve(sessions + added, rooms)
        runBlocking { it.sync() }
    }

    private fun newChip(count: Int) = composeRule.onNodeWithContentDescription("New, $count events")

    @Test
    fun newChip_inTheList_leavesOnlyTheNewOnes() {
        show(grown())
        composeRule.onNode(hasText("New talk") and hasText("New")).assertExists()
        newChip(2).assertIsNotSelected().assertIsDisplayed().performClick()

        composeRule.onNodeWithText("Later tour").assertDoesNotExist()
        composeRule.onNodeWithText("Other new talk").assertIsDisplayed()
        newChip(2).assertIsSelected().performClick()
        composeRule.onNodeWithText("Later tour").assertIsDisplayed()
    }

    @Test
    fun newChip_moreEventsWhileTheScreenIsOpen_isInView() {
        show()
        composeRule.onNode(hasContentDescription("New, ", substring = true)).assertDoesNotExist()

        schedule.serve(sessions + session("new", "27T19:00"), rooms)
        composeRule.runOnIdle { runBlocking { schedule.sync() } }

        composeRule.onNodeWithContentDescription("New, 1 event").assertIsDisplayed()
    }

    @Test
    fun newChip_onWithNothingNew_isTheWayBack() {
        show(grown())
        newChip(2).performClick()
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()

        composeRule.onNodeWithText("Tomorrow talk").assertDoesNotExist()
        newChip(0).assertIsSelected().performClick()

        composeRule.onNodeWithText("Tomorrow talk").assertIsDisplayed()
        composeRule.onNode(hasContentDescription("New, ", substring = true)).assertDoesNotExist()
    }

    @Test
    fun emptyDay_otherDaysHaveSomething_leadsThere() {
        show(grown())
        newChip(2).performClick()
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()

        composeRule.onNodeWithText("Sun 27, 2 hits").performClick()

        composeRule.onNodeWithText("New talk").assertIsDisplayed()
    }

    @Test
    fun emptyDay_inTheCalendar_leadsToTheOtherDaysToo() {
        show(grown(), view = ScheduleView.Calendar)
        newChip(2).performClick()
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()

        composeRule.onNodeWithText("Sun 27, 2 hits").performClick()

        composeRule.onNodeWithContentDescription("New talk", substring = true).assertIsDisplayed()
    }

    @Test
    fun filterSheet_onlyNew_hasTheCount() {
        show(grown())
        inFilterSheet("Only new (2)")

        composeRule.onNodeWithText("New talk").assertIsDisplayed()
        composeRule.onNodeWithText("Later tour").assertDoesNotExist()
    }

    @Test
    fun star_thenUndo_leavesThePlanAsItWas() {
        val plan = FakePlanRepository(schedule)
        show(plan = plan)

        composeRule.onNodeWithContentDescription("Plan “Running talk”").performClick()
        assertEquals(PickState.Going, pickOf(plan, "running"))

        composeRule.onNodeWithText("Added to your plan").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(null, pickOf(plan, "running"))
        composeRule.onNodeWithText("Added to your plan").assertDoesNotExist()
    }

    @Test
    fun star_undoFails_canBeTriedAgain() {
        val plan = FakePlanRepository(schedule)
        show(plan = plan)
        composeRule.onNodeWithContentDescription("Plan “Running talk”").performClick()
        assertEquals(PickState.Going, pickOf(plan, "running"))

        plan.failing = true
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        assertEquals(PickState.Going, pickOf(plan, "running"))

        plan.failing = false
        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(null, pickOf(plan, "running"))
    }

    @Test
    fun star_storageFails_saysSo() {
        val plan = FakePlanRepository(schedule).apply { failing = true }
        show(plan = plan)

        composeRule.onNodeWithContentDescription("Plan “Running talk”").performClick()

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        assertEquals(null, pickOf(plan, "running"))
    }

    @Test
    fun longPress_maybe_isPlanned() {
        val plan = FakePlanRepository(schedule)
        show(plan = plan)

        composeRule.onNodeWithText("Running talk").performTouchInput { longClick() }
        composeRule.onNodeWithText("Maybe").performClick()

        assertEquals(PickState.Maybe, pickOf(plan, "running"))
        composeRule.onNodeWithText("Marked as maybe").assertIsDisplayed()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun longPress_share_opensTheShareSheet() {
        RuntimeEnvironment.getApplication().startShareProvider()
        val plan = FakePlanRepository(schedule)
        show(plan = plan)

        composeRule.onNodeWithText("Running talk").performTouchInput { longClick() }
        composeRule.onNodeWithText("Share").performClick()

        val app = shadowOf(RuntimeEnvironment.getApplication())
        composeRule.waitUntil(10_000) { app.peekNextStartedActivity() != null }
        val message = app.nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals("Running talk", message?.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals(null, pickOf(plan, "running"))
    }

    @Test
    fun swipe_bothWays_keepsTheRowAndCanBeUndone() {
        val plan = FakePlanRepository(schedule)
        show(plan = plan)

        composeRule.onNodeWithText("Running talk").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(PickState.Going, pickOf(plan, "running"))

        composeRule.onNodeWithText("Running talk").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(PickState.Maybe, pickOf(plan, "running"))
        composeRule.onNodeWithText("Running talk").assertIsDisplayed()

        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(PickState.Going, pickOf(plan, "running"))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun longPress_no_takesTheSessionOutOfTheList() {
        val plan = FakePlanRepository(schedule)
        show(plan = plan)

        composeRule.onNodeWithText("Running talk").performTouchInput { longClick() }
        composeRule.onNodeWithText("No").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Running talk").assertDoesNotExist()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.onNodeWithText("Running talk").assertIsDisplayed()
    }

    private fun showDismissed(plan: PlanRepository) {
        runBlocking { plan.dismiss("running") }
        show(plan = plan)
        composeRule.onNodeWithText("Running talk").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithText("Show dismissed (1)").performScrollTo().performClick()
        composeRule.onNodeWithText("Show 3 events").performClick()
    }

    private fun dismissed(plan: PlanRepository): Set<String> {
        composeRule.waitForIdle()
        return runBlocking { plan.plan.first().dismissed }
    }

    @Test
    fun dismissedSession_showAgain_canBeUndone() {
        val plan = FakePlanRepository(schedule)
        showDismissed(plan)
        composeRule.onNodeWithText("Running talk").assert(hasText("Dismissed")).performTouchInput { longClick() }

        composeRule.onNodeWithText("Show again").performClick()
        assertEquals(emptySet<String>(), dismissed(plan))
        composeRule.onNodeWithText("Shown again").assertIsDisplayed()
        composeRule.onNodeWithText("Running talk").assert(!hasText("Dismissed"))

        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(setOf("running"), dismissed(plan))
    }

    @Test
    fun dismissedSession_planned_comesBackWithItsRepeats() {
        val plan = FakePlanRepository(schedule)
        showDismissed(plan)

        composeRule.onNodeWithContentDescription("Plan “Running talk”").performClick()

        assertEquals(PickState.Going, pickOf(plan, "running"))
        assertEquals(emptySet<String>(), dismissed(plan))
    }

    private fun FakeSettingsRepository.isHintShown() = runBlocking { settings.first().pickHintShown }

    @Test
    fun firstList_nudgesOnce() {
        val settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.List))
        composeRule.mainClock.autoAdvance = false
        show(settings = settings)

        val seen = mutableSetOf<String>()
        repeat(400) {
            composeRule.mainClock.advanceTimeByFrame()
            listOf("Going", "Maybe").filterTo(seen) { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }

        assertEquals(setOf("Going", "Maybe"), seen)
        assertTrue(settings.isHintShown())
    }

    @Test
    fun firstCalendar_saysHowToPlanOnceForAllViews() {
        val settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.Calendar))
        composeRule.mainClock.autoAdvance = false
        show(settings = settings)
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.onNodeWithText(CALENDAR_HINT).assertIsDisplayed()
        assertFalse(settings.isHintShown())

        // Counts as read by now, but stays for slower readers.
        composeRule.mainClock.advanceTimeBy(1_500)
        assertTrue(settings.isHintShown())
        composeRule.onNodeWithText(CALENDAR_HINT).assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.onNodeWithText(CALENDAR_HINT).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithContentDescription("Show as list").performClick()
        composeRule.onNodeWithText("Running talk").assertIsDisplayed()
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
    }

    @Test
    fun calendarHint_dismissed_isGoneForGood() {
        val settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.Calendar))
        composeRule.mainClock.autoAdvance = false
        show(settings = settings)
        composeRule.mainClock.advanceTimeBy(1_500)

        composeRule.onNodeWithContentDescription("Dismiss").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText(CALENDAR_HINT).assertDoesNotExist()
        assertTrue(settings.isHintShown())
    }

    @Test
    fun firstCalendar_leftBeforeItIsRead_leavesTheHintToTheList() {
        val settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.Calendar))
        composeRule.mainClock.autoAdvance = false
        show(settings = settings)
        composeRule.mainClock.advanceTimeBy(500)

        composeRule.onNodeWithContentDescription("Show as list").performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(500)

        composeRule.onNodeWithText(CALENDAR_HINT).assertDoesNotExist()
        assertFalse(settings.isHintShown())
        composeRule.mainClock.advanceTimeBy(5_000)
        assertTrue(settings.isHintShown())
    }

    @Test
    fun hint_visitorAlreadySwipes_isNotNeeded() {
        val settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.List))
        composeRule.mainClock.autoAdvance = false
        show(settings = settings)
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithText("Later tour").performTouchInput { swipeRight() }
        composeRule.mainClock.advanceTimeBy(100)

        assertTrue(settings.isHintShown())
    }

    @Test
    fun hints_screenReaderOn_areLeftOut() {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        show(settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.Calendar)))

        composeRule.onNodeWithText(CALENDAR_HINT).assertDoesNotExist()
    }

    @Test
    fun firstList_withoutAnimations_saysHowToSwipe() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        SystemSettings.Global.putFloat(resolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show(settings = FakeSettingsRepository(Settings(scheduleView = ScheduleView.List)))

        composeRule.onNodeWithText("Swipe right or left to plan").assertIsDisplayed()
    }

    @Test
    fun now_fromAnotherDay_scrollsToTheRunningSessions() {
        val clock = clockAt("28T14:05")
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock = clock)
        composeRule.onNodeWithContentDescription("Monday, December 28").assertIsSelected()
        list().performScrollToIndex(60)
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()
        composeRule.onNodeWithText("Running now").assertDoesNotExist()

        composeRule.onNodeWithText("Now").performClick()

        composeRule.onNodeWithContentDescription("Monday, December 28").assertIsSelected()
        composeRule.onNodeWithText("Running now").assertIsDisplayed()
    }

    /** The list of Monday is scrolled on Sunday already, and then it is Monday. */
    private fun scrollTomorrow() {
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()
        list().performScrollToIndex(200)
        composeRule.onNodeWithContentDescription("Sunday, December 27").performClick()
        composeRule.waitForIdle()
        clock.advanceBy(at("28T14:05") - clock.now())
    }

    private fun assertStartsAtNow() {
        composeRule.onNodeWithContentDescription("Monday, December 28").assertIsSelected()
        composeRule.onNodeWithText("Running now").assertIsDisplayed()
    }

    @Test
    fun nextCongressDay_listLookedAtTheEveningBefore_startsAtNow() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        scrollTomorrow()

        clock.onAppVisible()

        assertStartsAtNow()
    }

    @Test
    fun nextCongressDay_earlierEventsShown_startsAtNow() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.onNodeWithText("Show 42 earlier events").performClick()
        composeRule.waitForIdle()
        clock.advanceBy(at("28T14:05") - clock.now())

        clock.onAppVisible()

        assertStartsAtNow()
    }

    @Test
    fun nextCongressDay_listAfterProcessDeath_startsAtNow() {
        val restoration = StateRestorationTester(composeRule)
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock), setContent = restoration::setContent)
        scrollTomorrow()

        restoration.emulateSavedInstanceStateRestore()
        clock.onAppVisible()

        assertStartsAtNow()
    }

    @Test
    fun nextCongressDay_whileSearching_listStartsAtNowAfterwards() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        scrollTomorrow()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("a")

        clock.onAppVisible()
        composeRule.runOnIdle { pressBack() }

        assertStartsAtNow()
    }

    @Test
    fun search_otherDay_isFoundAndCounted() {
        show()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("talk")

        composeRule.onNodeWithText("Early talk").assertIsDisplayed()
        composeRule.onNodeWithText("Tomorrow talk").assertIsDisplayed()
        composeRule.onNodeWithText("Later tour").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Sunday, December 27, 2 hits").assertIsSelected()
        composeRule.onNodeWithContentDescription("Monday, December 28, 1 hit").assertIsDisplayed()

        composeRule.runOnIdle { pressBack() }
        composeRule.onNodeWithText("Later tour").assertIsDisplayed()
        composeRule.onNodeWithText("Tomorrow talk").assertDoesNotExist()
    }

    @Test
    fun search_fromOutside_takesThePlaceOfTheTypedOne() {
        val search = mutableStateOf<String?>("talk")
        show(search = search)
        composeRule.onNode(hasSetTextAction()).assertTextContains("talk").assertIsNotFocused()
        composeRule.onNodeWithText("Tomorrow talk").assertIsDisplayed()
        composeRule.onNodeWithText("Later tour").assertDoesNotExist()
        assertNull(search.value)

        composeRule.onNode(hasSetTextAction()).performTextReplacement("nothing")
        composeRule.runOnIdle { search.value = "tour" }
        composeRule.onNode(hasSetTextAction()).assertTextContains("tour")
        composeRule.onNodeWithText("Later tour").assertIsDisplayed()

        composeRule.runOnIdle { pressBack() }
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).assertIsFocused().assert(!hasText("tour"))
    }

    @Test
    fun search_fromOutside_startsAtWhatIsOnNowEachTime() {
        val hours = (10..23).map { session("$it", "27T$it:00", title = "Talk at $it") }
        val search = mutableStateOf<String?>("talk")
        show(FakeScheduleRepository(hours + session("tomorrow", "28T10:00", title = "Talk tomorrow"), rooms, clock), search = search)
        composeRule.onNodeWithText("Talk at 14").assertIsDisplayed()
        composeRule.onNodeWithText("Talk at 13").assertIsNotDisplayed()

        // What is over is still above it.
        list().performScrollToIndex(0)
        composeRule.onNodeWithText("Talk at 10").assertIsDisplayed()

        composeRule.runOnIdle { search.value = "talk" }
        composeRule.onNodeWithText("Talk at 14").assertIsDisplayed()
        composeRule.onNodeWithText("Talk at 13").assertIsNotDisplayed()
    }

    @Test
    fun search_tapOnDay_scrollsToItsHits() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("a")
        composeRule.onAllNodesWithText("Tue 29").assertCountEquals(0)

        composeRule.onNode(hasContentDescription("Tuesday, December 29", substring = true)).performClick()

        composeRule.onNode(hasContentDescription("Tuesday, December 29", substring = true)).assertIsSelected()
        composeRule.onNode(hasText("Tue 29") and hasText("10:00")).assertIsDisplayed()
    }

    @Test
    fun search_afterMidnight_headerHasTheDateOfTheStart() {
        show(FakeScheduleRepository(sessions + session("night", "28T01:30", title = "Night tale"), rooms, clock))
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("night")

        composeRule.onNode(hasText("01:30") and hasText("Mon 28")).assertIsDisplayed()
        // The night still belongs to the congress day before.
        composeRule.onNodeWithContentDescription("Sunday, December 27, 1 hit").assertIsSelected()
    }

    @Test
    fun search_closed_leavesTheDayWhereItWas() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        list().performScrollToIndex(60)
        val position = scrollPosition()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("hack")
        composeRule.runOnIdle { pressBack() }

        assertTrue(position > 0)
        assertEquals(position, scrollPosition())
    }

    @Test
    fun search_fewHits_showsTheTappedDayAsSelected() {
        show()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("talk")

        composeRule.onNodeWithContentDescription("Monday, December 28, 1 hit").performClick()

        composeRule.onNodeWithContentDescription("Monday, December 28, 1 hit").assertIsSelected()
    }

    @Test
    fun search_scrolledAfterTapOnDay_selectsTheDayInView() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("a")
        composeRule.onNode(hasContentDescription("Tuesday, December 29", substring = true)).performClick()

        list().performTouchInput { swipeDown() }

        composeRule.onNode(hasContentDescription("Monday, December 28", substring = true)).assertIsSelected()
    }

    @Test
    fun filterChange_otherDay_startsAtTheTopToo() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        list().performScrollToIndex(60)
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()

        composeRule.onNode(hasContentDescription("Main stage, ", substring = true) and isSelectable()).performClick()
        composeRule.onNodeWithContentDescription("Sunday, December 27").performClick()

        assertEquals(0f, scrollPosition())
    }

    @Test
    fun nextTwoHours_onAndReset_startsAtTheTop() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        list().performScrollToIndex(60)

        inFilterSheet("Next 2 h")
        assertEquals(0f, scrollPosition())

        list().performScrollToIndex(20)
        inFilterSheet("Reset")
        assertEquals(0f, scrollPosition())
    }

    @Test
    fun nextTwoHours_whileSearching_startsAtTheSelectedDay() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("a")
        val start = scrollPosition()
        list().performScrollToIndex(60)

        inFilterSheet("Next 2 h")

        assertEquals(start, scrollPosition())
    }

    @Test
    fun filterSheet_allRooms_canBeUnfoldedAndChosen() {
        val sessions = congressSessions()
        val rooms = Schedule(sessions, congressRooms()).otherRooms
        val last = rooms.last().name
        show(FakeScheduleRepository(sessions, congressRooms(), clock))
        composeRule.onNode(hasContentDescription("Filter", substring = true)).performClick()
        composeRule.onNodeWithText(last).assertDoesNotExist()

        composeRule.onNodeWithText("All rooms (${rooms.size})").performScrollTo().performClick()
        composeRule.onNodeWithText(last).performScrollTo().performClick()

        composeRule.onNodeWithText(last).assertIsSelected()
        composeRule.onNodeWithText("All rooms (${rooms.size})").assertDoesNotExist()
    }

    private fun inFilterSheet(button: String) {
        composeRule.onNode(hasContentDescription("Filter", substring = true)).performClick()
        composeRule.onNodeWithText(button).performClick()
        composeRule.onNode(hasText("Show ", substring = true) and !hasText("earlier", substring = true)).performClick()
    }

    @Test
    fun nextTwoHours_nextMinute_leavesTheListWhereItIs() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        inFilterSheet("Next 2 h")
        list().performScrollToIndex(20)

        clock.advanceBy(1.minutes)
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS)

        assertTrue(scrollPosition() > 0)
    }

    private fun scrollPosition(): Float = list().fetchSemanticsNode().config[VerticalScrollAxisRange].value()

    @Test
    fun filterSheet_nextTwoHours_movesWithTheTime() {
        show()
        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithText("Next 2 h").performClick()
        composeRule.onNodeWithText("Starts between 14:05 and 16:05").assertIsDisplayed()

        clock.advanceBy(1.minutes)
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS)

        composeRule.onNodeWithText("Next 2 h").assertIsSelected()
        composeRule.onNodeWithText("Starts between 14:06 and 16:06").assertIsDisplayed()

        composeRule.onNodeWithText("Next 2 h").performClick()
        composeRule.onNodeWithText("Starts at any time").assertIsDisplayed()
    }

    @Test
    fun filterSheet_refresh_loadsTheSchedule() {
        val schedule = FakeScheduleRepository(congressSessions(), congressRooms(), clock)
        show(schedule)
        clock.advanceBy(30.minutes)
        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithText("As of 14:05").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Refresh").performClick()

        composeRule.onNodeWithText("As of 14:35").assertIsDisplayed()
    }

    @Test
    fun toolbar_forScreenReaders_isBetweenHeaderAndContent() {
        show()

        val toolbar = composeRule.onNodeWithText("Now").fetchSemanticsNode()
        val groups = generateSequence(toolbar.parent) { it.parent }.filter { it.config.getOrNull(IsTraversalGroup) == true }.toList()

        val (own, content) = groups
        assertEquals(-1f, own.config[TraversalIndex])
        val days = composeRule.onNodeWithContentDescription("Sunday, December 27").fetchSemanticsNode()
        assertTrue("The days are outside of the group", generateSequence(days.parent) { it.parent }.none { it.id == content.id })
    }

    @Test
    fun filterSheet_result_isReadOutWhenItChanges() {
        show()
        composeRule.onNodeWithContentDescription("Filter").performClick()

        val result = composeRule.onNodeWithText("Show 3 events").fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, result.config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun filterSheet_signLanguage_isOfferedIfAnythingHasIt() {
        val signed = session("signed", "27T15:00")
            .copy(description = LocalizedText(de = null, en = "This talk will be interpreted into German Sign Language (DGS)."))
        show(FakeScheduleRepository(listOf(signed, session("other", "27T15:00")), rooms, clock))
        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithText("Show 2 events").assertIsDisplayed()

        composeRule.onNodeWithText("With German Sign Language").performScrollTo().performClick()

        composeRule.onNodeWithText("Show 1 event").assertIsDisplayed()
    }

    @Test
    fun filterSheet_noSignLanguage_doesNotOfferIt() {
        show()
        composeRule.onNodeWithContentDescription("Filter").performClick()

        composeRule.onNodeWithText("With German Sign Language").assertDoesNotExist()
    }

    @Test
    fun filterSheet_everyChange_updatesTheNumber() {
        show()
        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithText("Show 3 events").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Tour").performClick()
        composeRule.onNodeWithText("Show 1 event").performClick()

        composeRule.onNodeWithText("Show 1 event").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Filter, 1 active").assertIsDisplayed()
        composeRule.onNodeWithText("Running talk").assertDoesNotExist()
        composeRule.onNodeWithText("Later tour").assertIsDisplayed()
    }

    @Test
    fun filterSheet_slider_movesInHalfHours() {
        show()
        composeRule.onNodeWithContentDescription("Filter").performClick()

        composeRule.onNode(hasContentDescription("Earliest start") and hasStateDescription("06:00"))
            .performSemanticsAction(SemanticsActions.SetProgress) { check(it(17.4f)) }
        composeRule.onNodeWithText("Starts between 17:30 and 06:00").assertIsDisplayed()
        composeRule.onNodeWithText("Show 1 event").assertIsDisplayed()

        composeRule.onNodeWithText("Evening").performClick()
        composeRule.onNodeWithText("Starts between 18:00 and 22:00").assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Latest start") and hasStateDescription("22:00")).assertIsDisplayed()

        composeRule.onNodeWithText("Reset").performClick()
        composeRule.onNodeWithText("Starts at any time").assertIsDisplayed()
        composeRule.onNodeWithText("Show 3 events").assertIsDisplayed()
    }

    @Test
    fun firstStartOffline_retry_showsTheList() {
        val schedule = FakeScheduleRepository(clock = clock).apply { syncError = SyncError.Offline }
        runBlocking { schedule.sync() }
        show(schedule)
        composeRule.onNodeWithText("No connection").assertIsDisplayed()

        schedule.syncError = null
        schedule.serve(sessions, rooms)
        composeRule.onNodeWithText("Try again").performClick()

        composeRule.onNodeWithText("Running talk").assertIsDisplayed()
    }

    @Test
    fun views_calendarFirst_switchWithTheButton() {
        show(view = ScheduleView.Calendar)
        composeRule.onNode(hasContentDescription("Running talk", substring = true)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Show as list").performClick()
        composeRule.onNodeWithText("Running now").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Show as calendar").performClick()
        composeRule.onNodeWithText("Running now").assertDoesNotExist()
    }

    @Test
    fun views_scrolledList_switchStaysAndLeadsToTheCalendar() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        list().performTouchInput { swipeUp() }
        composeRule.onNodeWithText("Workshop").assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Show as list").assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithContentDescription("Show as calendar").assertIsDisplayed().assertIsOff().performClick()

        composeRule.onNodeWithContentDescription("Time of day").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Show as calendar").assertIsOn()
    }

    @Test
    fun views_openSearch_switchStays() {
        show(view = ScheduleView.Calendar)
        composeRule.onNodeWithContentDescription("Search").performClick()

        composeRule.onNodeWithContentDescription("Show as calendar").assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithContentDescription("Show as list").assertIsDisplayed().performClick()

        composeRule.onNodeWithText("Running now").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    /** Results are always a list, so the calendar can only be shown without the search. */
    @Test
    fun views_searchResults_calendarEndsTheSearch() {
        show()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("talk")
        composeRule.onNodeWithContentDescription("Show as list").assertIsOn()

        composeRule.onNodeWithContentDescription("Show as calendar").assertIsDisplayed().performClick()

        composeRule.onNodeWithContentDescription("Time of day").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun toolbar_scrolledDown_leavesAndComesBackAtRest() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.onNodeWithText("Now").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        list().performTouchInput { swipeUp() }
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithText("Now").assertIsNotDisplayed()

        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.onNodeWithText("Now").assertIsDisplayed()
    }

    @Test
    fun toolbar_scrolledUp_comesBackAtOnce() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        composeRule.mainClock.autoAdvance = false
        list().performTouchInput { swipeUp() }
        composeRule.mainClock.advanceTimeBy(400)

        list().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 60f)) }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("Now").assertIsDisplayed()
    }

    @Test
    fun toolbar_endOfTheList_leavesTheLastEntryFree() {
        show(FakeScheduleRepository(congressSessions(), congressRooms(), clock))
        val last = lastOfDay(congressSessions())
        list().performScrollToNode(hasText(last.title))
        repeat(3) { list().performTouchInput { swipeUp() } }
        composeRule.mainClock.advanceTimeBy(5_000)

        val entry = composeRule.onNodeWithText(last.title).fetchSemanticsNode().boundsInRoot
        val toolbar = composeRule.onNodeWithText("Now").fetchSemanticsNode().boundsInRoot
        assertTrue("$entry is below $toolbar", entry.bottom < toolbar.top)
    }

    @Test
    fun filterButton_onlyWithActiveFilters_isFilled() {
        show()
        fun isFilled(name: String): Boolean {
            val button = composeRule.onNodeWithContentDescription(name).captureToImage().toPixelMap()
            return button[button.width / 2, button.height / 8].luminance() < 0.2f
        }
        assertFalse(isFilled("Filter"))

        composeRule.onNodeWithContentDescription("Filter").performClick()
        composeRule.onNodeWithContentDescription("Tour").performClick()
        composeRule.onNodeWithText("Show 1 event").performClick()

        assertTrue(isFilled("Filter, 1 active"))
    }

    @Test
    fun filterButton_chipsScrolled_staysInFrontOfThem() {
        show()
        val filter = composeRule.onNodeWithContentDescription("Filter")
        val before = filter.getBoundsInRoot()

        composeRule.onNodeWithText("Workshop").performTouchInput { swipeLeft() }

        assertEquals(before, filter.getBoundsInRoot())
    }

    @Test
    fun toolbar_list_hasNoZoom() {
        show()

        composeRule.onNodeWithContentDescription("Zoom in").assertDoesNotExist()
        composeRule.onNodeWithText("Now").assertIsDisplayed()
    }

    @Test
    fun snackbar_newPick_isAboveTheToolbar() {
        show()
        composeRule.onNodeWithContentDescription("Plan “Running talk”").performClick()

        val message = composeRule.onNodeWithText("Undo").fetchSemanticsNode().boundsInRoot
        val toolbar = composeRule.onNodeWithText("Now").fetchSemanticsNode().boundsInRoot
        assertTrue("$message covers $toolbar", message.bottom <= toolbar.top)
    }

    @Test
    fun search_inTheCalendar_showsTheList() {
        show(view = ScheduleView.Calendar)
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("tomorrow")

        composeRule.onNodeWithText("Tomorrow talk").assertIsDisplayed()

        composeRule.runOnIdle { pressBack() }
        composeRule.onNode(hasContentDescription("Running talk", substring = true)).assertIsDisplayed()
    }

    @Test
    fun savedInstanceState_openSearch_isRestored() {
        val restoration = StateRestorationTester(composeRule)
        show(setContent = restoration::setContent)
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("tomorrow")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasSetTextAction() and hasText("tomorrow")).assertIsDisplayed()
        composeRule.onNodeWithText("Tomorrow talk").assertIsDisplayed()
        composeRule.onAllNodesWithText("Running talk").assertCountEquals(0)
    }
}
