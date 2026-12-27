package app.taktfahrplan.feature.plan.shortlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanOverlaps
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.feature.plan.berlin
import app.taktfahrplan.feature.plan.capture
import app.taktfahrplan.feature.plan.fork
import app.taktfahrplan.feature.plan.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h900dp-420dpi")
class ShortlistScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<Any?>()

    private val talk = session("talk", "27T15:40", "27T16:20", SessionKind.MainStage, "Lessons Learned: Building Open Chips in a Closed Fab")
        .copy(speakers = listOf("Alice", "Bob"), track = Track.Hardware)
    private val card = ShortlistCard(
        session = talk,
        room = fork,
        germanText = AnnotatedString("Wir zeigen, wie offene Chips in einer geschlossenen Fabrik entstehen. ".repeat(12)),
        englishText = AnnotatedString("We show how open chips are made in a closed factory. ".repeat(12)),
        overlaps = PlanOverlaps(
            certain = listOf(PlanItem.Own(1, "Coffee", berlin("27T15:30"), berlin("27T16:00"))),
            possible = listOf(
                PlanItem.Picked(session("qubits", "27T16:00", "27T17:00", title = "Calculating on Real Quantum Computers"), PickState.Maybe),
            ),
        ),
        repeats = listOf(berlin("28T10:00"), berlin("29T20:00")),
    )
    private val content = ShortlistUiState.Content(
        day = CongressDay.Day1,
        topic = Topic.Start,
        openCount = 23,
        totalCount = 60,
        card = card,
        nextTopic = null,
        canUndo = true,
        failure = null,
        colorMode = ColorMode.Kind,
    )
    private val done = content.copy(openCount = 0, card = null, nextTopic = Topic.OfKind(SessionKind.Workshop))

    @Test
    fun shortlistScreen_light() = capture(content)

    @Test
    @Config(qualifiers = "+night")
    fun shortlistScreen_dark() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h900dp-420dpi", fontScale = 2f)
    fun shortlistScreen_fontScale200() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun shortlistScreen_german() = capture(content)

    @Test
    fun shortlistScreen_done() = capture(done)

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun shortlistScreen_done_german() = capture(done)

    @Test
    fun shortlistScreen_neverLoaded() = capture(ShortlistUiState.Offline(SyncError.Offline, retrying = false))

    @Test
    fun shortlistScreen_neverLoaded_offersRetry() {
        show(ShortlistUiState.Offline(SyncError.Offline, retrying = false))
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(listOf<Any?>("retry"), events)
    }

    @Test
    fun shortlistScreen_loading_saysSo() {
        show(ShortlistUiState.Loading)
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
    }

    @Test
    fun shortlistScreen_halfSwiped() {
        show(content)
        composeRule.onNode(isCard(talk.title)).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width * 0.045f, 0f)) }
        }
        composeRule.capture()
    }

    @Test
    fun shortlistScreen_overlaps_setTheMaybeApart() {
        show(content)

        composeRule.onNodeWithText("Overlaps with “Coffee”").assertExists()
        composeRule.onNodeWithText("Overlaps with “Calculating on Real Quantum Computers”, marked as maybe").assertExists()
    }

    @Test
    fun shortlistScreen_buttons_vote() {
        show(content)
        listOf("No", "Maybe", "Going").forEach { composeRule.onNodeWithText(it).performClick() }

        assertEquals(listOf<Any?>(talk.id to Vote.No, talk.id to Vote.Maybe, talk.id to Vote.Going), events)
    }

    /** Yellow says that something is in the plan, so not before that. */
    @Test
    fun shortlistScreen_buttons_areNotYellow() {
        var plan = Color.Unspecified
        composeRule.setContent {
            TaktfahrplanTheme {
                plan = TaktfahrplanTheme.colors.plan
                Screen(content)
            }
        }

        val button = composeRule.onNodeWithText("Going").captureToImage().toPixelMap()
        assertFalse(button.buffer.any { it == plan.toArgb() })
    }

    @Test
    fun shortlistScreen_swipedRight_votesGoing() {
        show(content)
        swipeCard(0.3f, 0.75f)

        assertEquals(listOf<Any?>(talk.id to Vote.Going), events)
    }

    @Test
    fun shortlistScreen_swipedLeft_votesNo() {
        show(content)
        swipeCard(0.75f, 0.3f)

        assertEquals(listOf<Any?>(talk.id to Vote.No), events)
    }

    @Test
    fun shortlistScreen_swipedTooShortOrVertically_doesNotVote() {
        show(content)
        swipeCard(0.4f, 0.6f)
        composeRule.onNode(isCard(talk.title)).performTouchInput { swipeUp() }

        assertTrue(events.isEmpty())
        composeRule.onNodeWithText("No").assertIsDisplayed()
    }

    @Test
    fun shortlistScreen_swipeFromTheEdge_isLeftToTheBackGesture() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemGestures(), Insets.of(80, 0, 80, 0))
            .build()
        show(content) { DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets), it) }
        composeRule.onNode(isCard(talk.title)).performTouchInput {
            swipe(center.copy(x = 10f), center.copy(x = width * 0.8f), durationMillis = 800)
        }
        composeRule.waitForIdle()

        assertTrue(events.isEmpty())
    }

    @Test
    fun shortlistScreen_swipeTakenOverBySystem_doesNotVote() {
        show(content)
        composeRule.onNode(isCard(talk.title)).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width * 0.045f, 0f)) }
            cancel()
        }
        composeRule.waitForIdle()

        assertTrue(events.isEmpty())
    }

    @Test
    fun shortlistScreen_voteNotStored_bringsTheCardBackAndSaysSo() {
        show(content)
        swipeCard(0.3f, 0.75f)
        composeRule.runOnIdle { state = content.copy(failure = PickChange.Failed(1, canUndo = false), turn = 2) }

        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.onNodeWithText(talk.title).assertIsDisplayed()
    }

    @Test
    fun shortlistScreen_secondTryIsStored_keepsTheCardAway() {
        show(content.copy(failure = PickChange.Failed(1, canUndo = false)))
        swipeCard(0.3f, 0.75f)
        // Stored, but the plan with the next card is still on its way.
        composeRule.runOnIdle { state = content }

        composeRule.onNodeWithText(talk.title).assertIsNotDisplayed()
    }

    @Test
    fun shortlistScreen_undoneCard_isBackInPlace() {
        val other = content.copy(card = card.copy(session = session("other", title = "Other")))
        show(content)
        swipeCard(0.3f, 0.75f)
        composeRule.runOnIdle { state = other }
        composeRule.onNode(isCard("Other")).assertIsDisplayed()
        composeRule.runOnIdle { state = content }

        composeRule.onNode(isCard(talk.title)).assertIsDisplayed()
        composeRule.onNodeWithText(talk.title).assertIsDisplayed()
    }

    @Test
    fun shortlistScreen_undoneBeforeTheNextCard_isBackInPlace() {
        show(content)
        swipeCard(0.3f, 0.75f)
        composeRule.onNodeWithText(talk.title).assertIsNotDisplayed()
        composeRule.runOnIdle { state = content.copy(turn = 2) }

        composeRule.onNodeWithText(talk.title).assertIsDisplayed()
    }

    @Test
    fun shortlistScreen_title_opensTheEvent() {
        show(content)
        composeRule.onNodeWithText(talk.title).performTouchInput { click() }

        assertEquals(listOf<Any?>(talk.id), events)
    }

    @Test
    fun shortlistScreen_barAndChips_undoCloseAndSelect() {
        show(content)
        composeRule.onNodeWithText("Main stage").assertIsSelected()
        composeRule.onNodeWithContentDescription("Undo").performClick()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Security"))
        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithContentDescription("Close").performClick()

        assertEquals(listOf("undo", Topic.OfTrack(Track.Security), "back"), events)
    }

    @Test
    fun shortlistScreen_undo_isBesideTheAnswers() {
        show(content)

        val undo = composeRule.onNodeWithContentDescription("Undo").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).getBoundsInRoot()
        val answer = composeRule.onNodeWithText("Maybe").getBoundsInRoot()
        assertTrue("$undo is not beside $answer", undo.top < answer.bottom && undo.bottom > answer.top)
    }

    @Test
    fun shortlistScreen_doneByAccident_canStillBeUndone() {
        show(done)
        composeRule.onNodeWithText("Undo").performClick()

        assertEquals(listOf<Any?>("undo"), events)
    }

    @Test
    fun shortlistScreen_nothingToUndo_disablesTheButton() {
        show(content.copy(canUndo = false))

        composeRule.onNodeWithContentDescription("Undo").assertIsNotEnabled()
    }

    @Test
    fun shortlistScreen_done_leadsOnOrBack() {
        show(done)
        composeRule.onNodeWithText("Next up is Workshop").performClick()
        composeRule.onNodeWithText("To My day").performClick()
        assertEquals(listOf(Topic.OfKind(SessionKind.Workshop), "back"), events)

        composeRule.runOnIdle { state = done.copy(totalCount = 0, nextTopic = null) }
        composeRule.onNodeWithText("Nothing open here").assertIsDisplayed()
        composeRule.onNodeWithText("Next up is Workshop").assertDoesNotExist()
    }

    private var state by mutableStateOf<ShortlistUiState>(ShortlistUiState.Loading)

    private fun isCard(title: String) = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)

    private fun swipeCard(from: Float, to: Float) {
        composeRule.onNode(isCard(talk.title)).performTouchInput {
            swipe(center.copy(x = width * from), center.copy(x = width * to), durationMillis = 800)
        }
        composeRule.waitForIdle()
    }

    private fun capture(uiState: ShortlistUiState) {
        show(uiState)
        composeRule.capture()
    }

    private fun show(uiState: ShortlistUiState, device: @Composable (@Composable () -> Unit) -> Unit = { it() }) {
        state = uiState
        composeRule.setContent { device { Screen(state) } }
    }

    @Composable
    private fun Screen(uiState: ShortlistUiState) = TaktfahrplanTheme {
        ShortlistScreen(
            uiState = uiState,
            onRetry = { events += "retry" },
            onSelectTopic = events::add,
            onVote = { id: SessionId, vote: Vote -> events += id to vote },
            onUndo = { events += "undo" },
            onFailureShown = {},
            onOpenSession = events::add,
            onBack = { events += "back" },
        )
    }
}
