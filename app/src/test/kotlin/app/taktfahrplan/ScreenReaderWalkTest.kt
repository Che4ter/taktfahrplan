package app.taktfahrplan

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goes through the semantics of every screen as a screen reader or Voice Access would: each control has a name and a role,
 * no two have the same name, and each is large enough for a finger.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ScreenReaderWalkTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clock = FakeClock(berlin("27T14:04"))
    private val sessions = listOf(
        session("early", "27T13:00", "27T14:30", title = "Early bird"),
        session("talk", "27T14:20", "27T15:20", SessionKind.MainStage, "Celestial navigation"),
        session("yoga1", "27T16:00", "27T17:00", title = "Yoga #1"),
        session("clash", "27T16:30", "27T17:30", title = "Tea at the same time"),
        session("yoga2", "28T10:00", "28T11:00", title = "Yoga #2"),
    )
    private val data = FakeDataContainer(FakeScheduleRepository(sessions, mapOf(fork.id to fork), clock), clock)

    @Before
    fun launch() {
        runBlocking {
            data.planRepository.setPick(SessionId("talk"), PickState.Going)
            data.planRepository.setPick(SessionId("yoga1"), PickState.Going)
        }
        ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(data, clock)
        val _ = Robolectric.buildActivity(MainActivity::class.java).setup()
        waitFor(hasText("Celestial navigation"))
    }

    @Test
    fun now_isAccessible() = walk()

    @Test
    fun roomSheet_isAccessible() {
        composeRule.onNodeWithText("Where are you?").performScrollTo().performClick()
        waitFor(isDialog())
        walk()
    }

    @Test
    fun calendar_isAccessible() {
        openSchedule()
        walk()
    }

    @Test
    fun calendarShortTitles_isAccessible() {
        openSchedule()
        composeRule.onNodeWithContentDescription("Zoom out").performClick()
        walk()
    }

    @Test
    fun calendarOverview_isAccessible() {
        openSchedule()
        repeat(2) { composeRule.onNodeWithContentDescription("Zoom out").performClick() }
        walk()
    }

    @Test
    fun list_isAccessible() {
        openSchedule()
        composeRule.onNodeWithContentDescription("Show as list").performClick()
        waitFor(hasText("Yoga #1"))
        walk()
    }

    @Test
    fun search_isAccessible() {
        openSchedule()
        composeRule.onNodeWithContentDescription("Search").performClick()
        walk()
    }

    @Test
    fun search_withHits_isAccessible() {
        search("yoga")
        waitFor(hasContentDescription("2 hits"))
        walk()
    }

    @Test
    fun search_withoutHits_isAccessible() {
        search("knitting")
        waitFor(hasContentDescription("Nothing found for “knitting”."))
        walk()
    }

    @Test
    fun filter_isAccessible() {
        openSchedule()
        composeRule.onNodeWithContentDescription("Filter").performClick()
        waitFor(isDialog())
        walk()
    }

    @Test
    fun event_isAccessible() {
        composeRule.onNodeWithText("Celestial navigation").performClick()
        waitFor(isDialog())
        waitFor(hasText("Celestial navigation") and isHeading())
        walk()
    }

    @Test
    fun myDay_isAccessible() {
        openMyDay()
        walk()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun myDay_onItsSide_isAccessible() {
        openMyDay()
        walk()
    }

    @Test
    fun watchLater_isAccessible() {
        openMyDay()
        composeRule.onNode(hasContentDescription("Watch later", substring = true) and hasClickAction()).performClick()
        walk()
    }

    @Test
    fun addMenu_isAccessible() {
        openMyDay()
        composeRule.onNodeWithContentDescription("Add").performClick()
        waitFor(hasText("Add own entry"))
        walk()
    }

    @Test
    fun roomSheet_typed_isAccessible() {
        composeRule.onNodeWithText("Where are you?").performScrollTo().performClick()
        waitFor(isDialog())
        composeRule.onNode(hasSetTextAction()).performTextInput("for")
        walk()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun calendar_onItsSide_isAccessible() {
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(hasContentDescription("Calendar"))
        walk()
    }

    @Test
    fun ownEntry_isAccessible() {
        openMyDay()
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        waitFor(isDialog())
        walk()
    }

    @Test
    fun shortlist_isAccessible() {
        openMyDay()
        composeRule.onNode(hasContentDescription("Plan, ", substring = true)).performClick()
        waitFor(hasText("Workshop"))
        walk()
    }

    @Test
    fun settings_isAccessible() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("App language"))
        walk()
    }

    @Test
    fun languages_areAccessible() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("App language"))
        composeRule.onNodeWithText("App language").performClick()
        waitFor(isDialog())
        walk()
    }

    @Test
    fun importSource_isAccessible() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("Import events"))
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()
        waitFor(hasText("Paste"))
        walk()
    }

    @Test
    fun licenses_isAccessible() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        waitFor(hasText("Licences of the libraries"))
        composeRule.onNodeWithText("Licences of the libraries").performScrollTo().performClick()
        waitFor(hasText("Apache License 2.0"))
        walk()
    }

    private fun search(text: String) {
        openSchedule()
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
    }

    private fun openSchedule() {
        composeRule.onNode(hasText("Schedule") and hasClickAction()).performClick()
        waitFor(hasContentDescription("Yoga #1", substring = true))
        composeRule.waitForIdle()
    }

    private fun openMyDay() {
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitFor(hasContentDescription("Plan, ", substring = true))
        composeRule.waitForIdle()
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** Only of the window on top, because the others are out of reach. */
    private fun walk() {
        composeRule.waitForIdle()
        val hasDialog = composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()
        val roots = composeRule.onAllNodes(if (hasDialog) isDialog() else isRoot()).fetchSemanticsNodes()
        val controls = roots.last().withDescendants().filter { it.isControl && !it.boundsInRoot.isEmpty }.toList()
        assertTrue("There is nothing to walk through", controls.size > 1)

        val problems = controls.filter { it.name.isBlank() }.map { "No name: ${it.config}" } +
            controls.filter { !it.hasRole }.map { "No role: ${it.name}" } +
            controls.filter { it.isTooSmall }.map { "Too small, ${it.touchSize}: ${it.name}" } +
            unspokenTexts(if (hasDialog) isDialog() else isRoot()) +
            controls.groupBy { it.name }.filterValues { it.size > 1 }.map { (name, same) -> "${same.size} times: $name" }
        assertEquals("", problems.joinToString("\n"))
    }

    private fun SemanticsNode.withDescendants(): Sequence<SemanticsNode> = sequence {
        yield(this@withDescendants)
        children.forEach { yieldAll(it.withDescendants()) }
    }

    private val SemanticsNode.isControl: Boolean
        get() = SemanticsActions.OnClick in config || SemanticsActions.SetProgress in config || SemanticsActions.SetText in config

    private val SemanticsNode.name: String
        get() = (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text })
            .joinToString()

    /** The handle and the surroundings of Material's own sheet have none, and what they do is in their names and labels. */
    private val SemanticsNode.hasRole: Boolean
        get() = name in setOf("Close sheet", "Drag handle") || SemanticsProperties.Role in config || SemanticsActions.SetText in config || SemanticsProperties.ProgressBarRangeInfo in config

    /**
     * What someone would say who sees a control and speaks to it, if its description replaces that by something else. Word by
     * word, because a day shows "Sun 27" and is called "Sunday, December 27".
     */
    private fun unspokenTexts(window: SemanticsMatcher): List<String> =
        composeRule.onAllNodes(window, useUnmergedTree = true).fetchSemanticsNodes().last().withDescendants()
            .filter { it.isControl && SemanticsProperties.ContentDescription in it.config }
            .flatMap { control ->
                val name = control.config[SemanticsProperties.ContentDescription].joinToString() +
                    control.config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
                control.withDescendants().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                    .filterNot { text -> text.text.split(' ').all { name.contains(it, ignoreCase = true) } }
                    .map { "Shows ${it.text}, which its name lacks: $name" }
            }.toList()

    private val SemanticsNode.touchSize: String
        get() = with(composeRule.density) { "${touchBoundsInRoot.width.toDp().value.roundToInt()} × ${touchBoundsInRoot.height.toDp().value.roundToInt()} dp" }

    /**
     * What is cut off at an edge can be scrolled into view. An event in the calendar is as large as its time allows, and has
     * the same choices in the list, or larger ones after zooming in.
     */
    private val SemanticsNode.isTooSmall: Boolean
        get() {
            val isCutOff = boundsInRoot.width < size.width - 1 || boundsInRoot.height < size.height - 1
            val isInCalendar = generateSequence(parent) { it.parent }
                .any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() == "Calendar" }
            val least = with(composeRule.density) { 48.dp.toPx() } - 1
            return !isCutOff && !isInCalendar && (touchBoundsInRoot.width < least || touchBoundsInRoot.height < least)
        }
}
