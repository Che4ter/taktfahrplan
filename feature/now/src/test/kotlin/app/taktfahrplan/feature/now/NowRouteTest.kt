package app.taktfahrplan.feature.now

import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
    private var position = FakePositionRepository()
    private val media = FakeMediaRepository()
    private var planColor = Color.Unspecified

    private fun show(
        clock: FakeClock = clockAt("27T14:01"),
        plan: FakePlanRepository = FakePlanRepository(FakeScheduleRepository(sessions, rooms, clock)),
        schedule: FakeScheduleRepository = FakeScheduleRepository(sessions, rooms, clock),
        dispatcher: CoroutineDispatcher = Dispatchers.Main,
        setContent: (content: @Composable () -> Unit) -> Unit = composeRule::setContent,
    ) {
        val viewModel = NowViewModel(
            schedule, plan, position, FakeSettingsRepository(), media, FakePlanNewsRepository(),
            WhatsNext(plan, schedule, position, clock, dispatcher) { walking }, clock, SavedStateHandle(), dispatcher,
        )
        setContent {
            TaktfahrplanTheme {
                planColor = TaktfahrplanTheme.colors.plan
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

    @Test
    fun runningSessionOfThePlan_offersItsStream() {
        val page = "https://streaming.media.ccc.de/40c3/fork"
        media.serve(Media(mapOf(fork.id to StreamRoom(page, isStreaming = true, onAir = null)), streamsLoaded = null, emptyMap()))
        runBlocking { media.refreshStreams() }
        showPlanned(clockAt("27T15:00"))

        // The card at the top already shows the session, so there is no second one for the stream.
        composeRule.onAllNodesWithText("Planned talk").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Watch stream, Planned talk").performClick()
        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(page, intent.dataString)
        assertEquals(emptyList<Any>(), opened)
    }

    private fun serveStreams(vararg streamed: Room) {
        val pages = streamed.associate { it.id to StreamRoom(pageOf(it), isStreaming = true, onAir = null) }
        media.serve(Media(pages, streamsLoaded = null, emptyMap()))
        runBlocking { media.refreshStreams() }
    }

    private fun pageOf(room: Room) = "https://streaming.media.ccc.de/40c3/${room.name}"

    private fun openedPage() = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.dataString

    @Test
    fun runningSession_notInThePlan_offersItsStream() {
        serveStreams(lounge)
        show()

        scrollTo(hasContentDescription("Watch stream, Running workshop")).performClick()

        assertEquals(pageOf(lounge), openedPage())
        assertEquals(emptyList<Any>(), opened)
    }

    /** Too little is left to walk there, but not to watch it. */
    @Test
    fun runningSession_notWorthTheWay_isAmongTheLiveStreams() {
        serveStreams(lounge)
        show(clockAt("27T15:20"))

        scrollTo(hasText("Live streams"))
        composeRule.onNodeWithText("Running now").assertDoesNotExist()
        scrollTo(hasContentDescription("Watch stream, Running workshop")).performClick()

        assertEquals(pageOf(lounge), openedPage())
    }

    /** It is too late to walk there, but the stream is about to begin. */
    @Test
    fun soonSession_tooFarAway_isAmongTheLiveStreams() {
        serveStreams(fork)
        show(clockAt("27T14:45"))
        chooseRoom("access")

        scrollTo(hasText("Live streams"))
        scrollTo(hasContentDescription("Watch stream, Planned talk")).performClick()

        assertEquals(pageOf(fork), openedPage())
    }

    /** Without a room the latest come first, so the workshop is the sixth. */
    @Test
    fun streamedSession_behindShowMore_isAmongTheLiveStreamsUntilThen() {
        serveStreams(lounge)
        val clock = clockAt("27T14:20")
        val busy = (1..5).map { session("busy$it", "27T14:1$it", "27T15:30", access, title = "Busy talk $it") }
        val schedule = FakeScheduleRepository(busy + running, rooms, clock)
        show(clock, FakePlanRepository(schedule), schedule)

        scrollTo(hasText("Live streams"))
        scrollTo(hasContentDescription("Watch stream, Running workshop")).assertExists()
        scrollTo(hasText("1 more")).performClick()

        scrollTo(hasContentDescription("Watch stream, Running workshop")).assertExists()
        composeRule.onNodeWithText("Live streams").assertDoesNotExist()
    }

    /** What is on in the plan is of another kind. */
    @Test
    fun filteredKind_notRunning_canBeResetBesideAStreamOfThePlan() {
        serveStreams(fork)
        val clock = clockAt("27T15:00")
        val lecture = session("lecture", "27T15:20", "27T16:00", access, "Next lecture", SessionKind.MainStage)
        val schedule = FakeScheduleRepository(listOf(planned, running, lecture), rooms, clock)
        show(clock, planOnly(schedule), schedule)

        scrollTo(hasText("Main stage")).performClick()

        scrollTo(hasText("Running now")).assertExists()
        scrollTo(hasText("Show all kinds")).assertExists()
    }

    @Test
    fun roomSheet_doubleTapOnAStream_opensItOnce() {
        serveStreams(fork)
        val pages = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                pages += uri
            }
        }
        show { content -> composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides browser, content = content) } }
        composeRule.onNodeWithContentDescription("Choose your room").performClick()

        val stream = composeRule.onNodeWithContentDescription("Watch stream, fork").performScrollTo()
        composeRule.mainClock.autoAdvance = false
        repeat(2) {
            stream.performClick()
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.mainClock.autoAdvance = true

        composeRule.waitForIdle()
        assertEquals(listOf(pageOf(fork)), pages)
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun roomSheet_noBrowser_saysSo() {
        serveStreams(fork)
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException("no browser")
        }
        show { content -> composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides noBrowser, content = content) } }
        composeRule.onNodeWithContentDescription("Choose your room").performClick()

        composeRule.onNodeWithContentDescription("Watch stream, fork").performScrollTo().performClick()

        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun filteredKind_hasOnlyStreams_isNotCalledEmpty() {
        serveStreams(lounge)
        show(clockAt("27T15:20"))
        scrollTo(hasText("Workshop")).performClick()

        scrollTo(hasText("Live streams")).assertExists()

        composeRule.onNodeWithText("Running now").assertDoesNotExist()
    }

    @Test
    fun sessionOfThePlan_aboutToStart_offersItsStreamTenMinutesBefore() {
        serveStreams(fork)
        val clock = clockAt("27T14:39")
        showPlanned(clock)
        composeRule.onNodeWithText("Planned talk").assertExists()
        composeRule.onNodeWithContentDescription("Watch stream, Planned talk").assertDoesNotExist()

        clock.advanceBy(1.minutes)
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS)
        composeRule.onNodeWithContentDescription("Watch stream, Planned talk").performClick()

        assertEquals(pageOf(fork), openedPage())
    }

    @Test
    fun soonSession_aboutToStart_offersItsStream() {
        serveStreams(fork)
        show(clockAt("27T14:45"))

        scrollTo(hasContentDescription("Watch stream, Planned talk")).performClick()

        assertEquals(pageOf(fork), openedPage())
    }

    @Test
    fun roomSheet_streamedRoom_opensTheStreamWithoutChoosingTheRoom() {
        serveStreams(fork)
        showPlanned()
        composeRule.onNodeWithContentDescription("Choose your room").performClick()

        composeRule.onNodeWithContentDescription("Watch stream, Lounge").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Watch stream, fork").performScrollTo().performClick()

        assertEquals(pageOf(fork), openedPage())
        assertNull(runBlocking { position.position.first() })
    }

    @Test
    fun room_onlyFollowsFromThePlan_isMarkedUntilTheVisitorChoosesOne() {
        val clock = clockAt("27T14:10")
        val begun = running.copy(roomId = fork.id)
        val schedule = FakeScheduleRepository(listOf(begun, planned), rooms, clock)
        val plan = planOnly(schedule).also { runBlocking { it.setPick(begun.id, PickState.Going) } }
        position = FakePositionRepository(clock)
        show(clock, plan, schedule)
        scrollTo(hasText("Probably at"))
        composeRule.onNodeWithText("Probably already there", substring = true).assertExists()

        chooseRoom("fork")

        scrollTo(hasText("You are at"))
        composeRule.onNodeWithText("You are already there", substring = true).assertExists()
    }

    @Test
    fun card_newRoomInKnownHall_saysThatTheTimeIsAnEstimate() {
        val clock = clockAt("27T14:34")
        val inDome = planned.copy(roomId = dome.id)
        val schedule = FakeScheduleRepository(listOf(inDome), rooms + (dome.id to dome), clock)
        show(clock, planOnly(schedule), schedule)
        chooseRoom("access")

        composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("Leave in about 4 minutes"))
        composeRule.onNodeWithText("about 12\u00A0min walk").assertExists()
    }

    @Test
    fun room_withoutPoint_hasUnknownWalksOnlyWithoutHall() {
        val clock = clockAt("27T14:34")
        show(clock, schedule = FakeScheduleRepository(sessions, rooms + (dome.id to dome), clock))

        composeRule.onNodeWithContentDescription("Choose your room").performClick()
        val inList = hasText("Walking times unknown")
        composeRule.onNodeWithText("Dome").performScrollTo().assert(!inList).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Walking times unknown", substring = true).assertDoesNotExist()
        chooseRoom("Art Stage")
        composeRule.onNodeWithText("Walking times unknown", substring = true).assertExists()
    }

    /** A new state takes a moment. Until then nothing is there, instead of a time that has passed. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun content_visibleAgain_neverShowsAnOldMinute() {
        val clock = clockAt("27T14:34")
        val background = StandardTestDispatcher()
        val screen = TestLifecycleOwner()
        var tabIsOpen by mutableStateOf(true)
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        show(clock, planOnly(schedule), schedule, background) { content ->
            composeRule.setContent {
                if (tabIsOpen) CompositionLocalProvider(LocalLifecycleOwner provides screen, content)
            }
        }
        screen.currentState = Lifecycle.State.RESUMED
        val settle = {
            composeRule.waitForIdle()
            background.scheduler.runCurrent()
            composeRule.waitForIdle()
        }
        settle()
        assertTrue(showsCard())
        composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("Starts in 16 minutes"))

        // Only for a look at something else.
        screen.currentState = Lifecycle.State.CREATED
        composeRule.waitForIdle()
        assertFalse(showsCard())
        screen.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertTrue(showsCard())

        listOf(10.minutes to "6 minutes", (-7).minutes to "13 minutes").forEach { (slept, left) ->
            screen.currentState = Lifecycle.State.CREATED
            composeRule.waitForIdle()
            clock.advanceBy(slept)
            clock.onAppVisible()
            screen.currentState = Lifecycle.State.RESUMED
            composeRule.waitForIdle()
            assertFalse(showsCard())

            settle()
            assertTrue(showsCard())
            composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("Starts in $left"))
        }

        // Another tab leaves nothing of the screen but its last state.
        tabIsOpen = false
        composeRule.waitForIdle()
        clock.advanceBy(3.minutes)
        tabIsOpen = true
        composeRule.waitForIdle()
        assertFalse(showsCard())
    }

    /** Whether the card is painted, whatever the semantics say. */
    private fun showsCard(): Boolean {
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        return (0 until image.height step 8).any { y -> (0 until image.width step 8).any { x -> image[x, y] == planColor } }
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

        composeRule.onNodeWithContentDescription("Choose your room").assert(hasText("fork · B7"))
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
    fun swipe_bothWays_plansWithoutMovingTheRow() {
        val plan = showPlanned()
        val row = scrollTo(hasText("Running workshop"))

        row.performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(PickState.Maybe, plan.pickOf("running"))
        composeRule.onNodeWithText("Undo").performClick()
        assertNull(plan.pickOf("running"))

        scrollTo(hasText("Running workshop")).performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(PickState.Going, plan.pickOf("running"))
        assertEquals(emptyList<Any>(), opened)
    }

    @Test
    fun longPress_no_canBeUndone() {
        showPlanned()
        scrollTo(hasText("Running workshop")).performTouchInput { longClick() }
        composeRule.onNodeWithText("No").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Running workshop").assertDoesNotExist()

        composeRule.onNodeWithText("Undo").performClick()

        scrollTo(hasText("Running workshop")).assertExists()
    }

    @Test
    fun places_areSpokenWithAComma() {
        showPlanned()
        chooseRoom("access")

        composeRule.onNodeWithContentDescription("Choose your room").assert(hasContentDescription("access, A4"))
        composeRule.onNodeWithText("Planned talk").assert(hasContentDescription("14:50, fork, B7"))
    }

    @Test
    fun star_cannotBeStored_saysSo() {
        showPlanned().failing = true

        scrollTo(hasContentDescription("Plan “Running workshop”")).performClick()

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
    }

    private fun FakePlanRepository.pickOf(id: String): PickState? {
        composeRule.waitForIdle()
        return runBlocking { plan.first().picks[SessionId(id)]?.state }
    }

    @Test
    fun list_showsTheFirstFiveUntilAskedForMore() {
        showPlanned()
        scrollTo(hasText("2 more")).performClick()

        scrollTo(hasText("Quick talk 7")).assertIsDisplayed()
        composeRule.onNodeWithText("2 more").assertDoesNotExist()
    }

    @Test
    fun startingSoon_maybe_isAmongTheFirstButInOrderOfTime() {
        val clock = clockAt("27T14:01")
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        val plan = planOnly(schedule).also { runBlocking { it.setPick(soon.last().id, PickState.Maybe) } }
        show(clock, plan, schedule)

        scrollTo(hasText("2 more"))
        val shown = composeRule.onAllNodes(hasText("Quick talk", substring = true)).fetchSemanticsNodes()
            .sortedBy { it.positionInRoot.y }
            .flatMap { it.config[SemanticsProperties.Text] }
            .map { it.text }
            .filter { it.startsWith("Quick talk") }
        assertEquals("Quick talk 7", shown.last())
        assertEquals(shown.sorted(), shown)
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

        composeRule.onNodeWithText("Plan").performClick()

        assertEquals(listOf<Any>(CongressDay.Day1), opened)
    }

    @Test
    fun onlyMaybes_areNamedAndLeadToThePlan() {
        val clock = clockAt("27T14:01")
        val schedule = FakeScheduleRepository(sessions, rooms, clock)
        val plan = FakePlanRepository(schedule)
        runBlocking { listOf(planned, soon[0]).forEach { plan.setPick(it.id, PickState.Maybe) } }
        show(clock, plan, schedule)

        composeRule.onNodeWithText("Nothing else firm planned, 2 × Maybe").assertIsDisplayed()
        composeRule.onNodeWithText("The next one is “Quick talk 1” at 14:02.").assertIsDisplayed()
        composeRule.onNodeWithText("My day").performClick()

        assertEquals(listOf<Any>("plan"), opened)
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

private class TestLifecycleOwner : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
    var currentState by lifecycle::currentState
}
