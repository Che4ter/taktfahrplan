package app.taktfahrplan.feature.schedule.calendar

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.startShareProvider
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.feature.schedule.ScheduleToolbar
import app.taktfahrplan.feature.schedule.ScheduleUiState
import app.taktfahrplan.feature.schedule.ScopeCounter
import app.taktfahrplan.feature.schedule.at
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PANE = "pane"

/** A block with its semantics and texts takes this many when it is composed for the first time. */
private const val SCOPES_PER_BLOCK = 10

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class CalendarPaneTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val hallB1 = CalendarGroup.InHall(Hall.B1)
    private val opened = mutableListOf<SessionId>()
    private val turnedDown = mutableListOf<SessionId>()
    private val shownAgain = mutableListOf<SessionId>()
    private var timesKnown = 0
    private val picked = mutableListOf<PickState?>()
    private val haptics = mutableListOf<HapticFeedbackType>()

    private fun show(state: CalendarZoomState, input: ScheduleInput = ScheduleInput()) = show(state, mutableStateOf(congressContent(input)))

    private fun show(state: CalendarZoomState, content: MutableState<ScheduleUiState.Content>) = show(mutableStateOf(state), content)

    private lateinit var scope: CoroutineScope
    private lateinit var inputMode: InputModeManager

    /** Only then blocks take the focus. */
    private fun useKeyboard() = composeRule.runOnIdle { assertTrue(inputMode.requestInputMode(InputMode.Keyboard)) }

    private fun show(state: State<CalendarZoomState>, content: MutableState<ScheduleUiState.Content>) {
        composeRule.setContent {
            scope = rememberCoroutineScope()
            inputMode = LocalInputModeManager.current
            val feedback = object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    haptics += hapticFeedbackType
                }
            }
            TaktfahrplanTheme {
                CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                    Box {
                        CalendarPane(
                            state = content.value,
                            day = checkNotNull(content.value.calendar),
                            zoomState = state.value,
                            onOpenSession = { opened += it },
                            onSetPick = { _, pick -> picked += pick },
                            onSetTurnedDown = { id, isDown -> if (isDown) turnedDown += id else shownAgain += id },
                            onGestureKnown = { timesKnown++ },
                            onToggleHall = { content.value = congressContent(ScheduleInput(unfolded = setOf(it))) },
                            onResetFilter = {},
                            onSelectDay = {},
                            onFilter = { true },
                            modifier = Modifier.fillMaxSize().testTag(PANE),
                        )
                        ScheduleToolbar(
                            isCalendar = true,
                            zoom = state.value,
                            showsNow = true,
                            scrollBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom),
                            onShowNow = {},
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) = composeRule.onNodeWithTag(PANE).performTouchInput(block)

    /** The strip with the whole day is above the calendar. */
    private fun stripHeight() = composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode().size.height

    /** A main stage session with its room in view that is long enough to be tapped. */
    private fun CalendarZoomState.someBlock(): SessionItem = checkNotNull(day).items.filterIsInstance<SessionItem>().first {
        val bounds = boundsOf(it).translate(-scrollX, -scrollY)
        bounds.left >= 0 && bounds.right < 900 && bounds.top > 100 && bounds.bottom < 1500 && it.until - it.from >= 40
    }

    private fun blockOf(item: SessionItem) = composeRule.onNode(hasContentDescription(item.row.title, substring = true))

    /** A place in view without a session, in the coordinates of the calendar. */
    private fun CalendarZoomState.freeSpot(): Offset {
        val blocks = checkNotNull(day).items.map { boundsOf(it).translate(-scrollX, -scrollY).inflate(20f) }
        val spots = (100..700 step 20).flatMap { x -> (150..1300 step 20).map { y -> Offset(x.toFloat(), y.toFloat()) } }
        val rail = scrollX - columnAt(0f) * scale.columnWidth
        return spots.first { spot -> blocks.none { spot in it } } + Offset(rail, headerHeight)
    }

    private fun calendar() = composeRule.onNodeWithContentDescription("Calendar")

    private fun viewOf(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    @Test
    fun screenReader_goesThroughTheDay_andNotRoomByRoom() {
        val state = CalendarZoomState()
        show(state)

        val blocks = checkNotNull(state.day).items.filterIsInstance<SessionItem>().associateBy { it.row.title }
        val read = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.TraversalIndex) and hasClickAction())
            .fetchSemanticsNodes()
            .sortedBy { it.config[SemanticsProperties.TraversalIndex] }
            .mapNotNull { node -> blocks.values.find { node.config[SemanticsProperties.ContentDescription].single().startsWith(it.row.title + ",") } }

        assertTrue(read.map { it.column }.distinct().size > 1)
        assertEquals(read.sortedWith(compareBy({ it.from }, { it.column })).map { it.key }, read.map { it.key })
    }

    @Test
    fun zoomButton_tapped_saysWhatIsInView() {
        val state = CalendarZoomState()
        show(state)
        val before = viewOf(calendar())
        assertTrue(before, before.endsWith("titles"))

        composeRule.onNodeWithContentDescription("Zoom out").performClick()
        composeRule.waitForIdle()

        val after = viewOf(composeRule.onNodeWithContentDescription("Zoom out"))
        assertTrue(after, after.endsWith("short titles"))
        assertEquals(after, viewOf(calendar()))
    }

    @Test
    fun zoomRunning_saysNothingUntilItRests() {
        val state = CalendarZoomState()
        show(state)
        val zoomOut = composeRule.onNodeWithContentDescription("Zoom out")
        val before = viewOf(zoomOut).substringBefore(", ")
        composeRule.mainClock.autoAdvance = false
        zoomOut.performClick()
        composeRule.mainClock.advanceTimeBy(100)

        assertEquals(CalendarZoomState.Motion.Zoom, state.motion)
        assertEquals(before, viewOf(zoomOut).substringBefore(", "))
    }

    @Test
    fun roomActions_moveTheCalendarSideways() {
        val state = CalendarZoomState()
        show(state)
        fun action(name: String) = calendar().fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == name }.action()

        composeRule.runOnIdle { action("Rooms to the right") }
        composeRule.waitForIdle()
        val moved = state.leftColumn()
        assertTrue("$moved", moved >= 1f)
        composeRule.runOnIdle { action("Rooms to the left") }
        composeRule.waitForIdle()

        assertEquals(0f, state.leftColumn(), 0.01f)
    }

    @Test
    fun keyboard_focusedBlock_comesIntoView() {
        val state = CalendarZoomState()
        show(state)
        val pane = composeRule.onNodeWithTag(PANE).fetchSemanticsNode().size
        val below = checkNotNull(state.day).items.filterIsInstance<SessionItem>().first {
            val bounds = state.boundsOf(it).translate(-state.scrollX, -state.scrollY)
            val low = pane.height - stripHeight() - state.headerHeight
            bounds.left >= 0 && bounds.right < 900 && bounds.top in low..low * 1.4f
        }
        useKeyboard()
        val before = state.scrollY

        blockOf(below).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        blockOf(below).assertIsFocused()
        assertTrue(state.scrollY > before)
    }

    /** Two panes beside each other give the focus to the first that takes it, also without a keyboard. */
    @Test
    fun focusFrame_isThereOnlyWithAKeyboard() {
        show(CalendarZoomState())
        val parts = listOf("Time of day", "Calendar")
        fun leftEdge(name: String): List<Color> =
            composeRule.onNodeWithContentDescription(name).captureToImage().toPixelMap().let { image -> List(image.height) { image[0, it] } }
        fun focus(name: String) {
            composeRule.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        }
        val without = parts.associateWith(::leftEdge)

        parts.forEach { name ->
            focus(name)
            assertEquals(name, without[name], leftEdge(name))
        }
        useKeyboard()
        parts.forEach { name ->
            focus(name)
            assertNotEquals(name, without[name], leftEdge(name))
        }
    }

    @Test
    fun keyboard_pagesAndZoom_moveTheCalendar() {
        val state = CalendarZoomState()
        show(state)
        calendar().performSemanticsAction(SemanticsActions.RequestFocus)
        val before = state.scrollY

        calendar().performKeyInput { pressKey(Key.PageDown) }
        composeRule.waitForIdle()
        val below = state.scrollY
        assertTrue(below > before)
        calendar().performKeyInput { pressKey(Key.PageUp) }
        composeRule.waitForIdle()
        assertTrue(state.scrollY < below)

        calendar().performKeyInput { pressKey(Key.Minus) }
        composeRule.waitForIdle()
        assertEquals(ZoomLevel.ShortTitles, state.level)
        calendar().performKeyInput { pressKey(Key.Plus) }
        composeRule.waitForIdle()
        assertEquals(ZoomLevel.Titles, state.level)
    }

    @Test
    fun keyboard_onTheStrip_movesByAnHour() {
        val state = CalendarZoomState()
        show(state)
        val strip = composeRule.onNodeWithContentDescription("Time of day")
        strip.performSemanticsAction(SemanticsActions.RequestFocus)
        val before = state.minutesInView.start

        strip.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertEquals(before + 60, state.minutesInView.start, 1f)
        strip.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertEquals(before, state.minutesInView.start, 1f)
    }

    @Test
    fun block_overAndNew_saysSo() {
        val content = congressContent(now = "28T14:05")
        val day = checkNotNull(content.calendar)
        val some = day.items.filterIsInstance<SessionItem>().filter { it.overlay == null }.take(1).single()
        val item = some.copy(row = some.row.copy(isNew = true, change = null), isPast = true)
        val state = CalendarZoomState()
        show(state, mutableStateOf(content.copy(calendar = day.copy(items = listOf(item)))))
        composeRule.runOnIdle { state.startAt(item.from) }

        blockOf(item).assertContentDescriptionContains("${item.row.title}, Over, New", substring = true)
    }

    private fun CalendarZoomState.leftColumn() = scrollX / scale.columnWidth

    @Test
    fun tap_atTitles_opensTheSessionAtOnce() {
        val state = CalendarZoomState()
        show(state)
        val block = state.someBlock()
        composeRule.mainClock.autoAdvance = false

        blockOf(block).performClick()

        assertEquals(listOf(block.row.id), opened)
    }

    @Test
    fun tap_whileAColumnSettles_opensTheSession() {
        val state = CalendarZoomState()
        show(state)
        composeRule.mainClock.autoAdvance = false
        touch {
            down(Offset(800f, 1000f))
            repeat(50) { moveBy(Offset(-6f, 0f), delayMillis = 8) }
            advanceEventTime(200)
            move(0)
            up()
        }
        composeRule.mainClock.advanceTimeBy(200)
        assertEquals(CalendarZoomState.Motion.Scroll, state.motion)
        val block = state.someBlock()

        blockOf(block).performClick()
        composeRule.mainClock.autoAdvance = true

        composeRule.runOnIdle {
            assertEquals(listOf(block.row.id), opened)
            assertEquals(state.leftColumn().roundToInt().toFloat(), state.leftColumn(), 0.01f)
        }
    }

    /** Such a flick runs out at the column by itself, without a spring. */
    @Test
    fun flick_sideways_countsAsArrivedForItsLastBit() {
        val state = CalendarZoomState()
        show(state)
        composeRule.mainClock.autoAdvance = false
        touch { swipe(Offset(800f, 1000f), Offset(400f, 1000f), durationMillis = 120) }
        val frames = mutableListOf<Pair<Float, Boolean>>()
        while (state.motion == CalendarZoomState.Motion.Scroll) {
            frames += state.leftColumn() to state.isArriving
            composeRule.mainClock.advanceTimeByFrame()
        }

        val end = state.leftColumn()
        val (last, before) = frames.partition { (column, _) -> abs(column - end) < 0.095f }
        assertTrue("$frames", last.size > 3 && last.all { it.second })
        assertTrue("$frames", before.filter { (column, _) -> abs(column - end) > 0.105f }.none { it.second })
    }

    @Test
    fun tap_onASessionRightAfterOneBesideIt_atTitles_opensTheSession() = tapBesideThenOnASession(ZoomLevel.Titles)

    @Test
    fun tap_onASessionRightAfterOneBesideIt_atDetails_opensTheSession() = tapBesideThenOnASession(ZoomLevel.Details)

    private fun tapBesideThenOnASession(level: ZoomLevel) {
        val state = CalendarZoomState(zoom = level.zoom)
        show(state)
        val inView = checkNotNull(state.day).items.associateWith { state.boundsOf(it).translate(-state.scrollX, -state.scrollY) }
        val (block, bounds) = inView.entries.first { (item, bounds) ->
            val below = Offset(bounds.center.x, bounds.bottom + 25f)
            item is SessionItem && bounds.left > 0 && below.x < 800 && bounds.bottom > 200 && below.y < 1200 && bounds.height > 130 &&
                inView.values.none { below in it.inflate(10f) }
        }
        val rail = state.scrollX - state.columnAt(0f) * state.scale.columnWidth
        val edge = Offset(bounds.center.x + rail, bounds.bottom + state.headerHeight + stripHeight())

        touch {
            click(edge + Offset(0f, 25f))
            advanceEventTime(100)
            click(edge - Offset(0f, 30f))
        }

        composeRule.runOnIdle {
            assertEquals(listOf((block as SessionItem).row.id), opened)
            assertEquals(level, state.level)
        }
    }

    @Test
    fun tap_inTheOverview_zoomsInAtThatPoint() {
        val state = CalendarZoomState(zoom = 0f)
        show(state)
        val focus = Offset(700f, 900f)
        val y = focus.y - stripHeight()
        val minute = state.minuteAt(y)

        touch { click(focus) }

        composeRule.runOnIdle {
            assertEquals(1f, state.zoom, 0.01f)
            assertEquals(minute, state.minuteAt(y), 2f)
            assertTrue(opened.isEmpty())
        }
    }

    @Test
    fun doubleTap_onASession_opensItAndDoesNotZoom() {
        val state = CalendarZoomState()
        show(state)
        val block = state.someBlock()

        blockOf(block).performTouchInput { doubleClick() }

        composeRule.runOnIdle {
            assertEquals(ZoomLevel.Titles, state.level)
            assertEquals(block.row.id, opened.first())
        }
    }

    @Test
    fun doubleTap_betweenSessions_zoomsIn() {
        val state = CalendarZoomState()
        show(state)
        val free = state.freeSpot() + Offset(0f, stripHeight().toFloat())

        touch { doubleClick(free) }

        composeRule.runOnIdle {
            assertEquals(ZoomLevel.Details, state.level)
            assertTrue(opened.isEmpty())
        }
    }

    @Test
    fun longPress_session_opensTheMenuWithAHaptic() {
        val state = CalendarZoomState()
        show(state)

        blockOf(state.someBlock()).performTouchInput { longClick() }
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        assertEquals(1, timesKnown)
        assertTrue(picked.isEmpty())

        composeRule.onNodeWithText("Maybe").performClick()
        assertEquals(listOf<PickState?>(PickState.Maybe), picked)
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun longPressMenu_no_turnsTheSessionDown() {
        val state = CalendarZoomState()
        show(state)
        val block = state.someBlock()

        blockOf(block).performTouchInput { longClick() }
        composeRule.onNodeWithText("No").performClick()

        assertEquals(listOf(block.row.id), turnedDown)
    }

    @Test
    fun longPressMenu_turnedDownSession_offersToShowItAgain() {
        val state = CalendarZoomState()
        val dismissed = Plan(emptyMap(), emptyList(), congressSessions().map { it.repeatKey }.toSet())
        show(state, mutableStateOf(congressContent(ScheduleInput(filter = ScheduleFilter(showDismissed = true)), dismissed)))
        val block = state.someBlock()

        blockOf(block).assertContentDescriptionContains("Dismissed", substring = true).performTouchInput { longClick() }
        composeRule.onNodeWithText("Show again").performClick()

        assertEquals(listOf(block.row.id), shownAgain)
    }

    @Before
    fun startProvider() = RuntimeEnvironment.getApplication().startShareProvider()

    /** The title of the session that the share sheet is open for. */
    private fun sharedTitle(): String? {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        composeRule.waitForIdle()
        composeRule.waitUntil(10_000) { app.peekNextStartedActivity() != null }
        return app.nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TITLE)
    }

    @Test
    fun longPressMenu_share_opensTheShareSheet() {
        val state = CalendarZoomState()
        show(state)
        val block = state.someBlock()

        blockOf(block).performTouchInput { longClick() }
        composeRule.onNodeWithText("Share").performClick()

        assertEquals(block.row.title, sharedTitle())
        assertTrue(picked.isEmpty())
    }

    @OptIn(ExperimentalTestApi::class) // reason: the only way to run a custom action
    @Test
    fun screenReader_session_canBeShared() {
        val state = CalendarZoomState()
        show(state)
        val block = state.someBlock()

        blockOf(block).performCustomAccessibilityActionWithLabel("Share")

        assertEquals(block.row.title, sharedTitle())
    }

    @Test
    fun menu_sessionGoneForAWhile_doesNotOpenByItself() {
        val state = CalendarZoomState()
        val full = congressContent()
        val content = mutableStateOf(full)
        show(state, content)
        val block = state.someBlock()
        blockOf(block).performTouchInput { longClick() }
        composeRule.onNodeWithText("Maybe").assertIsDisplayed()

        val otherKinds = SessionKind.entries.toSet() - block.row.kind
        composeRule.runOnIdle { content.value = congressContent(ScheduleInput(filter = ScheduleFilter(kinds = otherKinds))) }
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
        composeRule.runOnIdle { content.value = full }

        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
    }

    @Test
    fun longHold_whileDraggingOrPinching_opensNoMenu() {
        val state = CalendarZoomState()
        show(state)
        val focus = blockOf(state.someBlock()).fetchSemanticsNode().boundsInRoot.center

        touch {
            down(focus)
            moveBy(Offset(0f, -100f))
            repeat(8) { moveBy(Offset(0f, 1f), delayMillis = 100) }
            up()
        }
        touch {
            down(0, focus)
            down(1, focus + Offset(0f, 200f))
            updatePointerBy(1, Offset(0f, 100f))
            repeat(8) {
                updatePointerBy(1, Offset(0f, 1f))
                move(delayMillis = 100)
            }
            up(1)
            up(0)
        }

        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
        assertEquals(0, timesKnown)
        assertTrue(opened.isEmpty())

        blockOf(state.someBlock()).performTouchInput { longClick() }
        composeRule.onNodeWithText("Maybe").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class) // reason: the only way to run a custom action
    @Test
    fun screenReader_session_offersThePicks() {
        val state = CalendarZoomState()
        show(state)

        blockOf(state.someBlock()).performCustomAccessibilityActionWithLabel("Maybe")

        assertEquals(listOf<PickState?>(PickState.Maybe), picked)
    }

    @Test
    fun screenReader_session_hearsThePlaceWithAComma() {
        val state = CalendarZoomState()
        show(state)
        val room = checkNotNull(state.someBlock().row.room)

        blockOf(state.someBlock()).assertContentDescriptionContains("${room.name}, ${room.hall}", substring = true)
    }

    @Test
    fun fling_sideways_endsAtAWholeColumn() {
        val state = CalendarZoomState()
        show(state, ScheduleInput(unfolded = setOf(hallB1)))

        touch { swipe(Offset(900f, 700f), Offset(400f, 690f), durationMillis = 100) }

        composeRule.runOnIdle {
            val left = state.leftColumn()
            assertTrue("went to $left", left >= 2f)
            assertEquals(left.roundToInt().toFloat(), left, 0.01f)
        }
    }

    @Test
    fun drag_sidewaysAndSlow_snapsToTheClosestColumn() {
        val state = CalendarZoomState()
        show(state, ScheduleInput(unfolded = setOf(hallB1)))
        val width = state.scale.columnWidth

        touch {
            down(Offset(900f, 700f))
            repeat(10) { moveBy(Offset(-width * 0.14f, 0f), delayMillis = 30) }
            repeat(5) { moveBy(Offset.Zero, delayMillis = 60) }
            up()
        }

        composeRule.runOnIdle { assertEquals(1f, state.leftColumn(), 0.01f) }
    }

    @Test
    fun fling_upwards_doesNotDriftSideways() {
        val state = CalendarZoomState()
        show(state, ScheduleInput(unfolded = setOf(hallB1)))
        val top = state.scrollY

        touch { swipe(Offset(600f, 1200f), Offset(480f, 700f), durationMillis = 100) }

        composeRule.runOnIdle {
            assertEquals(0f, state.scrollX, 0f)
            assertTrue(state.scrollY > top + 500f)
        }
    }

    @Test
    fun drag_takenOverByTheSystem_doesNotFling() {
        val state = CalendarZoomState()
        show(state, ScheduleInput(unfolded = setOf(hallB1)))
        val top = state.scrollY

        touch {
            down(Offset(600f, 1200f))
            repeat(5) { moveBy(Offset(0f, -60f)) }
            cancel()
        }
        composeRule.runOnIdle { assertTrue("moved by ${state.scrollY - top}", state.scrollY - top in 1f..300f) }

        touch {
            down(Offset(1000f, 700f))
            repeat(5) { moveBy(Offset(-state.scale.columnWidth * 0.26f, 0f)) }
            cancel()
        }
        composeRule.runOnIdle { assertEquals(1f, state.leftColumn(), 0.01f) }
    }

    @Test
    fun touch_duringAFling_onlyStopsIt() {
        val state = CalendarZoomState()
        show(state)
        composeRule.mainClock.autoAdvance = false
        touch { swipe(Offset(600f, 1200f), Offset(600f, 700f), durationMillis = 60) }
        composeRule.mainClock.advanceTimeBy(100)

        touch { click(Offset(600f, 900f)) }
        val stopped = state.scrollY
        composeRule.mainClock.advanceTimeBy(1_000)

        assertEquals(stopped, state.scrollY, 1f)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun pinch_atTitles_zoomsAroundTheFingers() {
        val state = CalendarZoomState()
        show(state, ScheduleInput(unfolded = setOf(hallB1)))
        val center = Offset(600f, 900f)
        val y = center.y - stripHeight()
        val minute = state.minuteAt(y)

        touch { pinch(center - Offset(0f, 100f), center - Offset(0f, 300f), center + Offset(0f, 100f), center + Offset(0f, 300f), 400) }

        composeRule.runOnIdle {
            assertTrue(state.zoom > 1.8f)
            assertEquals(minute, state.minuteAt(y), 2f)
        }
    }

    /** Two fingers above each other that move from 400 to [to] pixels around the middle. */
    private fun pinchTogether(to: Float, millis: Long) = touch {
        val center = Offset(600f, 900f)
        pinch(center - Offset(0f, 400f), center - Offset(0f, to), center + Offset(0f, 400f), center + Offset(0f, to), millis)
    }

    @Test
    fun pinch_togetherToHalf_goesOneLevelOut() {
        val state = mutableStateOf(CalendarZoomState())
        show(state, mutableStateOf(congressContent()))
        for (millis in listOf(80L, 400L)) {
            composeRule.runOnIdle { state.value = CalendarZoomState() }

            pinchTogether(to = 200f, millis)
            composeRule.runOnIdle { assertEquals("in $millis ms", ZoomLevel.ShortTitles, state.value.level) }

            pinchTogether(to = 280f, millis)
            composeRule.runOnIdle { assertEquals("in $millis ms", 0f, state.value.zoom, 0.001f) }
        }
    }

    @Test
    fun pinch_togetherAllTheWay_goesToTheOverview() {
        val state = CalendarZoomState()
        show(state)

        pinchTogether(to = 100f, millis = 80)

        composeRule.runOnIdle { assertEquals(0f, state.zoom, 0.001f) }
    }

    @Test
    fun pinch_togetherABit_staysThere() {
        val state = CalendarZoomState()
        show(state)

        pinchTogether(to = 300f, millis = 80)

        composeRule.runOnIdle { assertTrue("${state.zoom}", state.zoom in 0.75f..0.9f) }
    }

    @Test
    fun zoomButtons_atTheEnds_areDisabled() {
        val state = CalendarZoomState()
        show(state)

        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.runOnIdle { assertEquals(2f, state.zoom, 0.01f) }
        composeRule.onNodeWithContentDescription("Zoom in").assertIsNotEnabled()

        repeat(3) { composeRule.onNodeWithContentDescription("Zoom out").performClick() }
        composeRule.runOnIdle { assertEquals(0f, state.zoom, 0.01f) }
        composeRule.onNodeWithContentDescription("Zoom out").assertIsNotEnabled()
    }

    @Test
    fun hallHeader_tapAtDetails_unfoldsInPlaceAndKeepsTheZoom() {
        val state = CalendarZoomState(zoom = 2f)
        show(state)
        val top = state.scrollY
        val folded = checkNotNull(state.day).layout.groups.first { it.group == hallB1 }
        composeRule.runOnIdle { state.scrollBy(Offset(folded.firstColumn * state.scale.columnWidth, 0f)) }

        composeRule.onNode(hasContentDescription("Hall B1", substring = true) and hasClickLabel("Show all rooms")).performClick()

        composeRule.onNode(hasClickLabel("Fold the rooms")).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(2f, state.zoom, 0f)
            assertEquals(top, state.scrollY, 1f)
            assertEquals(folded.firstColumn.toFloat(), state.leftColumn(), 0.01f)
        }
    }

    @Test
    fun hour_tap_listsItsSessions() {
        val state = CalendarZoomState()
        show(state)
        val hour = checkNotNull(state.day).items.filterIsInstance<HourItem>()
            .first { it.group == hallB1 && it.from >= state.minutesInView.start && it.starting.size > 1 }
        composeRule.runOnIdle { state.scrollBy(Offset(state.boundsOf(hour).left - state.scrollX, 0f)) }

        composeRule.onNodeWithContentDescription("${formatTime(hour.start)}, Hall B1", substring = true).performClick()

        composeRule.onNodeWithText(hour.starting.first().title).assertIsDisplayed()
    }

    @Test
    fun hour_withOneEvent_opensIt() {
        val state = CalendarZoomState()
        show(state)
        val hour = checkNotNull(state.day).items.filterIsInstance<HourItem>()
            .first { it.starting.size == 1 && it.pickLanes == 0 && it.from > MINUTES_PER_HOUR * 6 }
        composeRule.runOnIdle {
            state.startAt(hour.from - 30)
            state.scrollBy(Offset(state.boundsOf(hour).left - state.scrollX, 0f))
        }

        val spoken = hasContentDescription("1 event starts, ${hour.starting.single().title}", substring = true)
        composeRule.onNode(hasClickLabel("Show details") and spoken).performClick()

        assertEquals(listOf(hour.starting.single().id), opened)
    }

    @Test
    fun strip_drag_scrubsThroughTheDay() {
        val state = CalendarZoomState()
        show(state)
        val before = state.minutesInView.start

        composeRule.onNodeWithContentDescription("Time of day").performTouchInput {
            val day = checkNotNull(state.day)
            val x = (state.minutesInView.run { (start + endInclusive) / 2 } - day.first) / day.minutes * width
            swipe(Offset(x, centerY), Offset(x + width / 6f, centerY), durationMillis = 200)
        }

        composeRule.runOnIdle {
            assertEquals(before + checkNotNull(state.day).minutes / 6f, state.minutesInView.start, 5f)
            assertTrue(HapticFeedbackType.SegmentFrequentTick in haptics)
        }
    }

    @Test
    fun strip_tapInTheOverview_showsTitlesAtThatTime() {
        val state = CalendarZoomState(zoom = 0f)
        show(state)

        composeRule.onNodeWithContentDescription("Time of day").performTouchInput { click(center) }

        composeRule.runOnIdle {
            val day = checkNotNull(state.day)
            assertEquals(1f, state.zoom, 0.01f)
            assertEquals((day.first + day.last) / 2f, state.minutesInView.run { (start + endInclusive) / 2 }, 5f)
        }
    }

    @Test
    fun panAndZoom_wholeCongressDay_composeOnlyWhatComesIntoView() {
        val state = CalendarZoomState()
        val unfolded = Hall.entries.map { CalendarGroup.InHall(it) }.toSet() + CalendarGroup.NoRoom
        show(state, ScheduleInput(unfolded = unfolded))
        val all = checkNotNull(state.day)
        assertTrue("${all.layout.columns} columns, ${all.items.size} sessions", all.layout.columns > 60 && all.items.size > 200)
        val blocks = composedBlocks()
        assertTrue("$blocks blocks", blocks in 1..60)

        val counter = ScopeCounter()
        composeRule.runOnIdle { counter.start() }
        repeat(20) { composeRule.runOnIdle { state.scrollBy(Offset(0f, if (it % 2 == 0) 2f else -2f)) } }
        assertEquals("while no block comes into view", 0, counter.entered.size)

        val seen = state.visibleItems.toMutableSet()
        val before = seen.size
        repeat(60) {
            composeRule.runOnIdle { state.scrollBy(Offset(20f, 25f)) }
            composeRule.runOnIdle { seen += state.visibleItems }
        }
        val perNewBlock = counter.entered.size / (seen.size - before)
        assertTrue("$perNewBlock scopes per block", perNewBlock <= SCOPES_PER_BLOCK)
        assertTrue(composedBlocks() <= 60)

        counter.entered.clear()
        repeat(20) { composeRule.runOnIdle { state.zoomBy(1.01f, Offset(600f, 900f)) } }
        // The one around the zoom buttons checks whether they are still enabled, and then composes nothing.
        assertEquals(1, counter.entered.toSet().size)
    }

    @Test
    fun texts_whileTheirClassStays_areNotLaidOutAgain() {
        lateinit var painter: SessionPainter
        lateinit var style: CalendarStyle
        composeRule.setContent {
            TaktfahrplanTheme {
                style = rememberCalendarStyle()
                val row = congressDay().items.filterIsInstance<SessionItem>().first { it.row.speakers != null }.row
                val colors = sessionColors(row.kind, row.track, ColorMode.Kind)
                painter = SessionPainter(row, isPast = false, colors, sessionIcon(row.kind, null, ColorMode.Kind), "time", "kind", place = null, style)
            }
        }
        composeRule.runOnIdle {
            val width = style.steppedWidth(style.lineHeight * 14) + 2 * style.padding.x + 1f
            val height = style.lineHeight * 4.3f + 2 * style.padding.y
            painter.layOut(Size(width, height))
            val lines = painter.lines
            assertTrue("more than the title", lines.size > 1)

            painter.layOut(Size(width + 3f, height + style.lineHeight * 0.3f))
            assertSame(lines, painter.lines)

            painter.layOut(Size(width, height + style.lineHeight))
            assertNotSame(lines, painter.lines)
        }
    }

    @Test
    fun screenReader_coloursByTrack_hearsTheTrack() {
        val state = CalendarZoomState()
        show(state, mutableStateOf(congressContent(colorMode = ColorMode.Track)))

        val item = composeRule.runOnIdle { state.someBlock() }
        val track = ApplicationProvider.getApplicationContext<Context>().getString(trackName(checkNotNull(item.row.track)))
        blockOf(item).assert(hasContentDescription(", Main stage, $track", substring = true))
    }

    @Test
    fun screenReader_nextEvent_hearsThatItIsNext() {
        val state = CalendarZoomState()
        val talks = congressSessions().filter { congressRooms()[it.roomId]?.name == "access" && it.start >= at("28T14:30") }.sortedBy { it.start }.take(2)
        show(state, mutableStateOf(congressContent(plan = planOf(*talks.map { it to PickState.Going }.toTypedArray()))))
        val (next, after) = composeRule.runOnIdle {
            val items = checkNotNull(state.day).items.filterIsInstance<SessionItem>()
            talks.map { talk -> items.first { it.key == talk.id.value } }
        }

        blockOf(next).assert(hasContentDescription("${next.row.title}, Your next event, ", substring = true))
        blockOf(after).assert(!hasContentDescription("Your next event", substring = true))
    }

    @Test
    fun sessionsWithoutARoom_sayWhereTheyAre() {
        val state = CalendarZoomState()
        show(state)
        composeRule.onNode(hasContentDescription("No room", substring = true) and isHeading()).assertExists()
        composeRule.onNode(hasContentDescription("Location not set", substring = true) and isHeading()).assertDoesNotExist()
    }

    @Test
    fun place_ofASessionWithoutARoom_isTheSecondLine() {
        val painted = painterFor(place = "Meeting point at the entrance") { it.row.speakers != null }

        composeRule.runOnIdle {
            painted.painter.layOut(painted.sizeOf(lines = 8.3f))
            val texts = painted.painter.lines.map { it.layoutInput.text.text }
            assertEquals(listOf(painted.row.title, "Meeting point at the entrance", painted.row.speakers), texts)
        }
    }

    @Test
    fun icon_withoutSpeakers_isBesideTheLastLineOfTheTitle() {
        val painted = painterFor(place = null) { it.row.speakers == null && it.row.title.length > 60 }

        composeRule.runOnIdle {
            // With more lines the title fits, but not beside the icon.
            for (lines in listOf(1.2f, 2.2f, 3.3f)) {
                val size = painted.sizeOf(lines)
                painted.painter.layOut(size)
                val title = painted.painter.lines.single()
                val icon = checkNotNull(painted.painter.iconSpot(size))
                assertTrue("covers the title", title.getLineRight(title.lineCount - 1) <= icon.x)
                assertEquals(title.getLineTop(title.lineCount - 1), icon.y, 1f)
            }
        }
    }

    @Test
    fun icon_inANarrowBlock_hasALineOfItsOwn() {
        val painted = painterFor(place = null) { it.row.speakers == null && it.row.title.length > 60 }

        composeRule.runOnIdle {
            val size = painted.sizeOf(lines = 4.3f, widthInLines = 3f)
            painted.painter.layOut(size)
            val title = painted.painter.lines.single()
            assertEquals(3, title.lineCount)
            assertEquals(Offset(0f, title.size.height.toFloat()), painted.painter.iconSpot(size))
        }
    }

    @Test
    fun title_inOneLineWithAMark_leavesRoomForBothIcons() {
        val painted = painterFor(place = null, { it.copy(title = "Science Pub Quiz", pick = PickState.WatchLater) }) {
            it.row.speakers == null
        }

        composeRule.runOnIdle {
            for (width in 3..12) {
                val size = painted.sizeOf(lines = 1.2f, widthInLines = width.toFloat())
                painted.painter.layOut(size)
                val title = painted.painter.lines.singleOrNull() ?: continue
                val icon = painted.painter.iconSpot(size)
                if (icon == null) {
                    assertFalse("no icon at $width, and cut all the same", title.isLineEllipsized(0))
                } else {
                    assertTrue("covers the icon at $width", painted.painter.titleLeft + title.getLineRight(0) <= icon.x)
                }
                assertTrue("covers the mark at $width", painted.painter.titleLeft >= painted.lineHeight)
            }
            assertEquals(1, painted.painter.lines.size)
        }
    }

    @Test
    fun title_withAHyphen_breaksOnlyBetweenSyllables() {
        val painted = painterFor(place = null, { it.copy(title = "CCC-Jahresrückblick", languages = listOf("de")) }) {
            it.row.speakers == null
        }
        val syllables = listOf("CCC-", "Jah", "res", "rück", "blick")
        val ends = syllables.runningReduce(String::plus)

        composeRule.runOnIdle {
            for (width in 40..80) {
                painted.painter.layOut(painted.sizeOf(lines = 5.3f, widthInLines = width / 10f))
                val title = painted.painter.lines.firstOrNull() ?: continue
                val text = title.layoutInput.text.text
                for (line in 0 until title.lineCount) {
                    val end = text.take(title.getLineEnd(line)).filter { it.isLetter() || it == '-' }
                    assertTrue("$end at ${width / 10f}", end in ends)
                }
            }
        }
    }

    private class Painted(val painter: SessionPainter, val row: ScheduleRow, private val style: CalendarStyle) {
        val lineHeight: Float
            get() = style.lineHeight

        /** The size of a block with room for this many [lines], and as wide as in a phone unless told otherwise. */
        fun sizeOf(lines: Float, widthInLines: Float = 6f) = with(style) {
            Size(steppedWidth(lineHeight * widthInLines + 20f) + 2 * padding.x + 1f, lineHeight * lines + 2 * padding.y)
        }
    }

    private fun painterFor(
        place: String?,
        change: (ScheduleRow) -> ScheduleRow = { it },
        matches: (SessionItem) -> Boolean,
    ): Painted {
        lateinit var painted: Painted
        composeRule.setContent {
            TaktfahrplanTheme {
                val style = rememberCalendarStyle()
                val row = congressDay(*everyHall).items.filterIsInstance<SessionItem>().first(matches).row.let(change)
                val colors = sessionColors(row.kind, row.track, ColorMode.Kind)
                val icon = sessionIcon(row.kind, null, ColorMode.Kind)
                painted = Painted(SessionPainter(row, isPast = false, colors, icon, "time", "kind", place, style), row, style)
            }
        }
        composeRule.waitForIdle()
        return painted
    }

    private val everyHall = (Hall.entries.map { CalendarGroup.InHall(it) } + CalendarGroup.NoRoom).toTypedArray()

    @Test
    fun filter_betweenTheLevels_doesNotLeaveTextsHalfFaded() {
        val state = CalendarZoomState(zoom = 0.4f)
        show(state, ScheduleInput(filter = ScheduleFilter(halls = setOf(Hall.B1)), unfolded = setOf(hallB1)))

        composeRule.runOnIdle { assertTrue("cardness ${state.cardness}", state.cardness == 0f || state.cardness == 1f) }
    }

    @Test
    fun unfold_betweenTheLevels_doesNotLeaveTextsHalfFaded() {
        val state = CalendarZoomState(zoom = 0.75f)
        val content = mutableStateOf(congressContent(ScheduleInput()))
        show(state, content)
        composeRule.runOnIdle { assertEquals(1f, state.cardness) }

        composeRule.runOnIdle { content.value = congressContent(ScheduleInput(unfolded = everyHall.toSet())) }

        composeRule.runOnIdle { assertTrue("cardness ${state.cardness}", state.cardness == 0f || state.cardness == 1f) }
    }

    /** Every way to start a zoom, and the zoom it starts from. */
    private fun zoomStarts(): Map<String, Pair<Float, () -> Unit>> = mapOf(
        "Zoom out" to (1f to { press("Zoom out") }),
        "Zoom out to the whole day" to (0.7f to { press("Zoom out") }),
        "Zoom out from details" to (2f to { press("Zoom out") }),
        "Zoom in" to (0f to { press("Zoom in") }),
        "tap" to (0f to { touch { click(Offset(600f, 900f)) } }),
        "double tap" to (1f to { touch { doubleClick(Offset(600f, 900f)) } }),
        "double tap and drag" to (1f to {
            touch {
                click(Offset(600f, 900f))
                advanceEventTime(80)
                down(Offset(600f, 900f))
                repeat(4) { moveBy(Offset(0f, -60f)) }
                up()
            }
        }),
        "pinch" to (1f to {
            val center = Offset(600f, 900f)
            touch { pinch(center - Offset(0f, 300f), center - Offset(0f, 200f), center + Offset(0f, 300f), center + Offset(0f, 200f), 100) }
        }),
    )

    private fun press(name: String) = composeRule.onNodeWithContentDescription(name).performClick().let { }

    private fun interruptions(state: () -> CalendarZoomState, content: MutableState<ScheduleUiState.Content>): Map<String, () -> Unit> {
        fun TouchInjectionScope.drag() {
            down(Offset(600f, 900f))
            repeat(4) { moveBy(Offset(0f, -40f)) }
        }
        return mapOf(
            "drag" to { touch { drag().also { up() } } },
            "cancelled drag" to { touch { drag().also { cancel() } } },
            "sideways drag" to { touch { swipe(Offset(800f, 900f), Offset(500f, 900f), durationMillis = 80) } },
            "now" to { composeRule.runOnUiThread { scope.launch { state().goToNow() } } },
            "other day" to { content.value = congressContent(now = "29T14:05") },
            "filter" to { content.value = congressContent(ScheduleInput(filter = ScheduleFilter(halls = setOf(Hall.B1)))) },
            "nothing left" to {
                content.value = congressContent(ScheduleInput(filter = ScheduleFilter(halls = setOf(Hall.B1), kinds = setOf(SessionKind.MainStage))))
            },
            "scrubber" to {
                composeRule.onNodeWithContentDescription("Time of day").performSemanticsAction(SemanticsActions.SetProgress) {
                    assertTrue(it(20 * 60f))
                }
            },
            "drag on the scrubber" to {
                composeRule.onNodeWithContentDescription("Time of day").performTouchInput { swipe(centerLeft, center, durationMillis = 80) }
            },
        )
    }

    @Test
    fun zoom_interruptedInAnyWay_isNeverLeftHalfFaded() {
        val state = mutableStateOf(CalendarZoomState())
        // Few sessions, but in enough rooms for thin columns in the overview.
        val someHours = congressContent(ScheduleInput(filter = ScheduleFilter(startFrom = LocalTime(14, 0), startUntil = LocalTime(16, 0))))
        val content = mutableStateOf(someHours)
        show(state, content)
        val problems = mutableListOf<String>()

        for ((start, action) in zoomStarts()) {
            for ((interruption, interrupt) in interruptions({ state.value }, content)) {
                for (millis in listOf(48L, 64L, 96L)) {
                    composeRule.runOnIdle {
                        content.value = someHours
                        state.value = CalendarZoomState(zoom = action.first)
                    }
                    composeRule.waitForIdle()
                    composeRule.mainClock.autoAdvance = false
                    action.second()
                    composeRule.mainClock.advanceTimeBy(millis)
                    interrupt()
                    composeRule.mainClock.autoAdvance = true
                    composeRule.waitForIdle()
                    val cardness = state.value.cardness
                    if (cardness > 0f && cardness < 1f) problems += "$start, $interruption after $millis ms: $cardness"
                }
            }
        }

        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun filter_duringAZoom_letsItFinish() {
        val state = CalendarZoomState(zoom = 0.7f)
        val content = mutableStateOf(congressContent())
        show(state, content)
        composeRule.mainClock.autoAdvance = false
        press("Zoom out")
        composeRule.mainClock.advanceTimeBy(96)

        content.value = congressContent(ScheduleInput(filter = ScheduleFilter(halls = setOf(Hall.B1)), unfolded = setOf(hallB1)))
        composeRule.mainClock.autoAdvance = true

        composeRule.runOnIdle { assertEquals(0f, state.zoom, 0.001f) }
    }

    @Test
    fun now_duringAZoom_isInView() {
        val state = CalendarZoomState()
        val content = mutableStateOf(congressContent())
        show(state, content)
        for (millis in 32L..240L step 16) {
            composeRule.mainClock.autoAdvance = false
            press("Zoom out")
            composeRule.mainClock.advanceTimeBy(millis)

            composeRule.runOnUiThread { scope.launch { state.goToNow() } }
            composeRule.mainClock.autoAdvance = true

            composeRule.runOnIdle {
                assertEquals("after $millis ms", 1f, state.cardness, 0f)
                val now = checkNotNull(state.minuteOfNow)
                val inView = state.minutesInView
                assertEquals("after $millis ms", 0.25f, (now - inView.start) / (inView.endInclusive - inView.start), 0.02f)
            }
        }
    }

    private fun composedBlocks() =
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).fetchSemanticsNodes().size

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click does $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
