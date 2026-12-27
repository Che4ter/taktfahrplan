package app.taktfahrplan.feature.plan.importing

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.SharedSessions
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImportSourceRouteTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val shared = mutableListOf<SharedSessions>()
    private val export = """{"lectures":[{"lecture_id":"6a1f","title":"Lego"}]}"""
    private val uri = Uri.parse("content://org.example.files/favourites.json")

    private val clipboard get() = composeRule.activity.getSystemService(ClipboardManager::class.java)

    @Before
    fun show() {
        val viewModel = ImportSourceViewModel()
        composeRule.setContent { TaktfahrplanTheme { ImportSourceRoute(viewModel, onShared = shared::add, onBack = {}) } }
    }

    @Test
    fun importSource_paste_readsTheClipboardOnTheTapOnly() {
        clipboard.setPrimaryClip(ClipData.newPlainText(null, export))
        composeRule.waitForIdle()
        assertEquals(emptyList<SharedSessions>(), shared)

        composeRule.onNodeWithText("Paste").performScrollTo().performClick()

        waitForShared()
        assertEquals(listOf("Lego"), shared.single().sessions.map { it.title })
    }

    @Test
    fun importSource_pasteWithoutText_saysSo() {
        composeRule.onNodeWithText("Paste").performScrollTo().performClick()

        composeRule.onNodeWithText("The clipboard holds no text.").assertIsDisplayed()
        clipboard.setPrimaryClip(ClipData.newRawUri(null, uri))
        composeRule.onNodeWithText("Paste").performScrollTo().performClick()
        composeRule.onNodeWithText("The clipboard holds no text.").assertIsDisplayed()
        assertEquals(emptyList<SharedSessions>(), shared)
    }

    @Test
    fun importSource_textInTheField_isReadOnContinue() {
        field().performTextReplacement(export)
        composeRule.onNodeWithText("Paste").assertDoesNotExist()
        assertEquals(emptyList<SharedSessions>(), shared)

        composeRule.onNodeWithText("Continue").performScrollTo().performClick()

        waitForShared()
        assertEquals(listOf("Lego"), shared.single().sessions.map { it.title })
    }

    @Test
    fun importSource_textWithoutEvents_staysForAnotherTry() {
        field().performTextReplacement("Milk and bread")
        composeRule.onNodeWithText("Continue").performScrollTo().performClick()

        composeRule.waitUntil(5_000) {
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("This text contains no events of 40C3.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Milk and bread").assertIsDisplayed()
        assertEquals(emptyList<SharedSessions>(), shared)
    }

    private fun field() = composeRule.onNode(hasSetTextAction())

    /** The answer comes through the main looper, which waiting alone does not run. */
    private fun waitForShared() = composeRule.waitUntil(5_000) {
        composeRule.waitForIdle()
        shared.isNotEmpty()
    }
}
