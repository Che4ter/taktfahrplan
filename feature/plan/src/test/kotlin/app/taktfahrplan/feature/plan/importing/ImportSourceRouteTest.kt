package app.taktfahrplan.feature.plan.importing

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.SharedSessions
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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
        val viewModel = ImportSourceViewModel({ ImportFile.Text(if (it == uri) export else "") })
        composeRule.setContent { TaktfahrplanTheme { ImportSourceRoute(viewModel, onShared = shared::add, onBack = {}) } }
    }

    @Test
    fun importSource_paste_readsTheClipboardOnTheTapOnly() {
        clipboard.setPrimaryClip(ClipData.newPlainText(null, export))
        composeRule.waitForIdle()
        assertEquals(emptyList<SharedSessions>(), shared)

        composeRule.onNodeWithText("Paste").performClick()

        waitForShared()
        assertEquals(listOf("Lego"), shared.single().sessions.map { it.title })
    }

    @Test
    fun importSource_pasteWithoutText_saysSo() {
        composeRule.onNodeWithText("Paste").performClick()

        composeRule.onNodeWithText("The clipboard holds no text.").assertIsDisplayed()
        clipboard.setPrimaryClip(ClipData.newRawUri(null, uri))
        composeRule.onNodeWithText("Paste").performClick()
        composeRule.onNodeWithText("The clipboard holds no text.").assertIsDisplayed()
        assertEquals(emptyList<SharedSessions>(), shared)
    }

    @Test
    fun importSource_chooseFile_asksForJsonAndTextAndReadsTheChoice() {
        composeRule.onNodeWithText("Choose file").performClick()

        val started = shadowOf(composeRule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, started.intent.action)
        assertEquals(
            listOf("application/json", "text/*", "application/octet-stream"),
            started.intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList(),
        )
        shadowOf(composeRule.activity).receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(uri))

        waitForShared()
        assertEquals(1, shared.size)
    }

    @Test
    fun importSource_cancelledChoice_changesNothing() {
        composeRule.onNodeWithText("Choose file").performClick()
        val started = shadowOf(composeRule.activity).nextStartedActivityForResult

        shadowOf(composeRule.activity).receiveResult(started.intent, Activity.RESULT_CANCELED, null)

        composeRule.onNodeWithText("Choose file").assertIsDisplayed()
        assertEquals(emptyList<SharedSessions>(), shared)
    }

    /** The answer comes through the main looper, which waiting alone does not run. */
    private fun waitForShared() = composeRule.waitUntil(5_000) {
        composeRule.waitForIdle()
        shared.isNotEmpty()
    }
}
