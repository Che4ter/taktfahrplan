package app.taktfahrplan.navigation

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.AppContainer
import app.taktfahrplan.FakeDataContainer
import app.taktfahrplan.MainActivity
import app.taktfahrplan.TestApplication
import app.taktfahrplan.core.data.endPickHint
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.SettingsKey
import app.taktfahrplan.core.navigation.ShortlistKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.fork
import app.taktfahrplan.isScreen
import app.taktfahrplan.session
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AppNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navigator: Navigator
    private lateinit var hasBack: () -> Boolean
    private lateinit var pressBack: () -> Unit

    private val event = EventKey(SessionId("6a1f"))
    private val sessions = listOf(
        session("6a1f", title = "Event"),
        session("yoga1", "27T16:00", "27T17:00", title = "Yoga #1"),
        session("yoga2", "28T10:00", "28T11:00", title = "Yoga #2"),
    )
    private val clock = FakeClock()
    private var data = FakeDataContainer(FakeScheduleRepository(sessions, mapOf(fork.id to fork), clock), clock)

    @Test
    fun navigation_launch_startsWithNow() {
        composeRule.setContent { App() }

        assertScreen("Now")
        tab("Now").assertIsSelected()
        assertFalse(hasBack())
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_topLevelSwitch_keepsTheEventBesideTheList() {
        showApp()
        open(from = ScheduleKey, to = event)
        assertScreen("Event")

        tab("My day").performClick()
        assertScreen("My day")
        tab("Schedule").performClick()

        assertScreen("Event")
        assertEquals(listOf(ScheduleKey, event), navigator.backStack)
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_processDeath_restoresEveryBackStack() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { App() }
        tab("Schedule").performClick()
        open(from = ScheduleKey, to = event)
        tab("My day").performClick()
        open(from = PlanKey, to = ShortlistKey(CongressDay.Day2))

        restoration.emulateSavedInstanceStateRestore()

        assertScreen("Plan")
        tab("Schedule").performClick()
        assertScreen("Event")
    }

    @Test
    fun navigation_repeatPickedFromMyDay_isInTheList() {
        plan("yoga1", PickState.Maybe)
        showApp()
        tab("My day").performClick()
        waitFor(hasText("Yoga #1"))
        composeRule.onNodeWithText("Yoga #2").assertDoesNotExist()

        click(hasText("Yoga #1"))
        assertScreen("Yoga #1")
        click(hasText("Mon 10:00"))
        assertScreen("Yoga #2")
        click(hasText("Going"))
        waitFor(hasText("Going") and isOn())

        back()
        assertScreen("Yoga #1")
        back()
        assertScreen("My day")
        composeRule.onNode(hasText("Yoga #1") and hasText("Maybe")).assertIsDisplayed()
        click(hasContentDescription("Monday, December 28, with planned events"))
        waitFor(hasText("Yoga #2"))
        composeRule.onNodeWithText("Yoga #1").assertDoesNotExist()
    }

    @Test
    fun navigation_shortlist_openedFromMyDayAndBack() {
        showApp()
        tab("My day").performClick()
        waitFor(hasContentDescription("Plan, 2 open events"))
        click(hasContentDescription("Plan, 2 open events"))
        assertScreen("Plan")
        waitFor(hasText("Workshop"))
        click(hasText("Workshop"))
        waitFor(hasText("Event"))
        click(hasText("Going"))
        waitFor(hasText("Yoga #1"))

        click(hasContentDescription("Close"))
        assertScreen("My day")
        waitFor(hasContentDescription("Plan, 1 open event"))
        composeRule.onNodeWithText("Event").assertIsDisplayed()
    }

    @Test
    fun navigation_eventFromShortlist_returnsToTheSameCard() {
        plan("yoga1", PickState.WatchLater)
        showApp()
        tab("My day").performClick()
        // Already open below the shortlist, as after a look at it in the plan.
        open(from = PlanKey, to = event)
        open(from = PlanKey, to = ShortlistKey(CongressDay.Day1))
        assertScreen("Plan")
        waitFor(hasText("Workshop"))
        click(hasText("Workshop"))
        waitFor(hasText("Event") and hasClickAction())
        click(hasText("Event"))
        assertScreen("Event")

        back()

        assertScreen("Plan")
        composeRule.onNode(hasText("Event") and hasClickAction()).assertIsDisplayed()
        assertEquals(listOf(PlanKey, ShortlistKey(CongressDay.Day1)), navigator.backStack)
    }

    @Test
    fun navigation_pickOnEventFromTheList_isInTheListAndInMyDay() {
        showApp()
        showList()
        click(hasText("Yoga #1"))
        waitFor(hasText("Going") and isToggleable())
        composeRule.onNode(hasText("Going") and isToggleable()).performClick()
        waitFor(hasText("Going") and isOn())

        back()
        assertScreen("Schedule")
        waitFor(hasContentDescription("Plan “Yoga #1”") and hasStateDescription("Going"))

        tab("My day").performClick()
        assertScreen("My day")
        waitFor(hasText("Yoga #1") and hasStateDescription("16:00 to 17:00"))
    }

    @Test
    fun navigation_backToAScrolledList_isWhereItWas() {
        showCongress()
        waitFor(hasContentDescription("Show as list"))
        click(hasContentDescription("Show as list"))
        waitFor(hasScrollToIndexAction() and hasAnyDescendant(hasStarAction))
        val list = composeRule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasStarAction))
        list.performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("Filter").assertIsNotDisplayed()
        val position = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

        open(from = ScheduleKey, to = EventKey(congressSessions()[0].id))
        assertScreen(congressSessions()[0].title)
        back()

        waitFor(hasScrollToIndexAction() and hasAnyDescendant(hasStarAction))
        assertTrue(position > 0)
        assertEquals(position, list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value())
    }

    @Test
    fun navigation_backToTheCalendar_isAsItWas() {
        showCongress()
        waitFor(hasContentDescription("Show as list"))
        click(hasContentDescription("Show as list"))
        // Both buttons are always there, so the zoom could still be the one from before the list.
        waitFor(hasScrollToIndexAction() and hasAnyDescendant(hasStarAction))
        click(hasContentDescription("Show as calendar"))
        waitFor(hasContentDescription("Zoom in"))
        composeRule.onNodeWithContentDescription("Zoom in").assertIsEnabled().performClick()
        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Time of day").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(13 * 60f)) }
        val time = timeInView()

        val block = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        val title = composeRule.onAllNodes(block).fetchSemanticsNodes()
            .first { it.boundsInRoot.center.y > composeRule.onRoot().fetchSemanticsNode().size.height / 2f }
            .config[SemanticsProperties.ContentDescription].single().substringBefore(",")
        composeRule.onNode(block and hasContentDescription(title, substring = true)).performClick()
        assertScreen(title)
        back()

        waitFor(hasContentDescription("Time of day"))
        assertEquals(time, timeInView())
        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Show as list").assertIsDisplayed()
    }

    private fun timeInView() = composeRule.runOnIdle {
        composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    }

    private fun showCongress() {
        data = FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock)
        // The hint would cover some of the sessions.
        runBlocking { data.settingsRepository.endPickHint() }
        showApp()
    }

    @Test
    fun navigation_firstStart_loadsAndShowsTheSchedule() {
        val schedule = FakeScheduleRepository(clock = clock)
        schedule.serve(sessions, mapOf(fork.id to fork))
        data = FakeDataContainer(schedule, clock)
        showApp()
        assertScreen("Schedule")
        waitFor(hasContentDescription("Loading the schedule"))

        data.scheduleSync.start()

        waitFor(block("Yoga #1"))
        composeRule.onNodeWithContentDescription("Loading the schedule").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_mediumWidth_eventsOpenBesideTheList() {
        showApp()
        showList()
        click(hasText("Yoga #1"))
        assertScreen("Yoga #1")

        click(hasText("Event"))

        assertScreen("Event")
        assertScreen("Schedule")
        screen("Yoga #1").assertDoesNotExist()
        assertEquals(listOf(ScheduleKey, event), navigator.backStack)
    }

    @Test
    fun navigation_processDeathOnEvent_showsTheSameEvent() {
        plan("yoga1", PickState.Going)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            // A new process has no view models left, only what was saved.
            val owner = remember { NewViewModelStore() }
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { App() }
        }
        tab("My day").performClick()
        waitFor(hasText("Yoga #1"))
        click(hasText("Yoga #1"))
        assertScreen("Yoga #1")

        restoration.emulateSavedInstanceStateRestore()

        assertScreen("Yoga #1")
        waitFor(hasText("Going") and isOn())
        back()
        assertScreen("My day")
    }

    @Test
    fun navigation_processDeathOnList_restoresDayAndSearch() {
        val activity = launchMainActivity()
        searchOnMonday()

        killProcess(activity)

        assertMondayWithSearch()
    }

    @Test
    fun navigation_processDeathOnEvent_restoresTheListBehindIt() {
        val activity = launchMainActivity()
        searchOnMonday()
        click(hasText("Yoga #2"))
        assertScreen("Yoga #2")

        killProcess(activity)

        assertScreen("Yoga #2")
        back()
        assertMondayWithSearch()
    }

    @Test
    fun navigation_myDayScrolledThenEventBackAndRotation_isWhereItWas() {
        pickOneAfterTheOther()
        val activity = launchMainActivity()
        tab("My day").performClick()
        val timelineMatcher = hasScrollToIndexAction() and hasAnyDescendant(hasStateDescription(ANY_TIME))
        waitFor(timelineMatcher)
        val timeline = composeRule.onNode(timelineMatcher)
        timeline.performTouchInput { swipeUp() }
        val position = timeline.scrollPosition()
        assertTrue(position > 0)

        val title = composeRule.onAllNodes(hasClickAction() and hasStateDescription(ANY_TIME)).fetchSemanticsNodes()
            .first { it.boundsInRoot.center.y > composeRule.onRoot().fetchSemanticsNode().size.height / 3f }
            .config[SemanticsProperties.Text].first().text
        composeRule.onNode(hasText(title) and hasStateDescription(ANY_TIME)).performClick()
        assertScreen(title)
        back()
        assertScreen("My day")
        assertEquals(position, timeline.scrollPosition())

        rotate(activity)
        assertScreen("My day")
        composeRule.onNode(hasText(title) and hasStateDescription(ANY_TIME)).assertExists()
        assertTrue(timeline.scrollPosition() > 0)
    }

    @Test
    fun navigation_shortlistScrolledThenEventBackAndRotation_showsTheSameCard() {
        data = FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock)
        val activity = launchMainActivity()
        tab("My day").performClick()
        val tile = hasContentDescription("Plan, ", substring = true)
        waitFor(tile)
        composeRule.onNode(tile).performClick()
        assertScreen("Plan")
        // The title is there before the content.
        waitFor(hasText("Main stage") and isSelected())
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Security"))
        click(hasText("Security"))
        waitFor(hasText("Security") and isSelected())
        val title = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNode().config[SemanticsProperties.PaneTitle]
        val card = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
        val text = composeRule.onNode(hasAnyAncestor(card) and hasScrollAction())
        text.performTouchInput { swipeUp(startY = centerY, endY = centerY - 60.dp.toPx()) }
        val position = text.scrollPosition()
        assertTrue(position > 0)

        composeRule.onNode(hasText(title) and hasClickAction()).performClick()
        assertScreen(title)
        back()
        assertScreen("Plan")
        waitFor(card)
        composeRule.onNode(card).assertIsDisplayed()
        assertEquals(position, text.scrollPosition())

        rotate(activity)
        assertScreen("Plan")
        waitFor(card)
        composeRule.onNode(card).assertIsDisplayed()
        composeRule.onNodeWithText("Going").assertIsDisplayed()
    }

    /** Plans a whole day without overlaps, long enough to scroll. */
    private fun pickOneAfterTheOther() {
        data = FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock)
        val picked = congressSessions().filter { it.start > clock.now() && it.end <= CongressDay.Day1.end }.sortedBy { it.end }
            .fold(emptyList<Session>()) { picked, next -> if (picked.isEmpty() || next.start >= picked.last().end) picked + next else picked }
        runBlocking { picked.forEach { data.planRepository.setPick(it.id, PickState.Going) } }
    }

    private fun SemanticsNodeInteraction.scrollPosition() =
        fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun hasStateDescription(pattern: Regex) = SemanticsMatcher("state matches $pattern") {
        it.config.getOrNull(SemanticsProperties.StateDescription)?.matches(pattern) == true
    }

    private fun rotate(activity: ActivityController<MainActivity>) {
        RuntimeEnvironment.setQualifiers("w960dp-h600dp-land-420dpi")
        activity.recreate()
        composeRule.waitForIdle()
    }

    private fun launchMainActivity(savedState: Bundle? = null): ActivityController<MainActivity> {
        ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(data, clock)
        val activity = Robolectric.buildActivity(MainActivity::class.java)
        return if (savedState == null) activity.setup() else activity.setup(savedState)
    }

    /** Leaves only what the system wrote down, and starts again from there. */
    private fun killProcess(activity: ActivityController<MainActivity>) {
        composeRule.waitForIdle()
        val saved = Bundle()
        activity.pause().stop().saveInstanceState(saved).destroy()
        val parcel = Parcel.obtain()
        val bytes = parcel.run { writeBundle(saved); marshall() }
        parcel.recycle()
        val read = Parcel.obtain().apply { unmarshall(bytes, 0, bytes.size); setDataPosition(0) }
        launchMainActivity(read.readBundle(MainActivity::class.java.classLoader))
        read.recycle()
    }

    private fun searchOnMonday() {
        tab("Schedule").performClick()
        waitFor(block("Yoga #1"))
        click(hasContentDescription("Monday, December 28"))
        click(hasContentDescription("Search"))
        composeRule.onNode(hasSetTextAction()).performTextInput("yoga")
        waitFor(hasContentDescription("Monday, December 28, 1 hit"))
    }

    private fun assertMondayWithSearch() {
        waitFor(hasContentDescription("Monday, December 28, 1 hit"))
        composeRule.onNode(hasSetTextAction() and hasText("yoga")).assertIsDisplayed()
        click(hasContentDescription("Close search"))
        waitFor(hasContentDescription("Monday, December 28") and isSelected())
        composeRule.onNode(block("Yoga #2")).assertIsDisplayed()
    }

    @Test
    fun navigation_sameEventInTwoDestinations_eachHasItsOwnViewModel() {
        val created = mutableListOf<String>()
        val cleared = mutableListOf<String>()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val content = @Composable {
            navigator = rememberNavigator()
            NavDisplay(
                entries = navigator.entries { destination, key, _ ->
                    NavEntry(key) {
                        val name = "$destination $key"
                        viewModel { ProbeViewModel(name, cleared).also { created += name } }
                        Text(name)
                    }.placedIn(destination, key)
                },
                onBack = {},
            )
        }
        activity.get().setContent(content = content)
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Schedule) }
        open(from = ScheduleKey, to = event)
        composeRule.onNodeWithText("Schedule $event").assertIsDisplayed()
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Plan) }
        open(from = PlanKey, to = event)
        composeRule.onNodeWithText("Plan $event").assertIsDisplayed()
        val before = created.toList()
        assertEquals(listOf("Schedule $event", "Plan $event"), before.filter { it.endsWith("$event") })

        activity.recreate()
        activity.get().setContent(content = content)
        composeRule.onNodeWithText("Plan $event").assertIsDisplayed()
        composeRule.runOnIdle { navigator.goBack() }
        composeRule.onNodeWithText("Plan $PlanKey").assertIsDisplayed()

        assertEquals(listOf("Plan $event"), cleared)
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Schedule) }
        composeRule.onNodeWithText("Schedule $event").assertIsDisplayed()
        assertEquals(before, created)
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_twoPanes_eventHasNoBackArrow() {
        showApp()
        open(from = ScheduleKey, to = event)
        assertScreen("Event")

        composeRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Share").assertIsDisplayed()
    }

    @Test
    fun navigation_sameEventInTwoDestinations_closesOnlyOne() {
        composeRule.setContent { App() }
        open(from = NowKey, to = event)
        tab("My day").performClick()
        open(from = PlanKey, to = event)

        back()
        assertScreen("My day")
        back()

        assertScreen("Event")
    }

    @Test
    fun navigation_gear_opensSettingsAndReturns() {
        showApp()
        tab("My day").performClick()

        click(hasContentDescription("Settings"))
        assertScreen("Settings")
        click(hasContentDescription("Back"))

        assertScreen("My day")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_twoPanesEventOverTheSettings_fillsTheWindowAndGoesBack() {
        showApp()
        open(from = ScheduleKey, to = SettingsKey)
        composeRule.runOnIdle { navigator.openEvent(event) }

        assertScreen("Event")
        screen("Schedule").assertDoesNotExist()
        click(hasContentDescription("Back"))

        assertScreen("Settings")
    }

    @Test
    fun navigation_settingsLeftByATab_areClosedAndDoNotComeBack() {
        showApp()
        tab("Now").performClick()
        click(hasContentDescription("Settings"))
        assertScreen("Settings")
        tab("My day").performClick()
        assertScreen("My day")
        click(hasContentDescription("Settings"))
        assertScreen("Settings")

        tab("Schedule").performClick()
        assertScreen("Schedule")
        tab("My day").performClick()
        assertScreen("My day")

        back()
        assertScreen("Now")
    }

    @Test
    fun navigation_eventOpenedAgainWhileItsSheetLeaves_staysOpen() {
        showApp()
        open(from = ScheduleKey, to = event)
        assertScreen("Event")
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navigator.goBack() }
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.runOnUiThread { navigator.navigate(ScheduleKey, event) }
        composeRule.mainClock.autoAdvance = true

        composeRule.waitForIdle()
        assertScreen("Event")
        back()
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun navigation_unknownEvent_saysSoInTheSheet() {
        showApp()
        open(from = ScheduleKey, to = EventKey(SessionId("unknown")))

        waitFor(hasText("This event is not in the schedule."))
        composeRule.onNodeWithText("This event is not in the schedule.").assertIsDisplayed()
        back()
        assertScreen("Schedule")
    }

    @Test
    fun navigation_compactWidth_showsEventOverTheList() {
        showApp()
        open(from = ScheduleKey, to = event)

        assertScreen("Event")
        assertScreen("Schedule")
        composeRule.onNode(isDialog()).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_mediumWidth_showsEventBesideList() {
        showApp()
        open(from = ScheduleKey, to = event)

        assertScreen("Schedule")
        assertScreen("Event")
        capture()
        back()

        screen("Event").assertDoesNotExist()
        assertScreen("Schedule")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_mediumWidth_showsEventBesideShortlist() {
        showApp()
        tab("My day").performClick()
        open(from = PlanKey, to = ShortlistKey(CongressDay.Day1))
        open(from = ShortlistKey(CongressDay.Day1), to = event)

        assertScreen("Plan")
        assertScreen("Event")
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-240dpi")
    fun navigation_expandedShortlistClosed_closesTheEventBesideIt() {
        showApp()
        // One day has cards, the other one ends at once with the button back to the plan.
        mapOf(
            CongressDay.Day1 to hasContentDescription("Close"),
            CongressDay.Day3 to hasText("To My day"),
        ).forEach { (day, button) ->
            open(from = ScheduleKey, to = PlanKey)
            open(from = PlanKey, to = ShortlistKey(day))
            open(from = ShortlistKey(day), to = event)
            assertScreen("Plan")
            assertScreen("Event")
            waitFor(button)

            composeRule.onNode(button).performClick()

            assertScreen("My day")
            assertEquals(listOf(PlanKey), navigator.backStack)
        }
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_mediumWidthBackFromOtherDestination_returnsToStart() {
        composeRule.setContent { App() }
        open(from = NowKey, to = event)
        tab("My day").performClick()
        assertScreen("My day")
        screen("Event").assertDoesNotExist()

        back()

        tab("Now").assertIsSelected()
        assertScreen("Now")
        assertScreen("Event")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_twoPanes_applySideInsetsOnlyAtTheOuterEdges() {
        composeRule.setContent { WithSideInsets { App() } }
        tab("Schedule").performClick()
        val edge = 300.dp
        open(from = ScheduleKey, to = event)

        assertInset(SIDE_INSET, composeRule.onNodeWithContentDescription("Sunday, December 27").getBoundsInRoot().left)
        assertInset(0.dp, edge - composeRule.onNodeWithContentDescription("Wednesday, December 30").getBoundsInRoot().right)
        assertScreen("Event")
        assertInset(0.dp, screen("Event").getBoundsInRoot().left - BAR_TITLE_START - edge)
        assertInset(SIDE_INSET, 600.dp - composeRule.onNodeWithContentDescription("Share").getBoundsInRoot().right)
    }

    @Test
    fun navigation_onePane_appliesSideInsetsAtBothEdges() {
        composeRule.setContent { WithSideInsets { App() } }
        tab("Schedule").performClick()
        val edge = 411.dp
        assertInset(SIDE_INSET, composeRule.onNodeWithContentDescription("Sunday, December 27").getBoundsInRoot().left)
        assertInset(SIDE_INSET, edge - composeRule.onNodeWithContentDescription("Wednesday, December 30").getBoundsInRoot().right)
    }

    @Test
    fun navigation_hiddenDestination_keepsSavedState() {
        composeRule.setContent {
            navigator = rememberNavigator()
            NavDisplay(
                entries = navigator.entries { destination, key, _ ->
                    NavEntry(key, contentKey = "$destination") {
                        var taps by rememberSaveable { mutableIntStateOf(0) }
                        Text("$destination $taps", Modifier.clickable { taps++ })
                    }
                },
                onBack = {},
            )
        }
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Schedule) }
        click(hasText("Schedule 0"))

        composeRule.runOnIdle { navigator.select(TopLevelDestination.Plan) }
        click(hasText("Plan 0"))
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Now) }
        composeRule.onNodeWithText("Plan 1").assertDoesNotExist()
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Plan) }
        composeRule.onNodeWithText("Plan 1").assertIsDisplayed()

        composeRule.runOnIdle { navigator.select(TopLevelDestination.Schedule) }
        composeRule.onNodeWithText("Schedule 1").assertIsDisplayed()
    }

    @Test
    fun appNavigation_light() {
        showApp()
        capture()
    }

    @Test
    @Config(qualifiers = "+de-night")
    fun appNavigation_germanDark() {
        showApp()
        capture()
    }

    @Test
    @Config(qualifiers = "+de-w360dp", fontScale = 2f)
    fun appNavigation_germanFontScale200() {
        showApp()
        listOf("Jetzt", "Programm", "Mein Tag").forEach(::assertLabelFits)
        capture()
    }

    /** The rail and the calendar share the height that a bar and a second pane would take. */
    @Test
    @Config(qualifiers = "+de-w891dp-h411dp-land-420dpi")
    fun appNavigation_phoneOnItsSide() {
        showApp()
        capture()
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-240dpi")
    fun appNavigation_expanded() {
        showApp()
        capture()
    }

    /** Shows the schedule, which most of these tests are about. */
    private fun showApp() {
        composeRule.setContent { App() }
        composeRule.runOnIdle { navigator.select(TopLevelDestination.Schedule) }
    }

    @Composable
    private fun App() {
        val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        hasBack = dispatcher::hasEnabledCallbacks
        pressBack = dispatcher::onBackPressed
        navigator = rememberNavigator()
        TaktfahrplanTheme { AppNavigation(AppContainer(data, clock), navigator) }
    }

    @Composable
    private fun WithSideInsets(content: @Composable () -> Unit) {
        val side = with(LocalDensity.current) { SIDE_INSET.roundToPx() }
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(side, 0, side, 0))
            .build()
        DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets), content)
    }

    /** The bar places its buttons a few dp from the edge, which is no inset. */
    private fun assertInset(expected: Dp, actual: Dp) {
        assertTrue("Expected an inset of $expected, was $actual", actual in expected..expected + 10.dp)
    }

    private fun open(from: TaktfahrplanKey, to: TaktfahrplanKey) {
        composeRule.runOnIdle { navigator.navigate(from, to) }
    }

    /** Goes to the window that has the focus, like the button of the system. */
    private fun back() = composeRule.runOnIdle {
        val sheet = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing } as ComponentDialog?
        if (sheet != null) sheet.onBackPressedDispatcher.onBackPressed() else pressBack()
    }

    private fun tab(label: String) = composeRule.onNode(hasText(label) and hasClickAction())

    /** A list behind a sheet can have the title of its event as a heading too. */
    private fun screen(title: String): SemanticsNodeInteraction {
        val isSheet = isScreen(title) and hasAnyAncestor(isDialog())
        val hasSheet = composeRule.onAllNodes(isSheet).fetchSemanticsNodes().isNotEmpty()
        return composeRule.onNode(if (hasSheet) isSheet else isScreen(title))
    }

    /** Screens read their data in the background, so their title can take a moment. */
    private fun assertScreen(title: String) {
        waitFor(isScreen(title))
        screen(title).assertIsDisplayed()
    }

    /** The view models work in the background, so a screen can be there before all of its content. */
    private fun click(matcher: SemanticsMatcher) {
        waitFor(matcher)
        composeRule.onNode(matcher).performClick()
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** The session in the calendar, which is what the schedule starts with. */
    private fun block(title: String) = hasContentDescription(title, substring = true) and hasClickAction()

    private fun showList() {
        waitFor(block("Yoga #1"))
        click(hasContentDescription("Show as list"))
        waitFor(hasText("Yoga #1"))
    }

    private fun plan(id: String, state: PickState) = runBlocking { data.planRepository.setPick(SessionId(id), state) }

    private fun assertLabelFits(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(label) and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
        assertFalse("$label is cut off", layouts.single().hasVisualOverflow)
        assertEquals(label.length, layouts.single().getLineEnd(0, visibleEnd = true))
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture() {
        // The calendar, which is in every picture, comes from the background.
        waitFor(block("Yoga #1"))
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }
}

/** Tells when its navigation entry is gone for good. */
private class ProbeViewModel(private val name: String, private val cleared: MutableList<String>) : ViewModel() {
    override fun onCleared() {
        cleared += name
    }
}

private class NewViewModelStore : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

private val hasStarAction = hasContentDescription("Plan “", substring = true)
/** The times of an entry in the timeline. */
private val ANY_TIME = Regex("""\d\d:\d\d to \d\d:\d\d""")
private val SIDE_INSET = 48.dp
private val BAR_TITLE_START = 16.dp
