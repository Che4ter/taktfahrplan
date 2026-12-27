package app.taktfahrplan.feature.schedule.calendar

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.ViewCompat
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.ScheduleRoute
import app.taktfahrplan.feature.schedule.ScheduleViewModel
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.clockAt
import app.taktfahrplan.feature.schedule.whatsNext
import app.taktfahrplan.feature.schedule.session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.minutes

private const val TALK = "Breaking AES"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class CalendarRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clock = clockAt("28T14:05")
    private val schedule = FakeScheduleRepository(congressSessions(), congressRooms(), clock)
    private val plan = FakePlanRepository(schedule)
    private val savedState = SavedStateHandle()
    private val opened = mutableListOf<SessionId>()
    private val talk = congressSessions().first { it.title.startsWith(TALK) }

    /** A new ViewModel each time it is composed anew, as after the end of the process. */
    @Composable
    private fun Screen() {
        val viewModel = remember {
            val whatsNext = whatsNext(schedule, plan, clock)
            ScheduleViewModel(schedule, plan, FakeSettingsRepository(), FakePlanNewsRepository(), whatsNext, clock, savedState, Dispatchers.Main)
        }
        TaktfahrplanTheme { ScheduleRoute(viewModel, onOpenSession = { opened += it }, onOpenSettings = {}) }
    }

    private fun block(title: String) = composeRule.onNode(
        hasContentDescription(title, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick),
    )

    private fun nowButton() = composeRule.onNodeWithContentDescription("Now, go to the running events")

    private fun plan(): Plan {
        composeRule.waitForIdle()
        return runBlocking { plan.plan.first() }
    }

    private fun pick() = plan().picks[talk.id]?.state

    private fun timeInView() = checkNotNull(
        composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
    )

    @Test
    fun longPress_thenUndo_leavesThePlanAsItWas() {
        composeRule.setContent { Screen() }

        block(TALK).performTouchInput { longClick() }
        assertEquals(null, pick())
        composeRule.onNodeWithText("Going").performClick()
        assertEquals(PickState.Going, pick())
        composeRule.onNodeWithText("Added to your plan").assertIsDisplayed()

        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(null, pick())
        assertTrue(opened.isEmpty())
    }

    /** A sheet that stayed open would cover the message with the way back. */
    @Test
    fun hourSheet_no_canBeUndone() {
        composeRule.setContent { Screen() }
        composeRule.onRoot().performTouchInput { swipe(Offset(1000f, 1200f), Offset(100f, 1200f)) }

        composeRule.onAllNodes(hasClickLabel("Show these events")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        // Until then it could be a double tap.
        composeRule.mainClock.advanceTimeBy(300)
        val stars = composeRule.onAllNodes(hasContentDescription("Plan “", substring = true))
        stars.onFirst().performTouchInput { longClick() }
        composeRule.onNodeWithText("No").performClick()

        stars.assertCountEquals(0)
        assertEquals(1, plan().dismissed.size)
        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(emptySet<String>(), plan().dismissed)
    }

    @Test
    fun hourSheet_draggedWhileItCloses_keepsTheChoice() {
        composeRule.setContent { Screen() }
        composeRule.onRoot().performTouchInput { swipe(Offset(1000f, 1200f), Offset(100f, 1200f)) }
        composeRule.onAllNodes(hasClickLabel("Show these events")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(300)
        val stars = composeRule.onAllNodes(hasContentDescription("Plan “", substring = true))
        stars.onFirst().assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        stars.onFirst().performClick()
        composeRule.mainClock.advanceTimeBy(80)
        composeRule.onNodeWithContentDescription("Drag handle").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -40f)) }
            up()
        }
        composeRule.mainClock.autoAdvance = true

        assertEquals(listOf(PickState.Going), plan().picks.values.map { it.state })
        stars.assertCountEquals(0)
    }

    @Test
    fun savedState_afterProcessDeath_restoresZoomAndHalls() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen() }
        composeRule.onNodeWithContentDescription("Hall A1", substring = true).performSemanticsAction(SemanticsActions.Expand)
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 1000f)) }
        val time = composeRule.runOnIdle { timeInView() }

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotEnabled()
        composeRule.onNode(hasContentDescription("Hall A1", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
            .assertExists()
        assertEquals(time, timeInView())
    }

    @Test
    fun selectDay_another_keepsTheTimeOfDay() {
        composeRule.setContent { Screen() }
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 1000f)) }
        val time = composeRule.runOnIdle { timeInView() }

        composeRule.onNodeWithContentDescription("Tuesday, December 29").performClick()

        assertEquals(time.take(5), composeRule.runOnIdle { timeInView() }.take(5))
    }

    /** The calendar is far below ten in the morning, which is the time after it. */
    private fun scrollIntoTheEvening() {
        repeat(2) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 700f)) } }
        composeRule.runOnIdle { assertTrue(timeInView(), timeInView().take(5) !in "06:00".."16:00") }
        clock.advanceBy(at("29T10:00") - clock.now())
    }

    private fun assertStartsAtTen() {
        composeRule.onNodeWithContentDescription("Tuesday, December 29").assertIsSelected()
        composeRule.runOnIdle { assertTrue(timeInView(), timeInView().take(5) in "09:00".."10:00") }
    }

    @Test
    fun nextCongressDay_scrolledTheEveningBefore_startsAtNow() {
        composeRule.setContent { Screen() }
        scrollIntoTheEvening()

        clock.onAppVisible()

        assertStartsAtTen()
    }

    @Test
    fun nextCongressDay_afterProcessDeath_startsAtNow() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen() }
        scrollIntoTheEvening()

        restoration.emulateSavedInstanceStateRestore()

        assertStartsAtTen()
    }

    /** The day stays the same, but now it is today. */
    @Test
    fun nextCongressDay_lookedAtTheEveningBefore_startsAtNow() {
        composeRule.setContent { Screen() }
        composeRule.onNodeWithContentDescription("Tuesday, December 29").performClick()
        scrollIntoTheEvening()

        clock.onAppVisible()

        assertStartsAtTen()
    }

    @Test
    fun now_fromAnotherDay_scrollsToTheCurrentTime() {
        composeRule.setContent { Screen() }
        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 700f)) } }
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()
        // Scrolling away hid the button until now.
        composeRule.mainClock.advanceTimeBy(5_000)

        nowButton().performClick()

        block(TALK).assertIsDisplayed()
    }

    private val added = session("added", "28T21:00", title = "Added in the evening", room = congressRooms().values.last())

    /** Only [added] is new. */
    private fun grow() {
        schedule.serve(congressSessions() + added, congressRooms())
        runBlocking { schedule.sync() }
    }

    @Test
    fun filter_nothingLeftInView_movesOnceToTheNearestEvent() {
        grow()
        composeRule.setContent { Screen() }
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertDoesNotExist()

        composeRule.onNodeWithContentDescription("New, 1 event").performClick()
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsDisplayed()

        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 900f), Offset(600f, 1700f)) } }
        val time = composeRule.runOnIdle { timeInView() }
        clock.advanceBy(1.minutes)
        composeRule.mainClock.advanceTimeBy(61_000)
        assertEquals(time, composeRule.runOnIdle { timeInView() })
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsNotDisplayed()
    }

    private fun showOnlyNew() = composeRule.onNodeWithContentDescription("New, 1 event").performClick()

    /** 14:05 is in the upper part. */
    private fun assertShowsNow() {
        assertTrue(timeInView(), timeInView().take(5) in "12:30".."14:05")
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsNotDisplayed()
    }

    @Test
    fun filter_calendarLeavesAndComesBack_staysWhereItWas() {
        grow()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen() }
        showOnlyNew()
        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 900f), Offset(600f, 1700f)) } }
        val time = composeRule.runOnIdle { timeInView() }

        restoration.emulateSavedInstanceStateRestore()

        assertEquals(time, composeRule.runOnIdle { timeInView() })
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsNotDisplayed()
    }

    @Test
    fun now_fromAnotherDayWithAFilter_winsOverTheNearestEvent() {
        grow()
        composeRule.setContent { Screen() }
        showOnlyNew()
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()

        nowButton().performClick()

        composeRule.runOnIdle { assertShowsNow() }
        clock.advanceBy(1.minutes)
        composeRule.mainClock.advanceTimeBy(61_000)
        composeRule.runOnIdle { assertShowsNow() }
    }

    @Test
    fun now_anotherDayWhileItZooms_arrivesAtTheSameZoom() {
        composeRule.setContent { Screen() }
        val finished = zoomToNowAndLeave(after = 3_000)
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()

        val interrupted = zoomToNowAndLeave(after = 48)

        assertEquals(finished, interrupted)
    }

    private fun zoomToNowAndLeave(after: Long): String {
        repeat(4) { if (composeRule.onNodeWithContentDescription("Zoom out").isEnabled()) composeRule.onNodeWithContentDescription("Zoom out").performClick() }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        nowButton().performClick()
        composeRule.mainClock.advanceTimeBy(after)
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()
        composeRule.mainClock.autoAdvance = true
        return composeRule.runOnIdle { timeInView() }
    }

    private fun SemanticsNodeInteraction.isEnabled() = SemanticsProperties.Disabled !in fetchSemanticsNode().config

    @Test
    fun filter_backFromAnotherDayWhileItSlides_movesToTheNearestEventAgain() {
        grow()
        composeRule.setContent { Screen() }
        showOnlyNew()
        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 900f), Offset(600f, 1700f)) } }
        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsNotDisplayed()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()
        composeRule.mainClock.advanceTimeBy(64)
        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsDisplayed()
    }

    @Test
    fun now_thenTheFilterAgain_movesToTheNearestEvent() {
        grow()
        composeRule.setContent { Screen() }
        showOnlyNew()
        composeRule.mainClock.advanceTimeBy(5_000)
        nowButton().performClick()
        composeRule.runOnIdle { assertShowsNow() }

        showOnlyNew()
        showOnlyNew()

        composeRule.onNodeWithContentDescription(added.title, substring = true).assertIsDisplayed()
    }

    @Test
    fun scroll_upwards_leavesTheSpaceToTheCalendar() {
        composeRule.setContent { Screen() }

        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 900f)) }

        composeRule.onNodeWithContentDescription("Settings").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Monday, December 28").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Time of day").assertIsDisplayed()
    }

    @Test
    fun toolbar_calendarAtRest_comesBack() {
        composeRule.setContent { Screen() }
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 900f)) }

        composeRule.mainClock.advanceTimeBy(5_000)

        composeRule.onNodeWithContentDescription("Zoom in").assertIsDisplayed()
    }

    @Test
    fun toolbar_flingCaughtAndDragged_staysAway() {
        composeRule.setContent { Screen() }
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 1100f), durationMillis = 60) }
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onRoot().performTouchInput { down(Offset(600f, 1500f)) }
        repeat(60) {
            composeRule.onRoot().performTouchInput { moveBy(Offset(0f, -4f)) }
            composeRule.mainClock.advanceTimeByFrame()
        }

        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotDisplayed()
        composeRule.onRoot().performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.onNodeWithContentDescription("Zoom in").assertIsDisplayed()
    }

    @Test
    fun toolbar_inTheCalendar_isSmallAndAtTheEnd() {
        composeRule.setContent { Screen() }

        val screen = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val buttons = listOf("Zoom out", "Zoom in", "Now, go to the running events", "Filter")
            .map { composeRule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }
        assertTrue("$buttons", buttons.first().left > screen.width * 0.4f && buttons.last().right > screen.width * 0.9f)
    }

    @Test
    fun toolbar_iconHeld_showsItsName() {
        composeRule.setContent { Screen() }

        for ((button, name) in listOf("Zoom in" to "Zoom in", "Now, go to the running events" to "Now", "Filter" to "Filter")) {
            composeRule.onNodeWithText(name).assertDoesNotExist()
            composeRule.onNodeWithContentDescription(button).performTouchInput { longClick() }
            composeRule.onNodeWithText(name).assertIsDisplayed()
            composeRule.mainClock.advanceTimeBy(5_000)
        }
    }

    @Test
    fun strip_atTheEdgeOfTheScreen_isNoBackGesture() {
        lateinit var view: View
        composeRule.setContent {
            view = LocalView.current
            Screen()
        }

        val strip = composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode().boundsInRoot
        val excluded = composeRule.runOnIdle { ViewCompat.getSystemGestureExclusionRects(view).map { it.toComposeRect() } }
        assertTrue("$strip in $excluded", excluded.any { it.contains(strip.center) && it.width >= strip.width })
    }

    @Test
    fun overview_wholeDay_isAboveTheToolbar() {
        composeRule.setContent { Screen() }
        composeRule.onNodeWithContentDescription("Zoom out").performClick()

        val lowest = composeRule.onAllNodes(hasClickLabel("Show these events")).fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
        val toolbar = nowButton().fetchSemanticsNode().boundsInRoot
        assertTrue("$lowest is below $toolbar", lowest <= toolbar.top)
    }

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("has the click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
