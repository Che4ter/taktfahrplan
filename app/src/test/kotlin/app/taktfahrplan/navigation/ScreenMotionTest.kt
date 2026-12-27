package app.taktfahrplan.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.AppContainer
import app.taktfahrplan.FakeDataContainer
import app.taktfahrplan.MainActivity
import app.taktfahrplan.TestApplication
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.isScreen
import kotlin.coroutines.CoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

    private object NoMotion : MotionDurationScale {
        override val scaleFactor = 0f
        override fun <R> fold(initial: R, operation: (R, CoroutineContext.Element) -> R): R = operation(initial, this)
    }
}

private fun launchApp(): MainActivity {
    val clock = FakeClock()
    ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(FakeDataContainer(clock = clock), clock)
    return Robolectric.buildActivity(MainActivity::class.java).setup().get()
}
