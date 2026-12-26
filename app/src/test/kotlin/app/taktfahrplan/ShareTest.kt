package app.taktfahrplan

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** What happens to a text that the Fahrplan app shares. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ShareTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val clock = FakeClock()
    private val sessions = listOf("lego", "yoga", "talk").map {
        session(it, title = "The $it").copy(hubUrl = "https://events.ccc.de/congress/2026/hub/event/$it/")
    }
    private val data = FakeDataContainer(FakeScheduleRepository(sessions, mapOf(fork.id to fork), clock), clock)

    init {
        ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(data, clock)
    }

    @Test
    fun share_appClosed_opensTheImport() {
        launch(share("lego", "yoga"))

        waitFor("2 talks found")
        composeRule.onNode(hasText("My day") and hasClickAction()).assertIsSelected()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("My day")
        assertEquals(emptyMap<Any, Any>(), picks())
    }

    @Test
    fun share_appOpen_opensTheImportInIt() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Schedule")

        activity.newIntent(share("lego"))
        waitFor("1 talk found")

        activity.newIntent(share("yoga", "talk"))
        waitFor("2 talks found")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("My day")
    }

    @Test
    fun share_import_showsMyDayAndCanBeUndone() {
        runBlocking { data.planRepository.setPick(sessions[2].id, PickState.Going) }
        val before = picks()
        launch(share("lego", "yoga", "talk"))
        waitFor("Import 2")

        composeRule.onNodeWithText("Import 2").performClick()
        waitFor("2 talks imported")
        waitForScreen("My day")
        assertEquals(sessions.map { it.id }.toSet(), picks().keys)

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(5_000) { picks() == before }
        composeRule.onNodeWithText("2 talks imported").assertDoesNotExist()
    }

    @Test
    fun share_rotatedAfterImport_doesNotImportAgain() {
        val activity = launch(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithText("Import 1").performClick()
        waitFor("1 talk imported")

        activity.recreate()

        waitForScreen("My day")
        composeRule.onNodeWithText("1 talk found").assertDoesNotExist()
        composeRule.onNodeWithText("1 talk imported").assertExists()
    }

    @Test
    fun share_rotatedWhileChoosing_keepsTheChoice() {
        val activity = launch(share("lego", "yoga"))
        waitFor("The lego")
        composeRule.onNodeWithText("The lego").performClick()
        waitFor(hasText("The lego") and isOff())

        activity.recreate()

        waitFor("Import 1")
        composeRule.onNodeWithText("The lego").assertIsOff()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("My day")
    }

    @Test
    fun share_recreatedBeforeItWasShown_isNotLost() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Schedule")

        // Without a frame in between, as if the phone had been turned in the other app.
        withoutAFrame { activity.newIntent(share("lego")).recreate() }

        waitFor("1 talk found")
    }

    @Test
    fun share_processDeath_restoresTheImportOnce() {
        val activity = launch(share("lego", "yoga"))
        waitFor("The lego")
        composeRule.onNodeWithText("The lego").performClick()
        waitFor("Import 1")
        val saved = Bundle()
        activity.pause().stop().saveInstanceState(saved).destroy()

        launch(share("lego", "yoga"), saved)

        waitFor("Import 1")
        composeRule.onNodeWithText("The lego").assertIsOff()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("My day")
    }

    @Test
    fun share_startedAgainFromRecents_doesNotImportAgain() {
        launch(share("lego").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

        waitForScreen("Schedule")
        composeRule.onNodeWithText("1 talk found").assertDoesNotExist()
    }

    @Test
    fun share_foreignText_explainsHowToShare() {
        launch(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Milk and bread"))

        waitFor(hasText("Share as text", substring = true))
        composeRule.onNodeWithText("Got it").performClick()
        waitForScreen("My day")
    }

    private fun share(vararg slugs: String): Intent {
        val text = slugs.joinToString("\n\n---\n\n") {
            "Title of $it\nSunday, December 27, 2026, 11:00 AM GMT+01:00, fork\n\nhttps://events.ccc.de/congress/2026/hub/event/$it/"
        }
        return Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    }

    private fun launch(intent: Intent, savedState: Bundle? = null): ActivityController<MainActivity> {
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent)
        return if (savedState == null) activity.setup() else activity.setup(savedState)
    }

    private fun picks() = runBlocking { data.planRepository.plan.first().picks }

    private fun waitForScreen(title: String) = waitFor(hasText(title) and isHeading())

    private fun waitFor(text: String) = waitFor(hasText(text))

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun withoutAFrame(block: () -> Unit) {
        val main = shadowOf(Looper.getMainLooper())
        main.pause()
        block()
        main.idle()
    }
}
