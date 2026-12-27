package app.taktfahrplan

import android.app.UiModeManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AppearanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val data = FakeDataContainer()

    /** What the app last told the system. */
    private val appliedMode
        get() = shadowOf(application.getSystemService(UiModeManager::class.java)).applicationNightMode

    @Test
    fun appearance_stored_isAppliedAtTheStart() {
        store(Appearance.Dark)

        launch()

        assertEquals(UiModeManager.MODE_NIGHT_YES, appliedMode)
    }

    @Test
    fun appearance_backToSystem_removesTheOverride() {
        store(Appearance.Light)
        launch()
        assertEquals(UiModeManager.MODE_NIGHT_NO, appliedMode)

        store(Appearance.System)
        composeRule.waitForIdle()

        assertEquals(UiModeManager.MODE_NIGHT_AUTO, appliedMode)
    }

    @Test
    fun appearance_chosenInTheSettings_repaintsAppAndSystemBars() {
        val activity = launch()
        assertLooks(activity, dark = false)
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("Dark"))

        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(UiModeManager.MODE_NIGHT_YES, appliedMode)
        applyAsTheSystem(activity, "+night")

        composeRule.onNode(hasText("Settings") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Dark").assertIsSelected()
        assertLooks(activity, dark = true)

        composeRule.onNodeWithText("Light").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(UiModeManager.MODE_NIGHT_NO, appliedMode)
        applyAsTheSystem(activity, "+notnight")

        composeRule.onNodeWithText("Light").assertIsSelected()
        assertLooks(activity, dark = false)
    }

    @Test
    fun days_onBothScreens_areInTheSamePlace() = assertSameDays()

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi")
    fun days_onANarrowPhone_areInTheSamePlace() = assertSameDays()

    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi")
    fun days_withoutRoomBesideThem_areInTheSamePlace() = assertSameDays()

    private fun assertSameDays() {
        val clock = FakeClock()
        launch(FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock))
        open("Schedule")
        val inSchedule = placesOfDays()
        open("My day")
        val inPlan = placesOfDays()

        assertEquals(inSchedule, inPlan)
    }

    private fun open(screen: String) {
        composeRule.onNode(hasText(screen) and isSelectable()).performClick()
        waitFor(hasContentDescription("Sunday, December 27", substring = true) and isSelectable())
        composeRule.waitForIdle()
    }

    private fun placesOfDays() = listOf("Sunday, December 27", "Wednesday, December 30").map { day ->
        val bounds = composeRule.onNode(hasContentDescription(day, substring = true) and isSelectable()).getUnclippedBoundsInRoot()
        bounds.left to bounds.right
    }

    /** Robolectric keeps the mode but leaves it to the test to change the configuration. */
    private fun applyAsTheSystem(activity: ActivityController<MainActivity>, qualifier: String) {
        RuntimeEnvironment.setQualifiers(qualifier)
        activity.configurationChange().visible()
        composeRule.waitForIdle()
    }

    private fun assertLooks(activity: ActivityController<MainActivity>, dark: Boolean) {
        val background = Color(composeRule.onRoot().captureToImage().asAndroidBitmap().getPixel(0, 0))
        assertEquals("dark background", dark, background.luminance() < 0.5f)
        val window = activity.get().window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals("dark icons in the status bar", !dark, bars.isAppearanceLightStatusBars)
        assertEquals("dark icons in the navigation bar", !dark, bars.isAppearanceLightNavigationBars)
    }

    private fun store(appearance: Appearance) =
        runBlocking { data.settingsRepository.update { it.copy(appearance = appearance) } }

    private fun launch(data: FakeDataContainer = this.data): ActivityController<MainActivity> {
        application.container = AppContainer(data, FakeClock())
        return Robolectric.buildActivity(MainActivity::class.java).setup().also { composeRule.waitForIdle() }
    }

    /** Screens read their data in the background. */
    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
