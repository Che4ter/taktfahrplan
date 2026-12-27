package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.calendar.congressContent
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** What a phone composes in one frame when nothing new comes into view. */
private const val SCOPES_PER_FRAME = 4

/** How the whole screen changes from one day or view to another. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ScheduleMotionTest {
    private val speed = object : MotionDurationScale {
        override var scaleFactor = 1f
    }

    @OptIn(ExperimentalTestApi::class) // reason: sets the speed of the animations
    @get:Rule
    val composeRule = createComposeRule(ComposeUiTestConfig(effectContext = speed))

    private val content = mutableStateOf(congressContent())

    private fun showContent(first: ScheduleUiState.Content = content.value) {
        content.value = first
        composeRule.setContent { TaktfahrplanTheme { TestScreen(content.value) } }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun change(next: ScheduleUiState.Content) = composeRule.runOnUiThread {
        content.value = next
        Snapshot.sendApplyNotifications()
    }

    private fun dayOf(day: CongressDay, view: ScheduleView = ScheduleView.Calendar) = congressContent(ScheduleInput(day = day), view = view)

    /** The left edges of the header of the main stages, of each day on the screen. */
    private fun edges() = composeRule.onAllNodes(hasContentDescription("Main stages", substring = true)).fetchSemanticsNodes()
        .map { it.positionInRoot.x }.sorted()

    /** Where the day that comes is after two frames, compared to where it belongs. The one that leaves has hardly moved then. */
    private fun startOf(next: CongressDay): Float {
        showContent()
        val rest = edges().single()

        change(dayOf(next))
        composeRule.mainClock.advanceTimeBy(32)
        val start = edges().maxBy { abs(it - rest) } - rest

        composeRule.mainClock.advanceTimeBy(3_000)
        assertEquals(rest, edges().single(), 0f)
        return start
    }

    @Test
    fun day_next_comesFromTheRight() = assertTrue(startOf(CongressDay.Day3) > 500f)

    @Test
    fun day_before_comesFromTheLeft() = assertTrue(startOf(CongressDay.Day1) < -500f)

    @Test
    fun day_withoutAnimations_changesAtOnce() {
        speed.scaleFactor = 0f
        showContent()
        val rest = edges()

        change(dayOf(CongressDay.Day3))
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }

        assertEquals(rest, edges())
    }

    @Test
    fun day_whileItSlides_composesNothing() {
        showContent()
        // What is only composed once.
        change(dayOf(CongressDay.Day3))
        composeRule.mainClock.advanceTimeBy(3_000)

        change(dayOf(CongressDay.Day2))
        assertQuiet(composedPerFrame().drop(5))

        change(dayOf(CongressDay.Day2, ScheduleView.List))
        assertQuiet(composedPerFrame().drop(5))

        change(dayOf(CongressDay.Day3, ScheduleView.List))
        assertQuiet(composedPerFrame().drop(5))
    }

    private fun assertQuiet(perFrame: List<Int>) {
        // What has left is taken away in two frames.
        assertTrue("$perFrame", perFrame.count { it > SCOPES_PER_FRAME } <= 2)
    }

    private fun composedPerFrame(): List<Int> {
        val counter = ScopeCounter()
        composeRule.runOnUiThread { counter.start() }
        return List(60) {
            counter.entered.clear()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.runOnUiThread { counter.entered.size }
        }
    }

    @Test
    fun loading_withoutAnimations_standsStill() {
        speed.scaleFactor = 0f
        composeRule.setContent { TaktfahrplanTheme { TestScreen(ScheduleUiState.Loading) } }
        composeRule.mainClock.advanceTimeBy(300)
        val indicator = composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
        val before = indicator.captureToImage().toPixelMap().buffer

        composeRule.mainClock.advanceTimeBy(1_000)

        assertArrayEquals(before, indicator.captureToImage().toPixelMap().buffer)
    }

    // The time in view

    private fun showRoute(view: ScheduleView) {
        val clock = clockAt("28T14:05")
        val schedule = FakeScheduleRepository(congressSessions(), congressRooms(), clock)
        val settings = FakeSettingsRepository(Settings(scheduleView = view))
        val plan = FakePlanRepository(schedule)
        val viewModel =
            ScheduleViewModel(schedule, plan, settings, FakePlanNewsRepository(), clock, SavedStateHandle(), Dispatchers.Main)
        composeRule.setContent { TaktfahrplanTheme { ScheduleRoute(viewModel, onOpenSession = {}, onOpenSettings = {}) } }
    }

    private fun showView(name: String) = composeRule.onNodeWithContentDescription("Show as ${name.lowercase()}").performClick()

    private fun timeInCalendar() = checkNotNull(
        composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
    ).take(5)

    private fun timeInList() = composeRule.onAllNodes(isHeading()).fetchSemanticsNodes()
        .filter { SemanticsActions.OnClick !in it.config }
        .minBy { it.positionInRoot.y }.config[SemanticsProperties.Text].first().text

    @Test
    fun view_calendarScrolledToTheEvening_listStartsThere() {
        showRoute(ScheduleView.Calendar)
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 700f)) }
        val time = composeRule.runOnIdle { timeInCalendar() }
        assertTrue(time, time > "16:00")

        showView("List")

        val inList = timeInList()
        assertTrue("$inList after $time", inList >= time && inList.take(2).toInt() <= time.take(2).toInt() + 1)

        showView("Calendar")
        assertEquals(time, timeInCalendar())
    }

    @Test
    fun view_calendarScrolledToTheMorning_listShowsWhatIsOver() {
        showRoute(ScheduleView.Calendar)
        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 800f), Offset(600f, 1500f)) } }
        val time = composeRule.runOnIdle { timeInCalendar() }
        assertTrue(time, time < "12:00")

        showView("List")

        val inList = timeInList()
        assertTrue("$inList after $time", inList >= time && inList < "14:00")
    }

    @Test
    fun view_listScrolled_calendarStartsThere() {
        showRoute(ScheduleView.List)
        composeRule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToIndex(60)
        val time = timeInList()
        assertTrue(time, time > "15:00")

        showView("Calendar")

        assertEquals(time, timeInCalendar())
    }
}
