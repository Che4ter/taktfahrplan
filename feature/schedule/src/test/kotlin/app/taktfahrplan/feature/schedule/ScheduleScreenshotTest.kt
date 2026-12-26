package app.taktfahrplan.feature.schedule

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.listPane
import app.taktfahrplan.core.designsystem.rememberListDetailStrategy
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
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
    fun scheduleScreen_list_light() = capture { Schedule(content()) }

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-night-420dpi")
    fun scheduleScreen_list_dark() = capture { Schedule(content()) }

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
    fun scheduleScreen_smallPhone() = capture { Schedule(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun scheduleScreen_smallPhone_fontScale200() = capture { Schedule(content()) }

    // The check mistakes the corners of the search field for its text.
    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun scheduleScreen_smallPhoneSearch() = capture(except = TextContrastCheck::class.java) {
        Schedule(content(ScheduleInput(filter = ScheduleFilter(query = "hack"))))
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun scheduleScreen_smallPhoneSearch_fontScale200() = capture(except = TextContrastCheck::class.java) {
        Schedule(content(ScheduleInput(filter = ScheduleFilter(query = "hack"))))
    }

    @Test
    @Config(fontScale = 2f)
    fun scheduleScreen_fontScale200_light() = capture { Schedule(content()) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-420dpi", fontScale = 2f)
    fun scheduleScreen_fontScale200_dark() = capture { Schedule(content()) }

    // The header cuts off a button.
    @Test
    fun scheduleScreen_scrolled_leavesTheSpaceToTheList() = capture(
        except = TouchTargetSizeCheck::class.java,
        before = { composeRule.onRoot().performTouchInput { swipeUp(startY = 1800f, endY = 600f) } },
    ) { Schedule(content()) }

    @Test
    fun scheduleScreen_tracksAndOldSchedule() = capture {
        val filter = ScheduleFilter(tracks = setOf(Track.Hardware))
        Schedule(content(ScheduleInput(filter = filter), offline, ColorMode.Track))
    }

    @Test
    fun scheduleScreen_nothingLeft_offersReset() = capture {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Tour), onlyWithoutRecording = true)
        Schedule(content(ScheduleInput(filter = filter)))
    }

    @Test
    fun scheduleScreen_firstStartOffline() = capture {
        Schedule(ScheduleUiState.Offline(SyncError.Offline, retrying = false))
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-420dpi")
    fun filterSheet_light() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w411dp-h1100dp-night-420dpi")
    fun filterSheet_dark() = capture { Sheet() }

    @Test
    @Config(qualifiers = "de-w411dp-h2200dp-420dpi", fontScale = 2f)
    fun filterSheet_fontScale200() = capture { Sheet() }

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
    ) = contentOf(Schedule(congressSessions(), congressRooms()), plan, Settings(colorMode, scheduleView = ScheduleView.List), sync, at("27T14:05"), input)

    @Composable
    private fun Schedule(state: ScheduleUiState) {
        ScheduleScreen(
            uiState = state,
            onOpenSession = {},
            onOpenSettings = {},
            onRefresh = {},
            onSelectDay = {},
            onShowNow = {},
            onSearch = {},
            onToggleKind = {},
            onToggleTrack = {},
            onSetColorMode = {},
            onSetFilter = { _, _ -> },
            onResetFilter = {},
            onExpandGroup = {},
            onSetView = {},
            onToggleHall = {},
            onToggleEarlier = {},
            onTogglePick = {},
            onSetPick = { _, _ -> },
            onUndo = {},
            onChangeShown = {},
        )
    }

    @Composable
    private fun ListBesideDetail(state: ScheduleUiState) {
        NavDisplay(
            backStack = listOf("list"),
            sceneStrategies = listOf(rememberListDetailStrategy()),
            onBack = {},
            entryProvider = { key ->
                NavEntry(key, metadata = listPane("schedule") { Surface(Modifier.fillMaxSize()) {} }) { Schedule(state) }
            },
        )
    }

    @Composable
    private fun Sheet() {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop)).with(StartWindow.Evening)
        Surface { FilterSheetContent(content(ScheduleInput(filter = filter)), onSetFilter = { _, _ -> }, onShow = {}) }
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
