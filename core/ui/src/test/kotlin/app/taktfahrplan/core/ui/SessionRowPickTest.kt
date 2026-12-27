package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.Way
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h700dp-420dpi")
class SessionRowPickTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val talk = SessionRowState(
        title = "Celestial navigation",
        speakers = "Trammell Hudson",
        timeText = "14:20 to 15:00",
        placeText = "fork · B7",
        languages = listOf("en"),
        kind = SessionKind.MainStage,
        track = Track.Science,
        colorMode = ColorMode.Kind,
        pick = null,
        recordingPlanned = true,
        repeatHint = null,
        cancelled = false,
    )

    private var state by mutableStateOf(talk)
    private var way by mutableStateOf<Way?>(null)
    private val events = mutableListOf<String>()
    private var timesKnown = 0
    private lateinit var inputMode: InputModeManager
    private val haptics = mutableListOf<HapticFeedbackType>()

    private val star get() = composeRule.onNodeWithContentDescription("Plan “${talk.title}”")
    private val row get() = composeRule.onNodeWithText(talk.title)

    @Test
    fun star_empty_plansAtOnce() {
        show(talk)
        star.performClick()

        assertEquals(listOf("pick"), events)
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
    }

    @Test
    fun star_set_opensTheMenuAndChangesNothing() {
        show(talk.copy(pick = PickState.Maybe))
        star.performClick()

        composeRule.onNodeWithText("Maybe").assertIsSelected()
        composeRule.onNodeWithText("Going").assertIsNotSelected()
        composeRule.onNodeWithText("Watch later").assertIsDisplayed()
        composeRule.onNodeWithText("No").assertIsDisplayed()
        assertTrue(events.isEmpty())

        composeRule.onNodeWithText("Remove from plan").performClick()
        assertEquals(listOf("set null"), events)
        composeRule.onNodeWithText("Remove from plan").assertDoesNotExist()
    }

    @Test
    fun menu_activeChoice_changesNothing() {
        show(talk.copy(pick = PickState.Going))
        star.performClick()
        composeRule.onNodeWithText("Going").performClick()

        assertTrue(events.isEmpty())
        composeRule.onNodeWithText("Going").assertDoesNotExist()
    }

    @Test
    fun longPress_rowOrStar_opensTheMenuWithAHaptic() {
        show(talk)
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Remove from plan").assertDoesNotExist()
        composeRule.onNodeWithText("No").performClick()

        star.performTouchInput { longClick() }
        composeRule.onNodeWithText("Watch later").performClick()

        assertEquals(listOf("no", "set WatchLater"), events)
        assertEquals(listOf(HapticFeedbackType.LongPress, HapticFeedbackType.LongPress), haptics)
    }

    @Test
    fun menu_way_isShownOnlyIfThereIsOne() {
        show(talk)
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Show the way").assertDoesNotExist()
        composeRule.onNodeWithText("No").performClick()

        way = Way("one", Instant.fromEpochSeconds(5))
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Show the way").performClick()

        assertEquals(listOf("no", "way one"), events)
        assertTrue("Show the way" in row.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label })
    }

    @Test
    fun menu_neverRecorded_doesNotOfferToWatchLater() {
        show(talk.copy(recordingPlanned = false))
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Maybe").assertIsDisplayed()
        composeRule.onNodeWithText("Watch later").assertDoesNotExist()
    }

    @Test
    fun menu_workshopWithRecording_offersToWatchLater() {
        show(talk.copy(kind = SessionKind.Workshop))
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Watch later").performClick()

        assertEquals(listOf("set WatchLater"), events)
    }

    @Test
    fun cancelledSession_canOnlyBeTurnedDown() {
        show(talk.copy(cancelled = true))
        star.performClick()

        composeRule.onNodeWithText("No").assertIsDisplayed()
        composeRule.onNodeWithText("Going").assertDoesNotExist()
        composeRule.onNodeWithText("No").performClick()
        swipe(0.2f, 0.8f)
        assertEquals(listOf("no"), events)
    }

    @Test
    fun star_cancelledSession_neverPlansIt() {
        show(talk.copy(cancelled = true, turnedDown = true))
        star.performClick()

        composeRule.onNodeWithText("No").assertIsSelected()
        assertTrue(events.isEmpty())
    }

    @Test
    fun menu_turnedDownSession_marksNoAndOffersToShowItAgain() {
        show(talk.copy(turnedDown = true))
        row.performTouchInput { longClick() }

        composeRule.onNodeWithText("No").assertIsSelected()
        composeRule.onNodeWithText("Show again").performClick()
        assertEquals(listOf("show again"), events)
    }

    @Test
    fun menu_share_sharesAndLeavesThePlanAlone() {
        show(talk)
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Share").performClick()

        assertEquals(listOf("share"), events)
        composeRule.onNodeWithText("Share").assertDoesNotExist()
    }

    @Test
    fun turnedDownSession_saysSoAndOffersTheWayBackToScreenReaders() {
        show(talk.copy(turnedDown = true))

        row.assert(hasText("Dismissed"))
        val actions = row.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Going", "Maybe", "Watch later", "Share", "Show again"), actions.map { it.label })
    }

    @Test
    fun keyboard_heldEnter_opensTheMenu() {
        show(talk)
        composeRule.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        row.requestFocus()
        row.performKeyInput { pressKey(Key.Enter, pressDurationMillis = 1_000) }

        composeRule.onNodeWithText("Maybe").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test
    fun swipe_right_setsGoing() {
        show(talk)
        swipe(0.2f, 0.7f)

        assertEquals(listOf("set Going"), events)
        assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), haptics)
        row.assertIsDisplayed()
    }

    @Test
    fun swipe_left_setsMaybe() {
        show(talk.copy(pick = PickState.Going))
        swipe(0.8f, 0.3f)

        assertEquals(listOf("set Maybe"), events)
    }

    /** The finger is gone before the first frame shows anything behind the row. */
    @Test
    fun swipe_quickFlick_counts() {
        show(talk)
        row.performTouchInput {
            down(center)
            moveBy(Offset(400f, 0f), delayMillis = 8)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(listOf("set Going"), events)
        assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), haptics)
    }

    @Test
    fun swipe_tooShortOrBackAgain_doesNothing() {
        show(talk)
        swipe(0.4f, 0.5f)
        row.performTouchInput {
            down(centerLeft + Offset(100f, 0f))
            repeat(10) { moveBy(Offset(50f, 0f)) }
            repeat(9) { moveBy(Offset(-50f, 0f)) }
            up()
        }

        composeRule.waitForIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun swipe_toTheStateThatIsSet_changesNothingAndSaysSo() {
        show(talk.copy(pick = PickState.Going))
        row.performTouchInput {
            down(centerLeft + Offset(100f, 0f))
            repeat(10) { moveBy(Offset(50f, 0f)) }
        }
        composeRule.onNodeWithText("Already going").assertIsDisplayed()
        row.performTouchInput { up() }
        composeRule.waitForIdle()

        assertTrue(events.isEmpty())
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun swipe_upwards_isLeftToTheList() {
        show(talk)
        row.performTouchInput { swipe(center, center + Offset(60f, -400f), durationMillis = 200) }

        composeRule.waitForIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun swipe_fromTheEdge_isLeftToTheBackGesture() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemGestures(), Insets.of(200, 0, 200, 0))
            .build()
        show(talk) { DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets), it) }
        // The text starts behind the tile, still within the edge.
        row.performTouchInput { swipe(centerLeft, centerLeft + Offset(600f, 0f), durationMillis = 800) }

        composeRule.waitForIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun swipe_takenOverBySystem_doesNothing() {
        show(talk)
        row.performTouchInput {
            down(centerLeft + Offset(100f, 0f))
            repeat(10) { moveBy(Offset(50f, 0f)) }
            cancel()
        }

        composeRule.waitForIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun screenReader_hasEveryOtherChoiceAsAnAction() {
        show(talk.copy(pick = PickState.Going))

        val actions = row.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Maybe", "Watch later", "No", "Share", "Remove from plan"), actions.map { it.label })
        composeRule.runOnIdle { actions.last().action() }
        assertEquals(listOf("set null"), events)
    }

    @Test
    fun screenReader_star_namesWhatATapDoes() {
        show(talk)
        assertEquals("Add to plan", star.fetchSemanticsNode().config[SemanticsActions.OnClick].label)

        state = talk.copy(pick = PickState.Going)
        composeRule.waitForIdle()
        assertEquals("Show choices", star.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
    }

    @Test
    fun nudge_showsBothActionsAndComesBack() {
        composeRule.mainClock.autoAdvance = false
        show(talk, nudge = true)

        val seen = mutableSetOf<String>()
        repeat(400) {
            composeRule.mainClock.advanceTimeByFrame()
            listOf("Going", "Maybe").filterTo(seen) { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }

        assertEquals(setOf("Going", "Maybe"), seen)
        assertEquals(1, timesKnown)
        assertTrue(events.isEmpty())
    }

    @Test
    fun nudge_grabbed_leavesTheRowToTheFinger() {
        composeRule.mainClock.autoAdvance = false
        show(talk, nudge = true)
        // The row stands still to show the side of Going.
        composeRule.mainClock.advanceTimeBy(1_700)
        composeRule.onNodeWithText("Going").assertExists()

        row.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(-100f, 0f)) }
        }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.onNodeWithText("Maybe").assertExists()
        row.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(1_000)

        assertEquals(listOf("set Maybe"), events)
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
    }

    @Test
    fun nudge_barelySeen_isNotKnownYet() {
        composeRule.mainClock.autoAdvance = false
        show(talk, nudge = true)

        composeRule.mainClock.advanceTimeBy(1_500)
        assertEquals(0, timesKnown)
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, timesKnown)
    }

    @Test
    fun gestures_used_areKnown() {
        show(talk)
        swipe(0.4f, 0.5f)
        assertEquals(1, timesKnown)

        star.performTouchInput { longClick() }
        assertEquals(2, timesKnown)
    }

    @Test
    fun row_halfSwipedRight() = captureHalfSwiped(talk, distance = 700f)

    @Test
    fun row_halfSwipedRight_beforeTheThreshold() = captureHalfSwiped(talk, distance = 230f)

    @Test
    fun row_halfSwipedLeft() = captureHalfSwiped(talk, distance = -700f)

    @Test
    fun row_halfSwipedToTheStateThatIsSet() = captureHalfSwiped(talk.copy(pick = PickState.Going), distance = 700f)

    @Test
    @Config(qualifiers = "de-w360dp-h700dp-night-420dpi", fontScale = 2f)
    fun row_halfSwipedLeft_germanFontScale200Dark() = captureHalfSwiped(talk, distance = -700f)

    @Test
    fun menu_light() = captureMenu(talk.copy(pick = PickState.Maybe))

    @Test
    @Config(qualifiers = "de-w360dp-h700dp-night-420dpi")
    fun menu_germanDark() = captureMenu(talk.copy(pick = PickState.Going))

    @Test
    fun menu_turnedDown() = captureMenu(talk.copy(cancelled = true, turnedDown = true))

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun menu_germanFontScale200() = captureMenu(talk.copy(pick = PickState.Going))

    private fun captureHalfSwiped(row: SessionRowState, distance: Float) {
        show(row)
        this.row.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(distance / 10, 0f)) }
        }
        captureScreen()
    }

    private fun captureMenu(row: SessionRowState) {
        show(row)
        // Without a touch, whose ripple would look different every time.
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).performSemanticsAction(SemanticsActions.OnClick)
        captureScreen()
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only way to capture a popup with what is below it
    private fun captureScreen() {
        composeRule.waitForIdle()
        captureScreenRoboImage()
    }

    private fun swipe(from: Float, to: Float) {
        row.performTouchInput { swipe(Offset(width * from, centerY), Offset(width * to, centerY), durationMillis = 400) }
        composeRule.waitForIdle()
    }

    private fun show(
        initial: SessionRowState,
        nudge: Boolean = false,
        wrap: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ) {
        state = initial
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        composeRule.setContent {
            inputMode = LocalInputModeManager.current
            TaktfahrplanTheme {
                CompositionLocalProvider(LocalHapticFeedback provides feedback, LocalShowWay provides { events += "way ${it.target}" }) {
                    wrap { Rows(nudge) }
                }
            }
        }
    }

    @Composable
    private fun Rows(nudge: Boolean) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            SessionRow(
                state = state,
                onClick = { events += "open" },
                onPick = { events += "pick" },
                onSetPick = { events += "set $it" },
                onSetTurnedDown = { events += if (it) "no" else "show again" },
                onShare = { events += "share" },
                way = way,
                nudge = nudge,
                onGestureKnown = { timesKnown++ },
            )
        }
    }
}
