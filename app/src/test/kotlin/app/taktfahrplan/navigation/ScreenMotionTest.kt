package app.taktfahrplan.navigation

import android.content.Intent
import android.window.BackEvent
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.AppContainer
import app.taktfahrplan.FakeDataContainer
import app.taktfahrplan.MainActivity
import app.taktfahrplan.TestApplication
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.eventIntent
import app.taktfahrplan.isScreen
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private const val PHONE = "w411dp-h891dp-port-420dpi"
private val WIDTH = 411.dp

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ScreenMotionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var activity: ComponentActivity

    @Test
    fun switch_toATabOnTheRight_comesFromThereByALittle() {
        launch()

        val path = pathOf("Schedule") { tab("Schedule").performClick() }

        val rest = left("Schedule")
        assertTrue("$path", path.first() > rest + 10.dp && path.first() < rest + WIDTH / 8)
        assertEquals(rest, path.last())
        assertGone("Now")
    }

    @Test
    fun switch_toATabOnTheLeft_comesFromTheLeft() {
        launch()
        tab("My day").performClick()

        val path = pathOf("Schedule") { tab("Schedule").performClick() }

        val rest = left("Schedule")
        assertTrue("$path", path.first() < rest - 10.dp && path.first() > rest - WIDTH / 8)
        assertEquals(rest, path.last())
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-$PHONE")
    fun switch_rightToLeft_isMirrored() {
        launch()

        val path = pathOf("Schedule") { tab("Schedule").performClick() }

        assertTrue("$path", path.first() < path.last() - 10.dp)
    }

    @Test
    fun openAndClose_settings_slideTheWholeWidth() {
        launch()
        val rest = left("Now")

        val opening = pathOf("Settings") { openSettings() }
        assertTrue("$opening", opening.first() > WIDTH * 0.8f)
        assertTrue("$opening", opening.zipWithNext().count { (a, b) -> b < a } > 3)
        assertGone("Now")

        val closing = pathOf("Settings") { activity.onBackPressedDispatcher.onBackPressed() }
        assertTrue("$closing", closing.last() > WIDTH * 0.8f)
        assertEquals(rest, left("Now"))
        assertGone("Settings")
    }

    @Test
    fun gestureBack_fromSettings_followsTheFingerAndReturns() {
        launch()
        val now = left("Now")
        openSettings()
        composeRule.waitForIdle()
        val rest = left("Settings")

        drag(0f)
        drag(0.1f)
        val little = left("Settings") - rest
        drag(0.5f)
        val half = left("Settings") - rest
        assertTrue("$little", abs((little - WIDTH * 0.1f).value) < 5)
        assertTrue("$half", abs((half - WIDTH * 0.5f).value) < 5)
        assertTrue(left("Now") < now)

        composeRule.runOnIdle { activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(rest, left("Settings"))
        assertGone("Now")
    }

    /** What the gesture is for: to see where it leads. */
    @Test
    fun gestureBack_fromSettings_showsTheScreenBelowClearly() {
        launch()
        // Its content comes from another thread.
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Starting soon")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        val below = pixels()
        openSettings()
        composeRule.waitForIdle()

        drag(0f)
        drag(0.2f)

        // The settings have left a fifth of the width free, and what is there is still as far from its place.
        val fifth = below.width / 5
        val points = (0 until fifth - 4 step 3).flatMap { x -> (0 until below.height * 3 / 4 step 3).map { y -> x to y } }
        val now = pixels()
        val same = points.count { (x, y) -> now[x, y] == below[x + fifth, y] }
        assertTrue("only $same of ${points.size}", same > points.size * 0.99)
    }

    @Test
    fun gestureBack_fromTheRightEdge_movesToTheLeft() {
        launch()
        val now = left("Now")
        openSettings()
        composeRule.waitForIdle()
        val rest = left("Settings")

        drag(0f, BackEvent.EDGE_RIGHT)
        drag(0.5f, BackEvent.EDGE_RIGHT)
        assertTrue(left("Settings") < rest - WIDTH * 0.4f)
        composeRule.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }

        composeRule.waitForIdle()
        assertEquals(now, left("Now"))
        assertGone("Settings")
    }

    @Test
    fun gestureBack_fromATab_followsTheFinger() {
        launch()
        tab("My day").performClick()
        composeRule.waitForIdle()
        val rest = left("My day")

        drag(0f)
        drag(0.5f)

        // As far as the tabs move at all, and so half of a twelfth.
        val half = left("My day") - rest
        assertTrue("$half", abs((half - WIDTH / 24).value) < 2)
    }

    @Test
    fun selectedIcon_popsOnceAndOnlyWhenSelected() {
        var isSelected by mutableStateOf(true)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TaktfahrplanTheme { TopLevelIcon(TopLevelDestination.Plan, isSelected, Modifier.size(24.dp).testTag("icon")) }
        }
        assertTrue("on the first frame", iconWidths().all { it == 24.dp })

        isSelected = false
        assertTrue("when another is selected", iconWidths().all { it == 24.dp })

        isSelected = true
        val widths = iconWidths()
        assertTrue("$widths", widths.max() in 26.dp..30.dp)
        val afterPeak = widths.dropWhile { it < widths.max() }
        assertTrue("$widths", afterPeak.zipWithNext().none { (a, b) -> b > a + 0.5.dp })
        assertEquals(24.dp, widths.last())
    }

    @Test
    fun selectedItem_backgroundGrowsFromTheMiddle() {
        var background = Color.Unspecified
        var isSelected by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TaktfahrplanTheme {
                background = MaterialTheme.colorScheme.secondaryContainer
                Box(Modifier.size(120.dp, 64.dp).testTag("item")) {
                    TopLevelItem(TopLevelDestination.Plan, isSelected, NavigationSuiteType.ShortNavigationBarMedium) {}
                }
            }
        }
        // Of the background, in a row above the icon and the label.
        fun columns(): List<Int> {
            val pixels = composeRule.onNodeWithTag("item").captureToImage().toPixelMap()
            val row = with(composeRule.density) { 12.dp.roundToPx() }
            return (0 until pixels.width).filter { pixels[it, row] == background }
        }
        assertEquals("before", emptyList<Int>(), columns())

        isSelected = true
        val frames = frames { columns() }

        val part = frames.first { it.size in 1 until frames.last().size / 2 }
        val middle = (frames.last().first() + frames.last().last()) / 2
        assertTrue("$part around $middle", abs((part.first() + part.last()) / 2 - middle) <= 1)
        val sizes = frames.map { it.size }
        assertTrue("$sizes", sizes.max() > sizes.last())
    }

    private fun iconWidths(): List<Dp> = frames {
        val bounds = composeRule.onNodeWithTag("icon").fetchSemanticsNode().boundsInRoot
        with(composeRule.density) { bounds.width.toDp() }
    }

    private fun pixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private var isDragging = false

    /** Real gestures start at 0. */
    private fun drag(progress: Float, edge: Int = BackEvent.EDGE_LEFT) {
        val event = backEvent(progress, edge)
        composeRule.runOnIdle {
            with(activity.onBackPressedDispatcher) {
                if (isDragging) dispatchOnBackProgressed(event) else dispatchOnBackStarted(event)
            }
        }
        isDragging = true
        composeRule.waitForIdle()
    }

    private fun launch() {
        activity = launchApp()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(isScreen("Now")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
    }

    /** Where the title of a screen is in every frame of the change that [action] causes, once it is there. */
    private fun pathOf(title: String, action: () -> Unit): List<Dp> {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        action()
        val path = frames { composeRule.onAllNodes(isScreen(title)).fetchSemanticsNodes().firstOrNull()?.let { left(title) } }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        return path.filterNotNull()
    }

    private fun <T> frames(value: () -> T): List<T> = List(120) {
        composeRule.mainClock.advanceTimeByFrame()
        value()
    }

    private fun openSettings() = composeRule.onNodeWithContentDescription("Settings").performClick()

    private fun left(title: String): Dp = composeRule.onNode(isScreen(title)).getUnclippedBoundsInRoot().left

    private fun assertGone(title: String) = composeRule.onNode(isScreen(title)).assertDoesNotExist()

    private fun tab(label: String) =
        composeRule.onNode(hasText(label) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
}

/** With the animations of the device turned off, everything is in its place at once. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ReducedMotionTest {
    @get:Rule
    val composeRule = createComposeRule(ComposeUiTestConfig(effectContext = NoMotion))

    @Test
    fun screens_animationsTurnedOff_changeAtOnce() {
        launchApp()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithContentDescription("Settings").performClick()
        repeat(5) { composeRule.mainClock.advanceTimeByFrame() }

        composeRule.onNode(isScreen("Now")).assertDoesNotExist()
        assertTrue(composeRule.onNode(isScreen("Settings")).getUnclippedBoundsInRoot().left < WIDTH / 4)
    }

    @Test
    fun gestureBack_animationsTurnedOff_changesOnlyWhenTheFingerLeaves() {
        val dispatcher = launchApp().onBackPressedDispatcher
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        val settings = composeRule.onAllNodes(isScreen("Settings"))
        val rest = settings[0].getUnclippedBoundsInRoot()

        composeRule.runOnIdle { dispatcher.dispatchOnBackStarted(backEvent(0f)) }
        composeRule.runOnIdle { dispatcher.dispatchOnBackProgressed(backEvent(0.5f)) }
        assertEquals(rest, settings[0].getUnclippedBoundsInRoot())

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        val path = List(5) {
            composeRule.mainClock.advanceTimeByFrame()
            // Also lets the effects of the frame run.
            if (settings.fetchSemanticsNodes().isEmpty()) null else settings[0].getUnclippedBoundsInRoot()
        }
        assertNull("$path", path.last())
        assertTrue("$path", path.filterNotNull().all { it == rest })
        composeRule.onNode(isScreen("Now")).assertIsDisplayed()
    }

    @Test
    fun gestureBack_animationsTurnedOff_leavesTheSheetWhereItIs() {
        val event = congressSessions().first()
        launchApp(eventIntent(ApplicationProvider.getApplicationContext(), event.id))
        val title = hasText(event.title) and isHeading()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(title).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        val rest = composeRule.onNode(title).getUnclippedBoundsInRoot()
        val dispatcher = (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher

        composeRule.runOnIdle { dispatcher.dispatchOnBackStarted(backEvent(0f)) }
        composeRule.runOnIdle { dispatcher.dispatchOnBackProgressed(backEvent(0.5f)) }
        assertEquals(rest, composeRule.onNode(title).getUnclippedBoundsInRoot())

        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.onNode(title).assertDoesNotExist()
    }

    @Test
    fun selectedIcon_animationsTurnedOff_keepsItsSize() {
        var isSelected by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TaktfahrplanTheme { TopLevelIcon(TopLevelDestination.Plan, isSelected, Modifier.size(24.dp).testTag("icon")) }
        }
        isSelected = true

        val widths = List(10) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("icon").getUnclippedBoundsInRoot().width
        }

        assertTrue("$widths", widths.all { it == 24.dp })
    }

    private object NoMotion : MotionDurationScale {
        override val scaleFactor = 0f
        override fun <R> fold(initial: R, operation: (R, CoroutineContext.Element) -> R): R = operation(initial, this)
    }
}

private fun backEvent(progress: Float, edge: Int = BackEvent.EDGE_LEFT) =
    BackEventCompat(touchX = 0f, touchY = 800f, progress = progress, swipeEdge = edge)

private fun launchApp(intent: Intent = Intent(Intent.ACTION_MAIN)): MainActivity {
    val clock = FakeClock()
    val data = FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock)
    ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(data, clock)
    return Robolectric.buildActivity(MainActivity::class.java, intent).setup().get()
}
