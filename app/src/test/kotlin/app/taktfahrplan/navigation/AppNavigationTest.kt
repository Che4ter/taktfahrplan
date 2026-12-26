package app.taktfahrplan.navigation

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.ShortlistKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AppNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navigator: Navigator
    private lateinit var hasBack: () -> Boolean
    private lateinit var pressBack: () -> Unit

    private val event = EventKey(SessionId("6a1f"))

    @Test
    fun navigation_launch_startsWithSchedule() {
        showApp()

        assertScreen("Schedule")
        tab("Schedule").assertIsSelected()
        assertFalse(hasBack())
    }

    @Test
    fun navigation_topLevelSwitch_keepsBackStack() {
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
    fun navigation_processDeath_restoresEveryBackStack() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { App() }
        open(from = ScheduleKey, to = event)
        tab("My day").performClick()
        open(from = PlanKey, to = ShortlistKey(CongressDay.Day2))

        restoration.emulateSavedInstanceStateRestore()

        assertScreen("Shortlist")
        tab("Schedule").performClick()
        assertScreen("Event")
    }

    @Test
    fun navigation_sameEventInTwoDestinations_closesOnlyOne() {
        showApp()
        open(from = ScheduleKey, to = event)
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

        composeRule.onNodeWithContentDescription("Settings").performClick()
        assertScreen("Settings")
        composeRule.onNodeWithContentDescription("Back").performClick()

        assertScreen("Schedule")
    }

    @Test
    fun navigation_compactWidth_showsEventAlone() {
        showApp()
        open(from = ScheduleKey, to = event)

        assertScreen("Event")
        screen("Schedule").assertDoesNotExist()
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

        assertScreen("Shortlist")
        assertScreen("Event")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_mediumWidthBackFromOtherDestination_returnsToStart() {
        showApp()
        open(from = ScheduleKey, to = event)
        tab("My day").performClick()
        assertScreen("My day")
        screen("Event").assertDoesNotExist()

        back()

        tab("Schedule").assertIsSelected()
        assertScreen("Schedule")
        assertScreen("Event")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun navigation_twoPanes_applySideInsetsOnlyAtTheOuterEdges() {
        composeRule.setContent { WithSideInsets { App() } }
        val edge = 300.dp
        open(from = ScheduleKey, to = event)

        assertInset(SIDE_INSET, screen("Schedule").getBoundsInRoot().left - BAR_TITLE_START)
        assertInset(0.dp, edge - composeRule.onNodeWithContentDescription("Settings").getBoundsInRoot().right)
        assertInset(0.dp, composeRule.onNodeWithContentDescription("Back").getBoundsInRoot().left - edge)
    }

    @Test
    fun navigation_onePane_appliesSideInsetsAtBothEdges() {
        composeRule.setContent { WithSideInsets { App() } }
        val edge = 411.dp
        assertInset(SIDE_INSET, edge - composeRule.onNodeWithContentDescription("Settings").getBoundsInRoot().right)

        open(from = ScheduleKey, to = event)
        assertInset(SIDE_INSET, composeRule.onNodeWithContentDescription("Back").getBoundsInRoot().left)
    }

    @Test
    fun navigation_hiddenDestination_keepsSavedState() {
        composeRule.setContent {
            navigator = rememberNavigator()
            NavDisplay(
                entries = navigator.entries { destination, key ->
                    NavEntry(key, contentKey = "$destination") {
                        var taps by rememberSaveable { mutableIntStateOf(0) }
                        Text("$destination $taps", Modifier.clickable { taps++ })
                    }
                },
                onBack = {},
            )
        }
        composeRule.onNodeWithText("Schedule 0").performClick()

        composeRule.runOnIdle { navigator.select(TopLevelDestination.Plan) }
        composeRule.onNodeWithText("Plan 0").performClick()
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

    @Test
    @Config(qualifiers = "w1000dp-h700dp-240dpi")
    fun appNavigation_expanded() {
        showApp()
        capture()
    }

    private fun showApp() = composeRule.setContent { App() }

    @Composable
    private fun App() {
        val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        hasBack = dispatcher::hasEnabledCallbacks
        pressBack = dispatcher::onBackPressed
        navigator = rememberNavigator()
        TaktfahrplanTheme { AppNavigation(navigator) }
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

    private fun back() = composeRule.runOnIdle { pressBack() }

    private fun tab(label: String) = composeRule.onNode(hasText(label) and hasClickAction())

    private fun screen(title: String) = composeRule.onNode(hasText(title) and isHeading())

    private fun assertScreen(title: String) {
        screen(title).assertIsDisplayed()
    }

    private fun assertLabelFits(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(label) and !isHeading(), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
        assertFalse("$label is cut off", layouts.single().hasVisualOverflow)
        assertEquals(label.length, layouts.single().getLineEnd(0, visibleEnd = true))
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture() {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }
}

private val SIDE_INSET = 48.dp
private val BAR_TITLE_START = 16.dp
