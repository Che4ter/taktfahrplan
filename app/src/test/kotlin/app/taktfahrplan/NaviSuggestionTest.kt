package app.taktfahrplan

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class NaviSuggestionTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val clock = FakeClock()
    private val rooms = mapOf(fork.id to fork.copy(slug = "fork"))
    private val data = FakeDataContainer(FakeScheduleRepository(listOf(session("talk", title = "Hacking trains")), rooms, clock), clock)

    init {
        application.container = AppContainer(data, clock)
    }

    @Test
    fun way_withoutNavi_suggestsItOnlyOnce() {
        openEvent()

        showWay()
        waitFor(hasText("Congress Navi"))
        assertNull(shadowOf(application).peekNextStartedActivity())
        composeRule.onNodeWithText("Open c3nav").performClick()
        composeRule.waitForIdle()
        assertShowsWay()
        assertTrue(isSuggested())

        showWay()
        composeRule.onNodeWithText("Congress Navi").assertDoesNotExist()
        assertShowsWay()
    }

    @Test
    fun way_download_opensThePageOfNavi() {
        openEvent()

        showWay()
        waitFor(hasText("Download"))
        composeRule.onNodeWithText("Download").performClick()
        composeRule.waitForIdle()

        assertEquals("https://github.com/Che4ter/congress-navi/releases/latest", shadowOf(application).nextStartedActivity.dataString)
        assertTrue(isSuggested())
    }

    @Test
    fun way_withNavi_isShownAtOnce() {
        val main = ComponentName("app.congressnavi", "app.congressnavi.MainActivity")
        shadowOf(application.packageManager).run {
            addActivityIfNotPresent(main)
            addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        openEvent()

        showWay()

        assertShowsWay()
        assertFalse(isSuggested())
    }

    @Test
    @Config(qualifiers = "+de")
    fun suggestion_german() {
        openEvent()
        showWay("Weg zeigen")
        waitFor(hasText("Herunterladen"))

        composeRule.onNode(isDialog()).captureRoboImage()
    }

    private fun openEvent() {
        Robolectric.buildActivity(
            MainActivity::class.java,
            Intent(Intent.ACTION_VIEW, "taktfahrplan://event/talk".toUri()),
        ).setup()
    }

    private fun showWay(label: String = "Show the way") {
        waitFor(hasContentDescription(label) and hasClickAction())
        composeRule.onNode(hasContentDescription(label) and hasClickAction())
            .performScrollTo()
            // Without a touch, whose ripple would be in the picture.
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun assertShowsWay() =
        assertEquals(WayActivity::class.java.name, shadowOf(application).nextStartedActivity.component?.className)

    private fun isSuggested() = runBlocking { data.settingsRepository.settings.first().naviSuggested }

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
