package app.taktfahrplan.navigation

import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import android.window.BackEvent
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.taktfahrplan.AppContainer
import app.taktfahrplan.FakeDataContainer
import app.taktfahrplan.MainActivity
import app.taktfahrplan.TestApplication
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.fork
import app.taktfahrplan.isScreen
import app.taktfahrplan.session
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import kotlin.math.abs
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** On a phone an event slides over the screen it was opened from. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PORTRAIT)
class EventSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clock = FakeClock(Instant.parse("2026-12-27T14:04:00+01:00"))
    private var data = congress()
    private val titles = congressSessions().mapTo(HashSet()) { it.title }

    /** It would stay for the next test. */
    @After
    fun leaveTheKeyboard() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)

    @Test
    fun eventSheet_fromNow_coversOnlyALowerPart() {
        launch()
        waitFor(hasText("CDC Assemblies Intro"))

        composeRule.onNodeWithText("CDC Assemblies Intro").performScrollTo().performClick()

        assertSheet("CDC Assemblies Intro")
        assertBehind("Now")
        assertEquals(WINDOW_HEIGHT * 0.6f, visibleHeight(), tolerance = 2.dp)
    }

    @Test
    fun eventSheet_withAScreenReader_opensAtFullHeight() {
        val manager = ApplicationProvider.getApplicationContext<TestApplication>().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        launch()
        openLongEvent()

        waitUntil { visibleHeight() > WINDOW_HEIGHT * 0.9f }
        composeRule.onNode(handle("Collapse")).performSemanticsAction(SemanticsActions.Collapse)
        waitUntil { visibleHeight() < WINDOW_HEIGHT * 0.7f }
    }

    @Test
    fun eventSheet_withTheKeyboard_opensAtFullHeight() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        launch()
        openLongEvent()

        waitUntil { visibleHeight() > WINDOW_HEIGHT * 0.9f }
    }

    /** As Switch Access and other services do, without a finger. */
    @Test
    fun eventSheet_scrolledByAService_showsItsLastLink() {
        launch()
        openLongEvent()

        repeat(12) {
            composeRule.onNode(inSheet and hasScrollAction())
                .performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, 800f)) }
            composeRule.waitForIdle()
        }

        assertTrue(visibleHeight() > WINDOW_HEIGHT * 0.9f)
        val link = composeRule.onNodeWithText("Open in the Hub").assertIsDisplayed().getBoundsInRoot()
        assertTrue(link.bottom <= composeRule.onNode(inSheet and hasText("Maybe")).getBoundsInRoot().top)
    }

    @Test
    fun eventSheet_overScrolledList_leavesItWhereItIs() {
        launch()
        showList()
        list().performTouchInput { swipeUp() }
        val position = listPosition()
        val title = titleInTheUpperPart()

        composeRule.onNode(hasText(title) and hasClickAction()).activate()
        assertSheet(title)
        assertEquals(position, listPosition())
        capture()

        back()
        assertNoSheet()
        assertTrue(position > 0)
        assertEquals(position, listPosition())
    }

    @Test
    fun eventSheet_overTheCalendar_leavesTimeAndZoom() {
        launch()
        tab("Schedule").performClick()
        waitFor(hasContentDescription("Zoom in"))
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        setTimeInView(13 * 60f)
        val time = timeInView()

        val title = openBlock()
        assertSheet(title)
        assertBehind("Schedule")
        assertEquals(time, timeInView())
        capture()

        tapOutside()
        assertNoSheet()
        assertEquals(time, timeInView())
    }

    @Test
    @Config(qualifiers = "+de-night")
    fun eventSheet_overTheCalendarInGermanDark_looksRight() {
        launch(start = "Jetzt")
        tab("Programm").performClick()
        waitFor(hasClickAction() and hasLongClick)
        assertSheet(openBlock())
        capture()
    }

    @Test
    @Config(qualifiers = "+de-w360dp-h640dp", fontScale = 2f)
    fun eventSheet_smallPhoneAndLargeText_keepsThePickBarInView() {
        launch(start = "Jetzt")
        tab("Programm").performClick()
        waitFor(hasClickAction() and hasLongClick)
        val title = openBlock()
        assertSheet(title)
        composeRule.onNodeWithText("Dabei").assertIsDisplayed()
        composeRule.onNodeWithText("Vielleicht").assertIsDisplayed()
        // The first height would show little more than the title.
        waitUntil { visibleHeight() > 600.dp }
        composeRule.onAllNodes(inSheet and hasText(" bis ", substring = true))[0].assertIsDisplayed()
        capture()
    }

    @Test
    fun eventSheet_fromSearch_returnsToTheHits() {
        data = small()
        launch()
        tab("Schedule").performClick()
        waitFor(hasContentDescription("Yoga #1,", substring = true))
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("yoga")
        waitFor(hasText("Yoga #1"))

        composeRule.onNodeWithText("Yoga #1").performClick()
        assertSheet("Yoga #1")
        back()

        assertNoSheet()
        composeRule.onNode(hasSetTextAction() and hasText("yoga")).assertIsDisplayed()
    }

    @Test
    fun eventSheet_fromMyDay_isClosedBySwipingDown() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        composeRule.onNode(sheet).performTouchInput { swipeDown(startY = 10f, endY = bottom - 10f) }

        assertNoSheet()
        assertBehind("My day")
    }

    @Test
    fun eventSheet_fromTheShortlist_returnsToTheCard() {
        data = small()
        launch()
        tab("My day").performClick()
        waitFor(hasContentDescription("Plan, ", substring = true))
        composeRule.onNode(hasContentDescription("Plan, ", substring = true)).performClick()
        waitFor(hasText("Workshop"))
        composeRule.onNodeWithText("Workshop").performClick()
        waitFor(hasText("Event") and hasClickAction())

        composeRule.onNode(hasText("Event") and hasClickAction()).performClick()
        assertSheet("Event")
        assertBehind("Plan")
        tapOutside()

        assertNoSheet()
        composeRule.onNode(hasText("Event") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun eventSheet_fromAGap_goesBackToItsSheet() {
        data = small()
        plan("early")
        plan("yoga1")
        launch()
        tab("My day").performClick()
        waitFor(hasText("free", substring = true) and hasClickAction())
        composeRule.onNode(hasText("free", substring = true) and hasClickAction()).performClick()
        waitFor(inSheet and hasText("Event"))

        composeRule.onNode(inSheet and hasText("Event") and hasClickAction()).performClick()
        waitFor(inSheet and hasText("Event") and isHeading())
        back()

        waitUntil { composeRule.onAllNodes(inSheet and hasText("Event") and isHeading()).fetchSemanticsNodes().isEmpty() }
        composeRule.onNode(inSheet and hasText("Event") and hasClickAction()).assertIsDisplayed()
        back()

        assertNoSheet()
        assertBehind("My day")
    }

    @Test
    fun eventSheet_phoneTurnedOnItsSide_staysASheet() {
        val activity = launch()
        showList()
        val title = titleInTheUpperPart()
        composeRule.onNode(hasText(title) and hasClickAction()).activate()
        assertSheet(title)

        rotate(activity, PHONE_ON_ITS_SIDE)

        assertSheet(title)
        composeRule.onNodeWithText("Choose an event from the list.").assertDoesNotExist()
    }

    @Test
    fun eventSheet_fromAGapThenRotated_isNotCoveredByItsSheet() {
        data = small()
        plan("early")
        plan("yoga1")
        val activity = launch()
        tab("My day").performClick()
        waitFor(hasText("free", substring = true) and hasClickAction())
        composeRule.onNode(hasText("free", substring = true) and hasClickAction()).performClick()
        waitFor(inSheet and hasText("Event"))
        composeRule.onNode(inSheet and hasText("Event") and hasClickAction()).performClick()
        waitFor(inSheet and hasText("Event") and isHeading())

        rotate(activity, TWO_PANES)

        assertNoSheet()
        composeRule.onNode(hasText("Event") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun eventSheet_fromAFoldedHall_goesBackToItsSheet() {
        launch()
        tab("Schedule").performClick()
        val hour = SemanticsMatcher("shows the events of an hour") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show these events"
        }
        waitFor(hasClickAction() and hasLongClick)
        // The folded halls lie beyond the right edge.
        repeat(6) {
            if (composeRule.onAllNodes(hour).fetchSemanticsNodes().any { it.boundsInRoot.width > 100 }) return@repeat
            composeRule.onAllNodes(isRoot())[0].performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }
        val widest = composeRule.onAllNodes(hour).fetchSemanticsNodes().withIndex().maxBy { it.value.boundsInRoot.width }.index
        composeRule.onAllNodes(hour)[widest].performClick()
        val row = inSheet and hasClickAction() and SemanticsMatcher("names an event") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text in titles }
        }
        waitFor(row)
        val title = composeRule.onAllNodes(row).fetchSemanticsNodes().first().config[SemanticsProperties.Text]
            .first { it.text in titles }.text

        composeRule.onAllNodes(row)[0].performClick()
        waitFor(inSheet and hasText(title) and isHeading())
        back()

        waitUntil { composeRule.onAllNodes(inSheet and hasText(title) and isHeading()).fetchSemanticsNodes().isEmpty() }
        composeRule.onAllNodes(row)[0].assertIsDisplayed()
        back()

        assertNoSheet()
        assertBehind("Schedule")
    }

    @Test
    fun eventSheet_shortEvent_isOnlyAsHighAsItNeeds() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        assertTrue("${visibleHeight()}", visibleHeight() < WINDOW_HEIGHT * 0.55f)
        assertBottomOfPickBarInView()
        val collapsed = visibleHeight()
        composeRule.onNode(sheet).performTouchInput { swipeUp() }
        assertEquals(collapsed, visibleHeight(), tolerance = 1.dp)
    }

    @Test
    fun eventSheet_cancelledEvent_saysSoBelowTheTitle() {
        data = small { it.copy(cancelled = it.id.value == "yoga1") }
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        val title = composeRule.onNode(inSheet and hasText("Yoga #1") and isHeading()).getBoundsInRoot()
        val banner = composeRule.onNodeWithText("This event is cancelled").assertIsDisplayed().getBoundsInRoot()
        assertTrue(banner.top >= title.bottom)
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
        capture()
    }

    @Test
    fun eventSheet_pulledUp_staysBelowTheStatusBarAndClosesFromThere() {
        launch()
        val title = openLongEvent()
        composeRule.onNode(sheet).performTouchInput { swipeUp() }
        waitUntil { visibleHeight() > WINDOW_HEIGHT * 0.9f }
        assertBottomOfPickBarInView()
        composeRule.onNode(hasText(title) and isHeading()).assertExists()

        back()

        assertNoSheet()
        assertBehind("Now")
    }

    @Test
    fun eventSheet_handle_expandsAndClosesForTheScreenReader() {
        launch()
        openLongEvent()

        expand("Expand")
        assertBottomOfPickBarInView()
        composeRule.onNode(handle("Collapse")).performSemanticsAction(SemanticsActions.Collapse)
        waitUntil { visibleHeight() < WINDOW_HEIGHT * 0.7f }
        composeRule.onNode(handle("Expand")).performSemanticsAction(SemanticsActions.Dismiss)

        assertNoSheet()
    }

    @Test
    fun eventSheet_linkToARepeat_replacesTheEventUntilBack() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        composeRule.onNodeWithText("Mon 10:00").performClick()
        waitFor(hasText("Monday, December 28, 10:00 to 11:00"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sunday, December 27, 16:00 to 17:00").assertDoesNotExist()
        assertEquals(1, composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().size)

        composeRule.onNodeWithContentDescription("Back").performClick()
        waitFor(hasText("Sunday, December 27, 16:00 to 17:00"))
        assertSheet("Yoga #1")
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeRule.onNodeWithText("Mon 10:00").performClick()
        waitFor(hasText("Monday, December 28, 10:00 to 11:00"))
        tapOutside()

        assertNoSheet()
        assertBehind("My day")
    }

    @Test
    fun eventSheet_pulledUpThroughItsText_staysPulledUpForTheNextEvent() {
        val sentence = "Bring your own laptop, and come a few minutes earlier."
        data = small {
            when (it.id.value) {
                "yoga1" -> it.copy(description = LocalizedText(de = null, en = List(5) { sentence }.joinToString("\n\n")))
                "yoga2" -> it.copy(description = LocalizedText(de = null, en = null.lengthened()))
                else -> it
            }
        }
        plan("yoga1")
        launch()
        openYogaFromMyDay()
        val first = visibleHeight()
        composeRule.onNode(sheet).performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.1f) }
        composeRule.waitForIdle()
        val pulledUp = visibleHeight()
        assertTrue(pulledUp > first)

        composeRule.onNodeWithText("Mon 10:00").performClick()
        waitFor(hasText("Monday, December 28, 10:00 to 11:00"))
        composeRule.waitForIdle()

        assertTrue(visibleHeight() > pulledUp)
        composeRule.onNode(handle("Expand")).assertDoesNotExist()
    }

    @Test
    fun eventSheet_pulledDownWhileItsHeightChanges_leavesNothingBehind() {
        data = small { if (it.id.value == "yoga2") it.copy(description = LocalizedText(de = null, en = null.lengthened())) else it }
        plan("yoga1")
        launch()
        openYogaFromMyDay()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithText("Mon 10:00").performClick()
        val before = topOfSheet()
        var frames = 0
        while (topOfSheet() == before) {
            check(frames++ < 60) { "The height has not changed after $frames frames" }
            composeRule.mainClock.advanceTimeByFrame()
        }
        val window = composeRule.onNode(isDialog())
        window.performTouchInput { down(Offset(centerX, topOfSheet() + 20)) }
        repeat(4) {
            window.performTouchInput { moveBy(Offset(0f, 30f)) }
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        repeat(10) {
            if (isSheetOpen()) window.performTouchInput { moveBy(Offset(0f, 150f)) }
            composeRule.mainClock.advanceTimeByFrame()
        }
        if (isSheetOpen()) window.performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true

        assertNoSheet()
        composeRule.onNodeWithText("Yoga #1").performClick()
        assertSheet("Yoga #1")
    }

    @Test
    fun eventSheet_caughtWhileItOpensAndPulledDown_closes() {
        launch()
        waitFor(hasText("CDC Assemblies Intro"))
        composeRule.onNodeWithText("CDC Assemblies Intro").performScrollTo()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("CDC Assemblies Intro").performClick()
        while (!isSheetOpen()) composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(150)
        assertTrue(visibleHeight() > 100.dp)

        val window = composeRule.onNode(isDialog())
        window.performTouchInput { down(Offset(centerX, topOfSheet() + 20)) }
        repeat(5) {
            window.performTouchInput { moveBy(Offset(0f, 60f)) }
            composeRule.mainClock.advanceTimeByFrame()
        }
        window.performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true

        assertNoSheet()
        assertBehind("Now")
    }

    @Test
    fun eventSheet_tappedTwice_staysOpen() {
        launch()
        waitFor(hasText("CDC Assemblies Intro"))
        composeRule.onNodeWithText("CDC Assemblies Intro").performScrollTo()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("CDC Assemblies Intro").performClick()
        while (composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()) composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)

        tapOutside()
        composeRule.mainClock.autoAdvance = true

        assertSheet("CDC Assemblies Intro")
        composeRule.waitForIdle()
        composeRule.onNode(sheet).assertIsDisplayed()
    }

    @Test
    fun eventSheet_flingInScrolledText_scrollsBeforeItMovesTheSheet() {
        launch()
        openLongEvent()
        expand("Expand")
        val full = visibleHeight()
        repeat(2) { composeRule.onNode(sheet).performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) } }
        val title = composeRule.onNode(inSheet and hasText("CDC Assemblies Intro") and isHeading())
        val scrolled = title.getUnclippedBoundsInRoot().top

        composeRule.onNode(sheet).performTouchInput { swipeDown(startY = centerY, endY = centerY + 200, durationMillis = 800) }
        composeRule.waitForIdle()
        assertTrue(title.getUnclippedBoundsInRoot().top > scrolled)
        assertEquals(full, visibleHeight(), tolerance = 1.dp)

        repeat(4) {
            if (isSheetOpen()) composeRule.onNode(sheet).performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.55f) }
            composeRule.waitForIdle()
        }
        assertNoSheet()
    }

    @Test
    fun eventSheet_backGestureBetweenTwoEvents_showsTheFormerAndKeepsTheSheet() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()
        composeRule.onNodeWithText("Mon 10:00").performClick()
        waitFor(hasText("Monday, December 28, 10:00 to 11:00"))
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            dispatcher().dispatchOnBackStarted(backEvent(0f))
            dispatcher().dispatchOnBackProgressed(backEvent(0.3f))
        }
        waitFor(hasText("Sunday, December 27, 16:00 to 17:00"))
        composeRule.runOnIdle { dispatcher().dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sunday, December 27, 16:00 to 17:00").assertDoesNotExist()
        assertSheet("Yoga #2")

        composeRule.runOnIdle {
            dispatcher().dispatchOnBackStarted(backEvent(0f))
            dispatcher().dispatchOnBackProgressed(backEvent(0.3f))
            dispatcher().onBackPressed()
        }
        waitFor(hasText("Sunday, December 27, 16:00 to 17:00"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Monday, December 28, 10:00 to 11:00").assertDoesNotExist()
        assertSheet("Yoga #1")
    }

    @Test
    fun eventSheet_processDeathWhilePulledUp_staysPulledUp() {
        val activity = launch()
        val title = openLongEvent()
        expand("Expand")
        val saved = Bundle()
        activity.pause().stop().saveInstanceState(saved).destroy()

        launch(saved)

        assertSheet(title)
        waitUntil { visibleHeight() > WINDOW_HEIGHT * 0.9f }
    }

    @Test
    fun eventSheet_pickThenClosedThenRotated_stillOffersUndo() {
        data = small()
        plan("yoga1")
        val activity = launch()
        openYogaFromMyDay()
        composeRule.onNode(inSheet and hasText("Maybe")).performClick()
        waitFor(hasText("Undo"))
        back()
        assertNoSheet()
        waitFor(hasText("Undo"))

        rotate(activity, TWO_PANES)
        waitFor(hasText("Undo"))
        composeRule.onNodeWithText("Undo").performClick()

        waitUntil { pickOf("yoga1") == PickState.Going }
    }

    @Test
    fun eventSheet_handleWithTheKeyboard_showsTheFocus() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        composeRule.onNode(handleOfSheet).performSemanticsAction(SemanticsActions.RequestFocus)

        composeRule.onNode(handleOfSheet).assertIsFocused()
        capture()
    }

    @Test
    fun eventSheet_rotated_becomesThePaneAndBack() {
        val activity = launch()
        val title = openLongEvent()

        rotate(activity, TWO_PANES)
        waitFor(hasText(title) and isHeading())
        assertNoSheet()
        composeRule.onNode(isScreen("Now")).assertIsDisplayed()

        rotate(activity, PORTRAIT)
        assertSheet(title)
        assertBehind("Now")
        back()
        assertNoSheet()
    }

    @Test
    fun eventSheet_recreatedWhilePulledUp_staysPulledUp() {
        val activity = launch()
        val title = openLongEvent()
        expand("Expand")

        rotate(activity, "+night")

        assertSheet(title)
        waitUntil { visibleHeight() > WINDOW_HEIGHT * 0.9f }
    }

    @Test
    fun eventSheet_processDeath_comesBackWithTheScreenBehindIt() {
        val activity = launch()
        val title = openLongEvent()
        val saved = Bundle()
        activity.pause().stop().saveInstanceState(saved).destroy()

        launch(saved)

        assertSheet(title)
        assertBehind("Now")
        back()
        assertNoSheet()
    }

    @Test
    fun eventSheet_backGesture_movesItWithTheFinger() {
        launch()
        val title = openLongEvent()
        val top = topOfSheet()

        composeRule.runOnIdle {
            dispatcher().dispatchOnBackStarted(backEvent(0f))
            dispatcher().dispatchOnBackProgressed(backEvent(0.6f))
        }
        composeRule.waitForIdle()
        assertTrue(topOfSheet() > top)

        composeRule.runOnIdle { dispatcher().dispatchOnBackCancelled() }
        waitUntil { abs(topOfSheet() - top) < 1f }
        assertSheet(title)

        composeRule.runOnIdle {
            dispatcher().dispatchOnBackStarted(backEvent(0f))
            dispatcher().dispatchOnBackProgressed(backEvent(0.6f))
            dispatcher().onBackPressed()
        }
        assertNoSheet()
    }

    @Test
    fun eventSheet_pickThenClosed_offersUndoOnTheScreenBehind() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()
        composeRule.onNode(inSheet and hasText("Maybe")).performClick()
        waitFor(hasText("Undo"))
        val snackbarBottom = composeRule.onNodeWithText("Undo").getBoundsInRoot().bottom
        assertTrue(snackbarBottom <= composeRule.onNode(inSheet and hasText("Maybe")).getBoundsInRoot().top)

        back()
        assertNoSheet()
        waitFor(hasText("Undo"))
        composeRule.onNodeWithText("Undo").performClick()

        waitUntil { pickOf("yoga1") == PickState.Going }
    }

    @Test
    fun eventSheet_pickInTheSheet_isActiveThere() {
        data = small()
        plan("yoga1")
        launch()
        openYogaFromMyDay()

        waitFor(hasText("Going") and isOn())
    }

    @Test
    fun eventSheet_opening_showsTitleAndTimeFromTheFirstFrame() {
        launch()
        waitFor(hasText("CDC Assemblies Intro"))
        composeRule.onNodeWithText("CDC Assemblies Intro").performScrollTo()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("CDC Assemblies Intro").performClick()

        var frames = 0
        while (composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()) {
            check(frames++ < 10) { "No sheet after $frames frames" }
            composeRule.mainClock.advanceTimeByFrame()
        }

        composeRule.onNode(inSheet and hasText("CDC Assemblies Intro") and isHeading()).assertExists()
        composeRule.onNode(inSheet and hasText("Sunday, December 27", substring = true)).assertExists()
        composeRule.mainClock.autoAdvance = true
    }

    /** The programme, with texts that need the whole height. The test data has only their beginnings. */
    private fun congress(): FakeDataContainer {
        val sessions = congressSessions().map { it.copy(description = LocalizedText(it.description.de.lengthened(), it.description.en.lengthened())) }
        return FakeDataContainer(FakeScheduleRepository(sessions, congressRooms(), clock), clock)
    }

    private fun String?.lengthened() = generateSequence { this ?: "Bring your own laptop, and come a few minutes earlier." }
        .take(1 + 1_800 / (this?.length ?: 50).coerceAtLeast(1)).joinToString("\n\n")

    private fun small(change: (Session) -> Session = { it }): FakeDataContainer {
        val sessions = listOf(
            session("early", "27T13:00", "27T14:10", title = "Early bird"),
            session("6a1f", title = "Event", start = "27T14:20", end = "27T15:00"),
            session("yoga1", "27T16:00", "27T17:00", title = "Yoga #1"),
            session("yoga2", "28T10:00", "28T11:00", title = "Yoga #2"),
        ).map(change)
        return FakeDataContainer(FakeScheduleRepository(sessions, mapOf(fork.id to fork), clock), clock)
    }

    private fun plan(id: String) = runBlocking { data.planRepository.setPick(SessionId(id), PickState.Going) }

    private fun pickOf(id: String) = runBlocking { data.planRepository.plan.first().picks[SessionId(id)]?.state }

    private fun launch(savedState: Bundle? = null, start: String = "Now"): ActivityController<MainActivity> {
        ApplicationProvider.getApplicationContext<TestApplication>().container = AppContainer(data, clock)
        val activity = Robolectric.buildActivity(MainActivity::class.java)
        return (if (savedState == null) activity.setup() else activity.setup(savedState))
            .also { waitFor(isScreen(start)) }
    }

    private fun rotate(activity: ActivityController<MainActivity>, qualifiers: String) {
        composeRule.waitForIdle()
        RuntimeEnvironment.setQualifiers(qualifiers)
        activity.recreate()
        composeRule.waitForIdle()
    }

    private fun showList() {
        tab("Schedule").performClick()
        waitFor(hasContentDescription("Show as list"))
        composeRule.onNodeWithContentDescription("Show as list").activate()
        waitFor(hasScrollToIndexAction() and hasAnyDescendant(hasStar))
    }

    private fun list() = composeRule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasStar))

    private fun listPosition() = list().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    /** Above the middle of the screen, so that it stays in view. */
    private fun titleInTheUpperPart(): String = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        .filter { it.boundsInRoot.top > 300 }
        .firstNotNullOf { node -> node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }?.find { it in titles } }

    /** Opens an event that is in view in the calendar, and returns its title. */
    private fun openBlock(): String {
        val height = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().first().size.height
        val title = composeRule.onAllNodes(hasClickAction() and hasLongClick).fetchSemanticsNodes()
            .filter { it.boundsInRoot.center.y in height * 0.3f..height * 0.8f }
            .map { it.config[SemanticsProperties.ContentDescription].single() }
            .firstNotNullOf { description -> titles.find { description.startsWith("$it,") } }
        composeRule.onNode(hasClickAction() and hasLongClick and hasContentDescription("$title,", substring = true)).activate()
        return title
    }

    private fun timeInView() = composeRule.onNodeWithContentDescription("Time of day").fetchSemanticsNode()
        .config[SemanticsProperties.StateDescription]

    private fun setTimeInView(minutes: Float) {
        composeRule.onNodeWithContentDescription("Time of day")
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(minutes)) }
        composeRule.waitForIdle()
    }

    /** From the start screen. */
    private fun openLongEvent(): String {
        val title = "CDC Assemblies Intro"
        waitFor(hasText(title))
        composeRule.onNodeWithText(title).performScrollTo().performClick()
        assertSheet(title)
        return title
    }

    /** Without a finger, whose ripple would fade at its own pace in a picture. */
    private fun SemanticsNodeInteraction.activate() = performSemanticsAction(SemanticsActions.OnClick)

    private fun openYogaFromMyDay() {
        tab("My day").performClick()
        waitFor(hasText("Yoga #1"))
        composeRule.onNodeWithText("Yoga #1").activate()
        assertSheet("Yoga #1")
    }

    private fun expand(label: String) {
        composeRule.onNode(handle(label)).performSemanticsAction(SemanticsActions.Expand)
        composeRule.waitForIdle()
    }

    /** The handle while it has the action with this [label]. */
    private fun handle(label: String) = SemanticsMatcher("has the action $label") {
        it.config.getOrNull(SemanticsActions.Expand)?.label == label ||
            it.config.getOrNull(SemanticsActions.Collapse)?.label == label
    }

    private fun assertSheet(title: String) {
        waitFor(inSheet and hasText(title) and isHeading())
        composeRule.onNode(inSheet and hasText(title) and isHeading()).assertIsDisplayed()
        composeRule.onNode(sheet).assertIsDisplayed()
    }

    private fun assertNoSheet() =
        waitUntil { composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }

    private fun assertBehind(title: String) =
        composeRule.onNode(!inSheet and isScreen(title)).assertIsDisplayed()

    private fun assertBottomOfPickBarInView() {
        val going = composeRule.onNodeWithText("Going").getBoundsInRoot()
        assertTrue("$going", going.bottom <= WINDOW_HEIGHT && going.bottom > WINDOW_HEIGHT - 60.dp)
    }

    private fun isSheetOpen() = composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()

    /** On the way to another event both are in the sheet. */
    private fun topOfSheet() = composeRule.onAllNodes(sheet).fetchSemanticsNodes().minOf { it.boundsInRoot.top }

    private fun visibleHeight(): Dp = with(composeRule.density) {
        val node = composeRule.onNode(sheet).fetchSemanticsNode()
        val window = composeRule.onNode(isDialog()).fetchSemanticsNode().size.height
        (window - node.boundsInRoot.top).toDp()
    }

    private fun back() {
        composeRule.runOnIdle { dispatcher().onBackPressed() }
    }

    private fun dispatcher() = (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher

    private fun backEvent(progress: Float) =
        BackEventCompat(touchX = progress * 500, touchY = 800f, progress = progress, swipeEdge = BackEvent.EDGE_LEFT)

    private fun tapOutside() {
        composeRule.onNode(isDialog()).performTouchInput { click(Offset(centerX, height * 0.1f)) }
    }

    private fun tab(label: String) = composeRule.onNode(hasText(label) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))

    private fun waitFor(matcher: SemanticsMatcher) =
        waitUntil { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 5_000, condition)

    private fun assertEquals(expected: Dp, actual: Dp, tolerance: Dp) =
        assertTrue("Expected $expected, was $actual", abs(expected.value - actual.value) <= tolerance.value)

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API that shows a dialog above its screen
    private fun capture() {
        composeRule.waitForIdle()
        captureScreenRoboImage()
        composeRule.onNode(isDialog()).checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }
}

private const val PORTRAIT = "w411dp-h891dp-port-420dpi"
private const val TWO_PANES = "w960dp-h600dp-land-420dpi"
private const val PHONE_ON_ITS_SIDE = "w891dp-h411dp-land-420dpi"
private val WINDOW_HEIGHT = 891.dp

private val inSheet = hasAnyAncestor(isDialog())
private val sheet = inSheet and SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)
private val handleOfSheet = inSheet and hasContentDescription("Drag handle")
private val hasLongClick = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
private val hasStar = hasContentDescription("Plan “", substring = true)
