package app.taktfahrplan

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

        waitFor("2 events found")
        composeRule.onNode(hasText("Now") and hasClickAction()).assertIsSelected()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("Now")
        assertEquals(emptyMap<Any, Any>(), picks())
    }

    @Test
    fun share_appOpen_opensTheImportInIt() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")

        activity.newIntent(share("lego"))
        waitFor("1 event found")

        activity.newIntent(share("yoga", "talk"))
        waitFor("2 events found")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("Now")
    }

    @Test
    fun share_import_showsMyDayAndCanBeUndone() {
        runBlocking { data.planRepository.setPick(sessions[2].id, PickState.Going) }
        val before = picks()
        launch(share("lego", "yoga", "talk"))
        waitFor("Import 2")

        composeRule.onNodeWithText("Import 2").performClick()
        waitFor("2 events imported")
        waitForScreen("My day")
        assertEquals(sessions.map { it.id }.toSet(), picks().keys)

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(5_000) { picks() == before }
        composeRule.onNodeWithText("2 events imported").assertDoesNotExist()
    }

    @Test
    fun share_backFromMyDayAfterImport_showsNow() {
        val activity = launch(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithText("Import 1").performClick()
        waitForScreen("My day")

        activity.get().onBackPressedDispatcher.onBackPressed()

        waitForScreen("Now")
    }

    /** What a screen reader offers for a row. */
    private fun SemanticsNode.pickAction(label: String) =
        config.getOrNull(SemanticsActions.CustomActions)?.find { it.label == label }

    @Test
    fun share_changeFailsAfterImport_messagesDoNotCoverEachOther() {
        runBlocking { data.planRepository.setPick(sessions[2].id, PickState.WatchLater) }
        launch(share("lego", "yoga"))
        waitFor("Import 2")
        composeRule.onNodeWithText("Import 2").performClick()
        waitFor("2 events imported")
        composeRule.onNodeWithContentDescription("Watch later", substring = true).performClick()
        val canBeMarked = SemanticsMatcher("can be marked") { it.pickAction("Maybe") != null }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(canBeMarked).fetchSemanticsNodes().isNotEmpty() }

        data.planRepository.failing = true
        val row = composeRule.onAllNodes(canBeMarked).onFirst().fetchSemanticsNode()
        composeRule.runOnUiThread { row.pickAction("Maybe")?.action?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 events imported").assertIsDisplayed()
        composeRule.onNodeWithText("Could not be saved").assertDoesNotExist()

        composeRule.mainClock.advanceTimeBy(11_000)
        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("2 events imported").assertDoesNotExist()
    }

    @Test
    fun share_sheetOpenOnMyDay_showsTheMessageOnceItIsClosed() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitFor(hasContentDescription("Add"))
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Title").performTextInput("Shift")

        activity.newIntent(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithText("Import 1").performClick()
        waitFor("Shift")
        composeRule.mainClock.advanceTimeBy(11_000)
        composeRule.onNodeWithText("1 event imported").assertDoesNotExist()
        composeRule.onNodeWithText("Shift").assertExists()

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        waitFor("1 event imported")
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(5_000) { picks().isEmpty() }
    }

    @Test
    fun share_shortlistOpen_goesBackToItOrOnToMyDay() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitFor(hasText("Plan") and hasClickAction())
        composeRule.onNode(hasText("Plan") and hasClickAction()).performClick()
        waitForScreen("Plan")

        activity.newIntent(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("Plan")

        activity.newIntent(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithText("Import 1").performClick()
        waitForScreen("My day")
        waitFor("1 event imported")
    }

    @Test
    fun share_rotatedAfterImport_doesNotImportAgain() {
        val activity = launch(share("lego"))
        waitFor("Import 1")
        composeRule.onNodeWithText("Import 1").performClick()
        waitFor("1 event imported")

        activity.recreate()

        waitForScreen("My day")
        composeRule.onNodeWithText("1 event found").assertDoesNotExist()
        composeRule.onNodeWithText("1 event imported").assertExists()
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
        waitForScreen("Now")
    }

    @Test
    fun share_recreatedBeforeItWasShown_isNotLost() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")

        // Without a frame in between, as if the phone had been turned in the other app.
        withoutAFrame { activity.newIntent(share("lego")).recreate() }

        waitFor("1 event found")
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
        waitForScreen("Now")
    }

    @Test
    fun share_startedAgainFromRecents_doesNotImportAgain() {
        launch(share("lego").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

        waitForScreen("Now")
        composeRule.onNodeWithText("1 event found").assertDoesNotExist()
    }

    @Test
    fun share_foreignText_explainsHowToShare() {
        launch(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Milk and bread"))

        waitFor(hasText("Share as text", substring = true))
        composeRule.onNodeWithText("Got it").performClick()
        waitForScreen("Now")
    }

    @Test
    fun share_unreadableExtra_opensTheImport() {
        launch(share("lego").putExtra("other", Unreadable()).throughParcel())

        waitFor("1 event found")
    }

    @Test
    fun share_unreadableText_explainsHowToShare() {
        listOf<Intent.() -> Unit>(
            { putExtra(Intent.EXTRA_TEXT, Unreadable()) },
            { putExtra(Intent.EXTRA_TEXT, 7) },
            {},
        ).forEach { putText ->
            val activity = launch(Intent(Intent.ACTION_SEND).setType("text/plain").apply(putText).throughParcel())
            waitFor(hasText("Share as text", substring = true))
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun share_extraNamedDeselected_changesNothing() = checkImportWith(Bundle().apply { putInt("deselected", 1) })

    @Test
    fun share_extraNamedState_changesNothing() = checkImportWith(Bundle().apply { putString("state", "Going") })

    @Test
    fun share_extraNamedSchedule_changesNothing() = checkImportWith(Bundle().apply { putInt("schedule", 1) })

    private fun checkImportWith(extras: Bundle) {
        launch(share("lego", "yoga").putExtras(extras).throughParcel())

        waitFor("Import 2")
        composeRule.onNodeWithText("Maybe").assertIsSelected()
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(legoInTheSchedule)
    }

    @Test
    fun launcher_foreignExtras_changeNothing() {
        launch(Intent(Intent.ACTION_MAIN).putExtras(foreignExtras()).throughParcel())

        waitForScreen("Now")
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(legoInTheSchedule)
    }

    @Test
    fun share_foreignExtrasWhileOpen_changeNothing() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")

        activity.newIntent(share("lego", "yoga").putExtras(foreignExtras()).throughParcel())
        waitFor("Import 2")
        composeRule.onNodeWithText("Maybe").assertIsSelected()
        assertNull(activity.get().intent.extras)
    }

    @Test
    fun share_largeJson_isNotInTheSavedState() {
        val json = largeExport()
        assertTrue(json.length > 200_000)
        val intent = { Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, json) }
        val shared = { intent().apply { clipData = ClipData.newPlainText(null, json) }.throughParcel() }

        val first = launch(shared())
        waitFor("Import 3")
        val saved = first.saveAndDestroy()
        assertTrue("${saved.sizeInParcel()} bytes", saved.sizeInParcel() < 60_000)

        // The system still has the whole intent and hands it over again.
        val second = launch(shared(), saved)
        waitFor("Import 3")
        assertNull(second.get().intent.extras)
        assertNull(second.get().intent.clipData)
        val savedAgain = second.saveAndDestroy()
        assertTrue("${savedAgain.sizeInParcel()} bytes", savedAgain.sizeInParcel() < 60_000)
    }

    @Test
    fun share_processDeathBeforeAnythingWasSaved_opensTheImportAgain() {
        launch(share("lego")).pause().stop().destroy()

        launch(share("lego"))

        waitFor("1 event found")
    }

    @Test
    fun shareFile_json_opensTheImport() {
        serve { export("lego", "yoga").byteInputStream() }

        launch(shareFile())

        waitFor("2 events found")
    }

    @Test
    fun shareFile_appOpen_opensTheImportInIt() {
        serve { export("lego").byteInputStream() }
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")

        activity.newIntent(shareFile())

        waitFor("1 event found")
    }

    @Test
    fun shareFile_providerThrows_saysThatNothingWasFound() {
        serve { throw SecurityException() }

        launch(shareFile())

        waitFor(hasText("contains no events", substring = true))
    }

    @Test
    fun shareFile_endless_saysThatItIsTooLong() {
        serve {
            object : InputStream() {
                override fun read(): Int = ' '.code
            }
        }

        launch(shareFile())

        waitFor(hasText("too long", substring = true))
    }

    @Test
    fun shareFile_rotatedWhileBeingRead_opensTheImportOnce() {
        val answer = CountDownLatch(1)
        var reads = 0
        serve {
            reads++
            answer.await(10, TimeUnit.SECONDS)
            export("lego").byteInputStream()
        }
        val activity = launch(shareFile())
        waitForScreen("Now")

        activity.recreate()
        answer.countDown()

        waitFor("1 event found")
        assertEquals(1, reads)
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForScreen("Now")
    }

    /** The Fahrplan app can hand over its JSON as a text too. */
    @Test
    fun share_jsonAsText_opensTheImport() {
        launch(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, export("lego")))

        waitFor("1 event found")
    }

    @Test
    fun manifest_sharedJsonAndText_reachTheApp() {
        val application = ApplicationProvider.getApplicationContext<TestApplication>()

        listOf("text/plain", "application/json").forEach { type ->
            val share = Intent(Intent.ACTION_SEND).setType(type).setPackage(application.packageName)
            assertEquals(type, MainActivity::class.java.name, share.resolveActivity(application.packageManager)?.className)
        }
    }

    private val file = Uri.parse("content://org.example.files/favourites.json")

    private fun serve(content: () -> InputStream) = shadowOf(
        ApplicationProvider.getApplicationContext<TestApplication>().contentResolver,
    ).registerInputStreamSupplier(file, content)

    private fun shareFile() = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, file)

    private fun export(vararg slugs: String) = slugs.joinToString(",", prefix = """{"lectures":[""", postfix = "]}") {
        """{"lecture_id":"id-$it","title":"Title of $it","url":"https://events.ccc.de/congress/2026/hub/event/$it/"}"""
    }

    /** Names that the ViewModels save under, with values of other types or meanings. */
    private fun foreignExtras() = Bundle().apply {
        putInt("deselected", 1)
        putString("state", "Going")
        putInt("schedule", 1)
        putParcelable("other", Unreadable())
    }

    /** Three known sessions among many, each with a long description. */
    private fun largeExport(): String {
        val slugs = sessions.map { it.id.value } + List(97) { "unknown-$it" }
        return slugs.joinToString(",", prefix = """{"lectures":[""", postfix = "]}") {
            """{"lecture_id":"id-$it","title":"Title of $it","url":"https://events.ccc.de/congress/2026/hub/event/$it/",""" +
                """"description":"${"Long text. ".repeat(300)}"}"""
        }
    }

    private fun ActivityController<MainActivity>.saveAndDestroy(): Bundle {
        composeRule.waitForIdle()
        return Bundle().also { pause().stop().saveInstanceState(it).destroy() }
    }

    private fun Bundle.sizeInParcel(): Int = inParcel { it.writeBundle(this); it.dataSize() }

    /** As it arrives from another process, where nothing in it was read yet. */
    private fun Intent.throughParcel(): Intent {
        val bytes = inParcel { it.writeParcelable(this, 0); it.marshall() }
        return inParcel {
            it.unmarshall(bytes, 0, bytes.size)
            it.setDataPosition(0)
            checkNotNull(it.readParcelable(Intent::class.java.classLoader, Intent::class.java))
        }
    }

    private fun <T> inParcel(use: (Parcel) -> T): T {
        val parcel = Parcel.obtain()
        return try {
            use(parcel)
        } finally {
            parcel.recycle()
        }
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

    private val legoInTheSchedule = hasContentDescription("The lego", substring = true)

    private fun picks() = runBlocking { data.planRepository.plan.first().picks }

    private fun waitForScreen(title: String) = waitFor(isScreen(title))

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

/** Can be written but not read, like a class that only the other app has. */
@Suppress("ParcelCreator") // reason: the missing creator is what makes it unreadable
private class Unreadable : Parcelable {
    override fun writeToParcel(dest: Parcel, flags: Int) = Unit

    override fun describeContents() = 0
}
