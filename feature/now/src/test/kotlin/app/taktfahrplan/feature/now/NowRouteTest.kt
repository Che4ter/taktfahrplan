package app.taktfahrplan.feature.now

import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class NowRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val planned = session("planned", "27T14:50", "27T15:30", fork, title = "Planned talk")
    private val soon = (1..7).map { session("soon$it", "27T14:0${it + 1}", "27T14:2$it", title = "Quick talk $it") }
    private val running = session("running", "27T14:00", "27T15:30", lounge, title = "Running workshop")
    private val sessions = soon + planned + running
    private val opened = mutableListOf<Any>()
    private val position = FakePositionRepository()

    private fun show(
        clock: FakeClock = clockAt("27T14:01"),
        plan: FakePlanRepository = FakePlanRepository(FakeScheduleRepository(sessions, rooms, clock)),
        schedule: FakeScheduleRepository = FakeScheduleRepository(sessions, rooms, clock),
        setContent: (content: @Composable () -> Unit) -> Unit = composeRule::setContent,
    ) {
        val viewModel = NowViewModel(
            schedule, plan, position, FakeSettingsRepository(), { walking }, clock, SavedStateHandle(), Dispatchers.Main,
        )
        setContent {
            TaktfahrplanTheme {
                NowRoute(
                    viewModel = viewModel,
                    onOpenSession = { opened += it },
                    onOpenSettings = { opened += "settings" },
                    onOpenSchedule = { opened += "schedule" },
                    onOpenPlan = { opened += "plan" },
                    onOpenShortlist = { opened += it },
                )
            }
        }
    }

    private fun planOnly(schedule: FakeScheduleRepository) =
        FakePlanRepository(schedule).also { runBlocking { it.setPick(planned.id, PickState.Going) } }

    private fun showPlanned(clock: FakeClock = clockAt("27T14:01")): FakePlanRepository {
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        val plan = planOnly(schedule)
        show(clock, plan, schedule)
        return plan
    }

    private fun list() = composeRule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(VerticalScrollAxisRange))

    private fun scrollTo(matcher: SemanticsMatcher) = composeRule.onNode(matcher).also { list().performScrollToNode(matcher) }

    @Test
    fun card_minutePasses_countsDownWithoutSpeaking() {
        val clock = clockAt("27T14:34")
        showPlanned(clock)
        chooseRoom("access")
        composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("Leave in 6 minutes"))

        clock.advanceBy(1.minutes)
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS)

        val card = composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("Leave in 5 minutes"))
        card.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        card.performClick()
        assertEquals(listOf<Any>(planned.id), opened)
    }

    private fun chooseRoom(name: String) {
        composeRule.onNodeWithContentDescription("Choose your room").performClick()
        composeRule.onNodeWithText(name).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun roomSheet_search_findsRoomsAndHalls() {
        showPlanned()
        composeRule.onNodeWithText("Where are you?").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Choose your room").performClick()

        composeRule.onNode(hasSetTextAction()).performTextInput("b7")
        composeRule.onNodeWithText("fork").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Lounge").assertDoesNotExist()
        composeRule.onNodeWithText("fork").performClick()

        composeRule.onNodeWithContentDescription("Choose your room").assert(hasText("fork · Hall B7"))
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun roomSheet_nothingFound_saysSo() {
        showPlanned()
        composeRule.onNodeWithContentDescription("Choose your room").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("cellar")
        composeRule.onNodeWithText("No room matches “cellar”.").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Clear search").performClick()
        composeRule.onNodeWithText("access").assertIsDisplayed()
    }

    @Test
    fun room_cannotBeStored_saysSo() {
        position.failing = true
        showPlanned()

        chooseRoom("access")

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText("Where are you?").assertIsDisplayed()
    }

    @Test
    fun star_thenUndo_leavesThePlanAsItWas() {
        val plan = showPlanned()
        scrollTo(hasContentDescription("Plan “Running workshop”")).performClick()
        assertEquals(PickState.Going, plan.pickOf("running"))

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        assertNull(plan.pickOf("running"))
        scrollTo(hasText("Running workshop")).performClick()
        assertEquals(listOf<Any>(running.id), opened)
    }

    @Test
    fun star_cannotBeStored_saysSo() {
        showPlanned().failing = true

        scrollTo(hasContentDescription("Plan “Running workshop”")).performClick()

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
    }

    private fun FakePlanRepository.pickOf(id: String) = runBlocking { plan.first().picks[SessionId(id)]?.state }

    @Test
    fun list_showsTheFirstFiveUntilAskedForMore() {
        showPlanned()
        scrollTo(hasText("2 more")).performClick()

        scrollTo(hasText("Quick talk 7")).assertIsDisplayed()
        composeRule.onNodeWithText("2 more").assertDoesNotExist()
    }

    @Test
    fun choices_restored_areKept() {
        val restoration = StateRestorationTester(composeRule)
        val clock = clockAt("27T14:01")
        show(clock, setContent = restoration::setContent)
        composeRule.onNodeWithText("1 h").performClick()
        scrollTo(hasText("2 more")).performClick()
        scrollTo(hasText("Quick talk 7"))
        val scrolled = list().fetchSemanticsNode().config[VerticalScrollAxisRange].value()

        restoration.emulateSavedInstanceStateRestore()

        assertEquals(scrolled, list().fetchSemanticsNode().config[VerticalScrollAxisRange].value())
        composeRule.onNodeWithText("Quick talk 7").assertIsDisplayed()
        scrollTo(hasText("1 h")).assertIsSelected()
    }

    @Test
    fun kinds_withoutResults_canBeReset() {
        showPlanned()
        composeRule.onNodeWithText("Tour").performScrollTo().performClick()

        composeRule.onNodeWithText("Show all kinds").performClick()

        composeRule.onNodeWithText("Quick talk 1").assertIsDisplayed()
    }

    @Test
    fun nothingPlanned_leadsToTheShortlist() {
        show()

        composeRule.onNodeWithText("Shortlist").performClick()

        assertEquals(listOf<Any>(CongressDay.Day1), opened)
    }

    @Test
    fun ownEntry_leadsToThePlan() {
        val clock = clockAt("27T14:01")
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        val plan = FakePlanRepository(schedule)
        runBlocking { plan.saveOwn(own("Lunch", "27T14:10", "27T15:00")) }
        show(clock, plan, schedule)

        composeRule.onNodeWithText("Lunch").assert(hasText("14:10 · Own entry")).performClick()

        assertEquals(listOf<Any>("plan"), opened)
    }

    @Test
    fun beforeTheCongress_leadsToTheSchedule() {
        show(clockAt("26T14:00"))

        composeRule.onNodeWithText("40C3 starts on Sunday, December 27.").assertIsDisplayed()
        composeRule.onNodeWithText("Schedule").performClick()

        assertEquals(listOf<Any>("schedule"), opened)
    }
}
