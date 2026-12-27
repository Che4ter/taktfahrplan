package app.taktfahrplan

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The links that other apps and websites can open. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class LinkTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val clock = FakeClock()
    private val talk = session("talk", title = "Hacking trains")
        .copy(hubUrl = "https://events.ccc.de/congress/2026/hub/event/hacking-trains/")
    private val rooms = mapOf(fork.id to fork.copy(slug = "hall-seven"))
    private val data = FakeDataContainer(FakeScheduleRepository(listOf(talk), rooms, clock), clock)

    init {
        application.container = AppContainer(data, clock)
    }

    @Test
    fun link_event_opensIt() {
        launch("taktfahrplan://event/talk")

        waitFor(hasText("Hacking trains") and isHeading())
    }

    @Test
    fun link_hub_opensTheEvent() {
        launch("https://events.ccc.de/congress/2026/hub/event/hacking-trains/")

        waitFor(hasText("Hacking trains") and isHeading())
    }

    @Test
    fun link_hubWhileTheAppIsOpen_opensTheEvent() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).setup()
        waitFor(hasText("Now") and isHeading())

        activity.newIntent(link("https://events.ccc.de/congress/2026/hub/en/event/hacking-trains"))

        waitFor(hasText("Hacking trains") and isHeading())
    }

    @Test
    fun link_hubWithUnknownEvent_opensTheBrowser() {
        launch("https://events.ccc.de/congress/2026/hub/event/brand-new/")

        composeRule.waitUntil(timeoutMillis = 5_000) { shadowOf(application).peekNextStartedActivity() != null }
        val browser = shadowOf(application).nextStartedActivity
        assertEquals("https://events.ccc.de/congress/2026/hub/event/brand-new/", browser.dataString)
        assertNotNull("Else it comes back to this app", browser.selector)
    }

    @Test
    fun link_room_showsItsEvents() {
        launch("taktfahrplan://room/hall-seven")
        waitFor(hasSetTextAction() and hasText("Saal fork"))
        waitFor(hasText("Hacking trains"))
    }

    @Test
    fun link_roomWhileTheAppIsOpen_showsItsEvents() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).setup()
        waitFor(hasText("Now") and isHeading())

        activity.newIntent(link("taktfahrplan://room/fork"))

        waitFor(hasSetTextAction() and hasText("Saal fork"))
    }

    @Test
    fun link_unknownRoom_searchesForIt() {
        val before = runBlocking { data.planRepository.plan.first() }
        launch("taktfahrplan://room/No%20such%20room")

        waitFor(hasSetTextAction() and hasText("No such room"))
        assertEquals(before, runBlocking { data.planRepository.plan.first() })
    }

    @Test
    fun link_nonsense_opensNothing() {
        val nonsense = listOf(
            "taktfahrplan:room",
            "taktfahrplan:event/talk",
            "taktfahrplan://room",
            "taktfahrplan://room/",
            "taktfahrplan://room/%20",
            "taktfahrplan://room/a/b",
            "taktfahrplan://room/a%00b",
            "taktfahrplan://room/${"x".repeat(101)}",
            "taktfahrplan://event/",
            "taktfahrplan://event/a%2Fb",
            "taktfahrplan://event/talk/delete",
            "taktfahrplan://event/${"x".repeat(100_000)}",
            "taktfahrplan://plan/talk",
            "https://event/talk",
            "http://events.ccc.de.example.org/congress/2026/hub/event/talk/",
            "https://events.ccc.de/congress/2025/hub/event/talk/",
            "https://events.ccc.de/congress/2026/hub/event/a%2Fb/",
            "https://events.ccc.de/congress/2026/hub/event/${"x".repeat(201)}/",
        )
        for (uri in nonsense) {
            assertNull(uri.take(60), link(uri).placeToOpen())
            assertNull(uri.take(60), link(uri).eventToOpen())
            assertNull(uri.take(60), link(uri).hubEventToOpen())
        }
        assertNull(link("taktfahrplan://room/fork").setAction(Intent.ACTION_SEND).placeToOpen())

        launch(nonsense.last { it.startsWith("taktfahrplan://event") })
        waitFor(hasText("Now") and isHeading())
    }

    @Test
    fun links_areOpenedByThisApp() {
        fun opener(uri: String) =
            application.packageManager.resolveActivity(link(uri).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.name

        assertEquals(MainActivity::class.java.name, opener("taktfahrplan://room/fork"))
        assertEquals(MainActivity::class.java.name, opener("taktfahrplan://event/talk"))
        assertNull(opener("taktfahrplan://plan/talk"))
        for (path in listOf("event/talk", "event/talk/", "en/event/talk/", "de/event/talk")) {
            assertEquals(path, MainActivity::class.java.name, opener("https://events.ccc.de/congress/2026/hub/$path"))
        }
        for (path in listOf("2026/hub/event/talk/edit", "2026/hub/", "2026/hub/assembly/talk/", "2025/hub/event/talk/")) {
            assertNull(path, opener("https://events.ccc.de/congress/$path"))
        }
    }

    private fun link(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))

    private fun launch(uri: String) {
        Robolectric.buildActivity(MainActivity::class.java, link(uri)).setup()
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
