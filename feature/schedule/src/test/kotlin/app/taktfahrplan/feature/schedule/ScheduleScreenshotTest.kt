package app.taktfahrplan.feature.schedule

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.listPane
import app.taktfahrplan.core.designsystem.rememberListDetailStrategy
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultUtils.matchesCheck
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityHierarchyCheck
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import org.hamcrest.CoreMatchers.anything
import org.hamcrest.CoreMatchers.not
import org.hamcrest.Matcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ScheduleScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    // With another height the lower edge would leave a line of pixels of a text, which the check takes for low contrast.
    @Test
    @Config(qualifiers = "w411dp-h900dp-420dpi")
    fun scheduleScreen_list_light() = capture { TestScreen(content()) }

    /** What stands above the rows is out of reach for someone who goes from row to row. */
    @Test
    fun scheduleScreen_list_speaksTheStartOfEveryRow() {
        composeRule.setContent { TaktfahrplanTheme { TestScreen(content()) } }

        val times = composeRule.onAllNodes(hasContentDescription(":", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
        assertTrue(times.isNotEmpty())
        assertEquals(emptyList<String>(), times.filter { it.startsWith("until") })
    }

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-night-420dpi")
    fun scheduleScreen_list_dark() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun scheduleScreen_expandedWidth_light() = capture { ListBesideDetail(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-night")
    fun scheduleScreen_expandedWidth_dark() = capture { ListBesideDetail(content()) }

    /** The list gets 300 dp here, less than on any phone. */
    @Test
    @Config(qualifiers = "de-w600dp-h891dp-420dpi")
    fun scheduleScreen_mediumWidth() = capture { ListBesideDetail(content(sync = offline)) }

    // The check mistakes the corners of the search field for its text.
    @Test
    @Config(qualifiers = "de-w600dp-h891dp-420dpi")
    fun scheduleScreen_mediumWidthSearch() = capture(except = TextContrastCheck::class.java) {
        ListBesideDetail(content(ScheduleInput(filter = ScheduleFilter(query = "hack"))))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun scheduleScreen_smallPhone() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun scheduleScreen_smallPhone_fontScale200() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun scheduleScreen_smallPhone_fontScale200_activeFilters() = capture {
        TestScreen(content(ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), languages = setOf("de")))))
    }

    // The check mistakes the corners of the search field for its text.
    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun scheduleScreen_smallPhoneSearch() = capture(except = TextContrastCheck::class.java) {
        TestScreen(content(ScheduleInput(filter = ScheduleFilter(query = "hack"))))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun scheduleScreen_smallPhoneSearch_fontScale200() = capture(except = TextContrastCheck::class.java) {
        TestScreen(content(ScheduleInput(filter = ScheduleFilter(query = "hack"))))
    }

    @Test
    @Config(fontScale = 2f)
    fun scheduleScreen_fontScale200_light() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-420dpi", fontScale = 2f)
    fun scheduleScreen_fontScale200_dark() = capture { TestScreen(content()) }

    // The header cuts off a button.
    @Test
    fun scheduleScreen_scrolled_leavesTheSpaceToTheList() = capture(
        except = TouchTargetSizeCheck::class.java,
        before = { composeRule.onRoot().performTouchInput { swipeUp(startY = 1800f, endY = 640f) } },
    ) { TestScreen(content()) }

    @Test
    fun scheduleScreen_tracksAndOldSchedule() = capture {
        val filter = ScheduleFilter(tracks = setOf(Track.Hardware))
        TestScreen(content(ScheduleInput(filter = filter), offline, ColorMode.Track))
    }

    @Test
    fun scheduleScreen_nothingLeft_offersReset() = capture {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Tour), onlyWithoutRecording = true)
        TestScreen(content(ScheduleInput(filter = filter)))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun scheduleScreen_new() = capture { TestScreen(content(new = someNew)) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-night-420dpi", fontScale = 2f)
    fun scheduleScreen_new_fontScale200_dark() = capture {
        TestScreen(content(ScheduleInput(filter = ScheduleFilter(onlyNew = true)), new = longTitle))
    }

    /** Nothing of it is around now, so the calendar moved. */
    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun calendar_new() = capture {
        TestScreen(content(ScheduleInput(filter = ScheduleFilter(onlyNew = true)), new = someNew - longTitle, view = ScheduleView.Calendar))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun calendar_nothingNewThatDay_fontScale200() = capture {
        val input = ScheduleInput(day = chosen(CongressDay.Day4), filter = ScheduleFilter(onlyNew = true))
        val new = congressSessions().filter { it.start < CongressDay.Day4.start }.map { it.id }.toSet()
        TestScreen(content(input, new = new, view = ScheduleView.Calendar))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h780dp-420dpi")
    fun scheduleScreen_menuOverTheList() = captureMenu()

    @Test
    @Config(qualifiers = "de-w360dp-h780dp-night-420dpi", fontScale = 2f)
    fun scheduleScreen_menuOverTheList_fontScale200Dark() = captureMenu()

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only way to capture a popup with what is below it
    private fun captureMenu() {
        composeRule.setContent { TaktfahrplanTheme { TestScreen(content()) } }
        // Without a touch, whose ripple would look different every time.
        composeRule.onNodeWithContentDescription("«Glory Nails» einplanen").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        captureScreenRoboImage()
    }

    @Test
    fun scheduleScreen_firstStartOffline() = capture {
        TestScreen(ScheduleUiState.Offline(SyncError.Offline, retrying = false))
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-420dpi")
    fun filterSheet_light() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w411dp-h1100dp-night-420dpi")
    fun filterSheet_dark() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w360dp-h1200dp-420dpi")
    fun filterSheet_smallPhone_german() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w411dp-h2200dp-420dpi", fontScale = 2f)
    fun filterSheet_fontScale200() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w360dp-h1200dp-420dpi")
    fun filterSheet_buttonWithShortLabel_isSpokenInFull() {
        composeRule.setContent { TaktfahrplanTheme { Sheet() } }

        composeRule.onNodeWithContentDescription("33 Events anzeigen").assert(hasText("33 anzeigen")).assertHasClickAction()
    }

    private val picks = mapOf("Glory Nails" to PickState.Going, "Blind Date mit dem Texteditor" to PickState.Maybe)

    private val plan = Plan(
        picks = congressSessions().mapNotNull { session ->
            val state = picks[session.title] ?: return@mapNotNull null
            session.id to PlannedSession(session.id, state, session.title, session.start, session.end, place = null)
        }.toMap(),
        own = emptyList(),
        dismissed = congressSessions().filter { "Wackelkarten" in it.title }.map { it.repeatKey }.toSet(),
    )

    private val synced = SyncState(lastSuccess = at("27T12:05"), running = false, error = null)
    private val offline = synced.copy(error = SyncError.Offline)

    private fun content(
        input: ScheduleInput = ScheduleInput(),
        sync: SyncState = synced,
        colorMode: ColorMode = ColorMode.Kind,
        new: Set<SessionId> = emptySet(),
        view: ScheduleView = ScheduleView.List,
    ) = contentOf(
        Schedule(congressSessions(), congressRooms(), added = new), plan, Settings(colorMode, scheduleView = view), sync, at("27T14:05"), input,
    )

    /** The second row of the list, and its title takes two lines. */
    private val longTitle = congressSessions().filter { it.title.startsWith("Digitale Brieftaschen") }.map { it.id }.toSet()

    private val someNew = congressSessions().filterIndexed { index, _ -> index % 9 == 0 }.map { it.id }.toSet() + longTitle

    @Composable
    private fun ListBesideDetail(state: ScheduleUiState) {
        NavDisplay(
            backStack = listOf("list"),
            sceneStrategies = listOf(rememberListDetailStrategy()),
            onBack = {},
            entryProvider = { key ->
                NavEntry(key, metadata = listPane("schedule") { Surface(Modifier.fillMaxSize()) {} }) { TestScreen(state) }
            },
        )
    }

    @Composable
    private fun Sheet() {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop)).with(StartWindow.Evening)
        Surface { FilterSheetContent(content(ScheduleInput(filter = filter), new = someNew), onSetFilter = { _, _ -> }, onRefresh = {}, onShow = {}) }
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(
        except: Class<out AccessibilityHierarchyCheck>? = null,
        before: () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        val suppressed: Matcher<in AccessibilityViewCheckResult> =
            if (except == null) not(anything()) else matchesCheck(except)
        composeRule.setContent { TaktfahrplanTheme { content() } }
        composeRule.waitForIdle()
        before()
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                checker = RoborazziATFAccessibilityChecker(
                    preset = AccessibilityCheckPreset.LATEST,
                    suppressions = suppressed,
                ),
                failureLevel = CheckLevel.Warning,
            ),
        )
    }
}
