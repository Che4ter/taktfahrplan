package app.taktfahrplan.core.ui.share

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import android.service.chooser.ChooserAction
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.testing.startShareProvider
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** What the share sheet of Android gets, and what other apps can read. */
@RunWith(RobolectricTestRunner::class)
class ShareSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val folder = app.cacheDir.resolve("share")

    @Before
    fun startProvider() = app.startShareProvider()

    private fun shareTalk(): Intent {
        composeRule.setContent {
            TaktfahrplanTheme {
                val share = rememberSessionSharing(ColorMode.Kind)
                Button(onClick = { share(talk) }) { Text("Share") }
            }
        }
        composeRule.onNodeWithText("Share").performClick().performClick()
        return nextSheet()
    }

    private fun nextSheet(): Intent {
        composeRule.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(app).peekNextStartedActivity() != null
        }
        return shadowOf(app).nextStartedActivity
    }

    private fun Intent.message(): Intent = checkNotNull(getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))

    private fun Intent.action(): ChooserAction =
        checkNotNull(getParcelableArrayExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, ChooserAction::class.java)).single()

    @Test
    fun share_session_sendsItsTextWithTitleAndPreview() {
        val sheet = shareTalk()
        val message = sheet.message()

        assertEquals(Intent.ACTION_CHOOSER, sheet.action)
        assertEquals(Intent.ACTION_SEND to "text/plain", message.action to message.type)
        assertEquals(talk.title, message.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue(message.getStringExtra(Intent.EXTRA_TEXT).orEmpty().startsWith(talk.title + "\n"))
        assertEquals("content", checkNotNull(message.clipData).getItemAt(0).uri.scheme)
        // Some apps take the text only if there is no file.
        assertFalse(message.hasExtra(Intent.EXTRA_STREAM))
        assertNull("The second tap opened another sheet", shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun share_asPicture_sendsThePictureWithTextAndDescription() {
        val action = shareTalk().action()
        assertEquals("Share as picture", action.label)
        val intent = action.action
        assertTrue(intent.isActivity && intent.isImmutable)

        intent.send()
        val message = nextSheet().message()

        assertEquals(Intent.ACTION_SEND to "image/png", message.action to message.type)
        assertTrue(message.getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains(talk.hubUrl))
        val uri = checkNotNull(message.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        val clip = checkNotNull(message.clipData)
        assertEquals(uri, clip.getItemAt(0).uri)
        assertTrue(clip.description.label.startsWith("Picture of “${talk.title}”"))
        val picture = app.contentResolver.openInputStream(uri).use(BitmapFactory::decodeStream)
        assertEquals(1080 to 1350, picture.width to picture.height)
    }

    @Test
    fun share_grants_areOnlyForReading() {
        val sheet = shareTalk()

        for (intent in listOf(sheet, sheet.message())) {
            val grants = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags and grants)
        }
    }

    @Test
    fun shareSheet_noRoomForThePicture_sharesTheText() {
        folder.parentFile?.mkdirs()
        folder.writeText("no folder")

        assertNull(CardFiles(app).add(bitmap()))
        val sheet = app.shareSheet("title", "text", picture = null, asPicture = "Share as picture")

        assertNull(sheet.getParcelableArrayExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, ChooserAction::class.java))
        assertEquals("text", sheet.message().getStringExtra(Intent.EXTRA_TEXT))
        folder.delete()
    }

    @Test
    fun cardFiles_everyPicture_hasItsOwnAddressAndOldOnesGo() {
        val files = CardFiles(app)
        val first = checkNotNull(files.add(bitmap()))
        val old = folder.listFiles().orEmpty().single()
        val second = files.add(bitmap(), System.currentTimeMillis() + 23.hours.inWholeMilliseconds)
        assertNotEquals(first, second)
        assertEquals(2, folder.listFiles().orEmpty().size)

        files.add(bitmap(), System.currentTimeMillis() + 1.days.inWholeMilliseconds + 60_000)

        assertFalse(old.exists())
        assertEquals(1, folder.listFiles().orEmpty().size)
    }

    @Test
    fun cardFiles_name_tellsNothingAboutTheSession() {
        val uri = checkNotNull(CardFiles(app).add(bitmap()))

        assertEquals("${app.packageName}.share", uri.authority)
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null).use {
            assertTrue(checkNotNull(it).moveToFirst())
            assertEquals("40C3.png", it.getString(0))
        }
    }

    @Test
    fun provider_otherFiles_areNotReachable() {
        val withProviders = PackageManager.PackageInfoFlags.of(PackageManager.GET_PROVIDERS.toLong())
        val provider = app.packageManager.getPackageInfo(app.packageName, withProviders).providers.orEmpty()
            .single { it.authority == "${app.packageName}.share" }
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)

        val secret = app.filesDir.resolve("settings.preferences_pb").apply { writeText("secret") }
        val inCache = app.cacheDir.resolve("other").apply { writeText("secret") }
        val paths = listOf("cards/../other", "cards/../../files/${secret.name}", "root${secret.path}", "files/${secret.name}", inCache.name)
        for (path in paths) {
            val uri = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(provider.authority).path(path).build()
            assertThrows(path, Exception::class.java) { app.contentResolver.openInputStream(uri)?.close() ?: error("nothing") }
        }
    }

    private fun bitmap() = Bitmap.createBitmap(4, 5, Bitmap.Config.ARGB_8888)
}
