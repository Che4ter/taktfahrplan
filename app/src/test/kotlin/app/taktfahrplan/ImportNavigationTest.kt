package app.taktfahrplan

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The ways into the import from inside the app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ImportNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val clock = FakeClock()
    private val data = FakeDataContainer(
        FakeScheduleRepository(listOf(session("lego", title = "The lego")), mapOf(fork.id to fork), clock),
        clock,
    )

    @Before
    fun launch() {
        application.container = AppContainer(data, clock)
        val json = """{"lectures":[{"lecture_id":"lego","title":"The lego"}]}"""
        application.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, json))
        Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @Test
    fun import_fromTheSettings_endsOnMyDay() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("Import events"))
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()

        pasteAndImport()
    }

    @Test
    fun import_fromAnEmptyDay_endsOnMyDay() {
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitFor(hasText("Import events"))
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()

        pasteAndImport()
    }

    @Test
    fun import_backFromWhatWasFound_returnsToTheTextAndThenToMyDay() {
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitFor(hasText("Import events"))
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()
        waitFor(hasText("Paste"))
        composeRule.onNodeWithText("Paste").performScrollTo().performClick()
        waitFor(hasText("1 event found"))

        composeRule.onNodeWithContentDescription("Back").performClick()
        waitFor(hasText("Copied text"))
        composeRule.onNodeWithContentDescription("Back").performClick()

        waitFor(isScreen("My day"))
    }

    private fun pasteAndImport() {
        waitFor(hasText("Paste"))
        composeRule.onNodeWithText("Paste").performScrollTo().performClick()
        waitFor(hasText("Import 1"))
        composeRule.onNodeWithText("Import 1").performClick()

        waitFor(isScreen("My day"))
        waitFor(hasText("1 event imported"))
        assertEquals(1, runBlocking { data.planRepository.plan.first().picks.size })
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
