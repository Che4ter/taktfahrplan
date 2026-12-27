package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.ScheduleRoute
import app.taktfahrplan.feature.schedule.ScheduleViewModel
import app.taktfahrplan.feature.schedule.clockAt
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
            ScheduleViewModel(schedule, plan, FakeSettingsRepository(), clock, savedState, Dispatchers.Main)
        }
        TaktfahrplanTheme { ScheduleRoute(viewModel, onOpenSession = { opened += it }, onOpenSettings = {}) }
    }

    private fun block(title: String) = composeRule.onNode(
        hasContentDescription(title, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick),
    )

    private fun pick() = runBlocking { plan.plan.first().picks[talk.id]?.state }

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

    @Test
    fun now_fromAnotherDay_scrollsToTheCurrentTime() {
        composeRule.setContent { Screen() }
        repeat(3) { composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 700f)) } }
        composeRule.onNodeWithContentDescription("Wednesday, December 30").performClick()
        // Scrolling away hid the button.
        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 900f), Offset(600f, 1200f), durationMillis = 800) }

        composeRule.onNodeWithText("Now").performClick()

        block(TALK).assertIsDisplayed()
    }

    @Test
    fun scroll_upwards_leavesTheSpaceToTheCalendar() {
        composeRule.setContent { Screen() }

        composeRule.onRoot().performTouchInput { swipe(Offset(600f, 1500f), Offset(600f, 900f)) }

        composeRule.onNodeWithContentDescription("Search").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Monday, December 28").assertIsDisplayed()
    }
}
