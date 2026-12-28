package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.listPane
import app.taktfahrplan.core.designsystem.rememberListDetailStrategy
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.PickHint
import app.taktfahrplan.feature.schedule.Schedule
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.ScheduleUiState
import app.taktfahrplan.feature.schedule.TestScreen
import app.taktfahrplan.feature.schedule.access
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.contentOf
import app.taktfahrplan.feature.schedule.fork
import app.taktfahrplan.feature.schedule.rooms
import app.taktfahrplan.feature.schedule.session
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultUtils.matchesCheck
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import org.hamcrest.CoreMatchers.allOf
import org.hamcrest.CoreMatchers.anything
import org.hamcrest.CoreMatchers.not
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.TypeSafeMatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

private const val DARK = "de-w411dp-h891dp-night-420dpi"

/** The second day of the congress, with a plan that lies partly in folded halls. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class CalendarScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun calendar_overview_light() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    @Test
    @Config(qualifiers = DARK)
    fun calendar_overview_dark() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    @Test
    fun calendar_shortTitles_light() = capture(zoomSteps = -1, except = shortSession) { TestScreen(content()) }

    @Test
    @Config(qualifiers = DARK)
    fun calendar_shortTitles_dark() = capture(zoomSteps = -1, except = shortSession) { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun calendar_smallPhone_fontScale200_shortTitles() = capture(zoomSteps = -1, except = shortSession) { TestScreen(content()) }

    @Test
    fun calendar_titles_light() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = DARK)
    fun calendar_titles_dark() = capture { TestScreen(content()) }

    @Test
    fun calendar_details_light() = capture(zoomSteps = 1) { TestScreen(content()) }

    @Test
    @Config(qualifiers = DARK)
    fun calendar_details_dark() = capture(zoomSteps = 1) { TestScreen(content()) }

    /** The stages on upper floors have the longest names. */
    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun calendar_smallPhone_stagesOnUpperFloors() = capture(except = shortSession, before = ::scrollToTheLastStage) { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun calendar_smallPhone_fontScale200_stagesOnUpperFloors() = capture(before = ::scrollToTheLastStage) { TestScreen(content()) }

    @Test
    fun calendar_stagesOnUpperFloors() = capture(before = ::scrollToTheLastStage) { TestScreen(content()) }

    private fun scrollToTheLastStage() {
        composeRule.onNode(hasContentDescription("Main stages", substring = true) or hasContentDescription("Hauptbühnen", substring = true))
            .onParent()
            .performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> check(scrollBy(1000f, 0f)) }
    }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun calendar_smallPhone_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun calendar_smallPhone_fontScale200_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun calendar_smallPhone_fontScale200_activeFilters() = capture {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), languages = setOf("de"))
        TestScreen(congressContent(ScheduleInput(filter = filter)))
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun calendar_landscape_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun calendar_landscape() = capture { TestScreen(content()) }

    @Test
    fun calendar_byTrack_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content(colorMode = ColorMode.Track)) }

    @Test
    @Config(fontScale = 2f)
    fun calendar_fontScale200_light() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = DARK, fontScale = 2f)
    fun calendar_fontScale200_dark() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h780dp-420dpi")
    fun calendar_menu() = captureMenu()

    @Test
    @Config(qualifiers = "de-w360dp-h780dp-night-420dpi", fontScale = 2f)
    fun calendar_menu_fontScale200Dark() = captureMenu()

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only way to capture a popup with what is below it
    private fun captureMenu() {
        composeRule.setContent { TaktfahrplanTheme { TestScreen(content().copy(hint = PickHint.LongPress)) } }
        // Without a touch, whose ripple would look different every time.
        composeRule.onNodeWithContentDescription(plan.picks.values.first().title, substring = true)
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        captureScreenRoboImage()
    }

    @Test
    fun calendar_unfoldedHall() = capture {
        // Starts folded, then the screen follows the hall that unfolds.
        var unfolded by remember { mutableStateOf(emptySet<CalendarGroup>()) }
        LaunchedEffect(Unit) { unfolded = setOf(hallB1) }
        TestScreen(content(unfolded = unfolded))
    }

    @Test
    fun calendar_allHallsUnfolded_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content(unfolded = everyHall)) }

    @Test
    fun calendar_filteredDay_sharesTheWidth() = capture {
        TestScreen(content(ScheduleFilter(kinds = setOf(SessionKind.MainStage), stages = setOf("distribute", "fork"))))
    }

    /** More columns than have room for text. */
    @Test
    fun calendar_sevenColumns_overview() = capture(zoomSteps = -2, except = smallBars) {
        TestScreen(content(ScheduleFilter(halls = setOf(Hall.B1)), unfolded = setOf(hallB1)))
    }

    @Test
    fun calendar_withoutARoom() = capture(except = shortSession) {
        var unfolded by remember { mutableStateOf(emptySet<CalendarGroup>()) }
        LaunchedEffect(Unit) { unfolded = setOf(CalendarGroup.NoRoom) }
        TestScreen(content(unfolded = unfolded))
    }

    @Test
    fun calendar_byTrack() = capture { TestScreen(content(colorMode = ColorMode.Track)) }

    @Test
    fun calendar_nothingLeft_offersReset() = capture {
        TestScreen(content(ScheduleFilter(kinds = setOf(SessionKind.Tour), onlyWithoutRecording = true)))
    }

    /** The calendar gets 300 dp here, less than on any phone. */
    @Test
    @Config(qualifiers = "de-w600dp-h891dp-420dpi")
    fun calendar_mediumWidth() = capture(except = behindTheToolbar) { BesideDetail(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun calendar_expandedWidth_besideAnEvent() = capture(except = behindTheToolbar) { BesideDetail(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun calendar_expandedWidth_alone() = capture { TestScreen(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun calendar_expandedWidth_overview() = capture(zoomSteps = -2, except = smallBars) { TestScreen(content()) }

    /** Cancelled, not recorded with and without a pick, only noted for later, too short for its title, and with a message above the strip. */
    @Test
    fun calendar_everyState() = capture(except = shortSession) { TestScreen(everyState()) }

    @Test
    fun hourSheet_light() = capture {
        val hour = checkNotNull(content().calendar).items.filterIsInstance<HourItem>()
            .first { it.group == hallB1 && it.start >= at("28T14:00") }
        Surface { HourSheetContent(hour, ColorMode.Kind, {}, { _, _ -> }, { _, _ -> }, {}, {}) }
    }

    // A finger that taps one of them zooms in. Only screen readers use them as buttons.
    private val smallBars: () -> Matcher<in AccessibilityViewCheckResult> = { matchesCheck(TouchTargetSizeCheck::class.java) }

    // Five minutes stay shorter than a finger, or they would cover what comes next.
    private val shortSession = smallBars

    // The check only sees the part above the toolbar, but the block is tall enough and can be scrolled out from behind it.
    private val behindTheToolbar: () -> Matcher<in AccessibilityViewCheckResult> = {
        val toolbarTop = composeRule.onNode(hasContentDescription("Zoom in") or hasContentDescription("Hineinzoomen")).fetchSemanticsNode().boundsInRoot.top
        val covered = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.positionInRoot.y < toolbarTop && it.positionInRoot.y + it.size.height > toolbarTop && it.size.height >= TOUCH_TARGET * it.layoutInfo.density.density }
            .map { listOf(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width).map(Float::roundToInt) }
        val isCovered = object : TypeSafeMatcher<AccessibilityViewCheckResult>() {
            override fun matchesSafely(result: AccessibilityViewCheckResult) =
                result.element?.boundsInScreen?.let { listOf(it.left, it.top, it.right) in covered } == true

            override fun describeTo(description: Description) {
                description.appendText("is a block behind the toolbar")
            }
        }
        allOf(matchesCheck(TouchTargetSizeCheck::class.java), isCovered)
    }

    private val hallB1 = CalendarGroup.InHall(Hall.B1)
    private val everyHall = Hall.entries.map { CalendarGroup.InHall(it) }.toSet() + CalendarGroup.NoRoom

    /** Sessions around [NOW] on a main stage and in halls that are folded. */
    private val plan = planOf(
        pick("28T13:50", PickState.Going) { it.kind == SessionKind.MainStage },
        pick("28T14:30", PickState.Maybe) { it.kind == SessionKind.MainStage },
        pick("28T15:00", PickState.Going) { congressRooms()[it.roomId]?.hall == Hall.B1 },
        pick("28T16:00", PickState.Maybe) { congressRooms()[it.roomId]?.hall == Hall.B1 },
    )

    private fun everyState(): ScheduleUiState {
        val now = at("27T14:05")
        val live = session("live", "27T14:10", title = "Only here and never again", kind = SessionKind.MainStage, room = fork)
            .copy(recordingPlanned = false)
        val later = session("later", "27T14:00", title = "One for the way home", kind = SessionKind.MainStage, room = access)
        val going = session("going", "27T16:00", "27T16:40", title = "Going and not recorded", kind = SessionKind.MainStage, room = access)
            .copy(recordingPlanned = false)
        val sessions = listOf(
            live,
            later,
            session("over", "27T13:00", "27T13:50", title = "Already over", room = fork),
            session("off", "27T15:20", title = "This one does not take place", room = fork, cancelled = true),
            session("short", "27T15:10", "27T15:15", title = "Five minutes", room = access),
            session("next", "27T15:30", "27T15:50", title = "Twenty minutes with a long title", room = access),
            going,
        )
        val sync = SyncState(now, running = false, error = null)
        return contentOf(Schedule(sessions, rooms), planOf(later to PickState.WatchLater, going to PickState.Going), Settings(), sync, now, ScheduleInput())
            .copy(lastChange = PickChange.Saved(1, PickState.WatchLater))
    }

    private fun pick(from: String, state: PickState, matches: (Session) -> Boolean) =
        congressSessions().sortedBy { it.start }.first { it.start >= at(from) && matches(it) } to state

    private fun content(
        filter: ScheduleFilter = ScheduleFilter(),
        unfolded: Set<CalendarGroup> = emptySet(),
        colorMode: ColorMode = ColorMode.Kind,
    ) = congressContent(ScheduleInput(filter = filter, unfolded = unfolded), plan, NOW, colorMode)

    @Composable
    private fun BesideDetail(state: ScheduleUiState) {
        NavDisplay(
            backStack = listOf("calendar"),
            sceneStrategies = listOf(rememberListDetailStrategy()),
            onBack = {},
            entryProvider = { key ->
                NavEntry(key, metadata = listPane("schedule") { Surface(Modifier.fillMaxSize()) { Box(Modifier) } }) { TestScreen(state) }
            },
        )
    }

    /** Presses a zoom button for each of the [zoomSteps], negative ones for zooming out. */
    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(
        zoomSteps: Int = 0,
        before: () -> Unit = {},
        except: () -> Matcher<in AccessibilityViewCheckResult> = { not(anything()) },
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent { TaktfahrplanTheme { content() } }
        repeat(zoomSteps) { press("Zoom in", "Hineinzoomen") }
        repeat(-zoomSteps) { press("Zoom out", "Herauszoomen") }
        before()
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                checker = RoborazziATFAccessibilityChecker(
                    preset = AccessibilityCheckPreset.LATEST,
                    suppressions = except(),
                ),
                failureLevel = CheckLevel.Warning,
            ),
        )
    }

    /** Without a finger, because the ripple below it fades at its own pace. */
    private fun press(vararg names: String) = composeRule
        .onNode(names.map { hasContentDescription(it) }.reduce(SemanticsMatcher::or))
        .performSemanticsAction(SemanticsActions.OnClick)

    private companion object {
        const val NOW = "28T14:05"

        /** In dp. */
        const val TOUCH_TARGET = 48
    }
}
