package app.taktfahrplan

import android.app.LocaleManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.feature.settings.licenses
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SettingsNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()

    @Test
    fun settings_fromTheGear_changesTheColoursOfTheSchedule() {
        launch()
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(hasText("Workshop"))
        composeRule.onNode(hasText("Now") and hasClickAction() and isSelectable()).performClick()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("By track"))
        composeRule.onNodeWithText("By track").performScrollTo().performClick()
        composeRule.onNodeWithText("By track").assertIsSelected()

        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNode(isScreen("Now")).assertIsDisplayed()
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(hasText("Security"))
    }

    /** The build writes the licenses, so only a test of the whole app can see that they are there. */
    @Test
    fun settings_licenses_nameTheLibrariesInTheApp() {
        launch()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("Licences of the libraries"))
        composeRule.onNodeWithText("Licences of the libraries").performScrollTo().performClick()

        waitFor(hasText("Apache License 2.0"))
        val licenses = application.assets.licenses()
        assertEquals(
            listOf("Apache License 2.0", "BSD 3-Clause License", "Mozilla Public License 2.0"),
            licenses.map { it.name }.distinct(),
        )
        listOf("androidx.compose.ui:ui-", "com.squareup.okhttp3:okhttp", "org.jetbrains.kotlin:kotlin-stdlib").forEach { library ->
            assertEquals(library, true, licenses.first().libraries.any { it.startsWith(library) })
        }
    }

    @Test
    fun settings_languageChange_recreatesTheActivityAndStaysOnTheScreen() {
        val activity = launch()
        val first = activity.get()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("App language"))
        composeRule.onNodeWithText("App language").performClick()
        composeRule.onNodeWithText("Deutsch").performClick()
        val chosen = application.getSystemService(LocaleManager::class.java).applicationLocales
        assertEquals("de", chosen.toLanguageTags())

        // Robolectric keeps the language but leaves it to the test to apply it, as the system would.
        RuntimeEnvironment.setQualifiers("+de")
        activity.configurationChange().visible()
        composeRule.waitForIdle()

        assertEquals(true, first.isDestroyed)
        composeRule.onNode(isScreen("Einstellungen")).assertIsDisplayed()
        composeRule.onNodeWithText("Sprache der App").assertTextContains("Deutsch")
        composeRule.onNodeWithContentDescription("Zurück").performClick()
        composeRule.onNode(isScreen("Jetzt")).assertIsDisplayed()
    }

    private fun launch(): ActivityController<MainActivity> {
        val clock = FakeClock()
        val schedule = FakeScheduleRepository(listOf(session("6a1f")), mapOf(fork.id to fork), clock)
        application.container = AppContainer(FakeDataContainer(schedule, clock), clock)
        return Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    /** Screens read their data in the background. */
    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
