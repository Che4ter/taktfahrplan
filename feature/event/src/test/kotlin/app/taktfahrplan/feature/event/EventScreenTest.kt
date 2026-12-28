package app.taktfahrplan.feature.event

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlaceChange
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanOverlaps
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.ui.LocalShowWay
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1100dp-420dpi")
class EventScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val watched = mutableListOf<Boolean>()

    private val description = """
        The development of the **marine regulator clock** helped answer the eternal question _where am I?_

        # What you will learn
        - how to use a sextant, even with clouds
        - how to reduce sights by hand
          - and with [a small program](https://example.org/sights)

        Bring paper.
    """.trimIndent()

    private val talk = session("talk", "27T14:20", "27T15:00", SessionKind.MainStage, "Celestial navigation with lots of math").copy(
        speakers = listOf("Trammell Hudson", "Ray"),
        track = Track.Science,
        interpretation = listOf("de"),
        abstract = LocalizedText(de = null, en = "How do you know where you are without satellites?"),
        description = LocalizedText(de = null, en = description),
        recordingPlanned = true,
        hubUrl = "https://events.ccc.de/congress/2026/hub/event/celestial-navigation/",
    )

    private val content = EventUiState.Content(
        session = talk,
        room = fork,
        germanTexts = talk.textsIn("de"),
        englishTexts = talk.textsIn("en"),
        pick = PickState.Going,
        media = MediaState.StreamFrom(talk.start),
        change = null,
        colorMode = ColorMode.Kind,
        overlaps = PlanOverlaps.None,
        repeats = emptyList(),
        lastChange = null,
    )

    private val yoga = session("yoga", title = "Morning Yoga for people who sit all day").copy(
        languages = listOf("de", "en"),
        description = LocalizedText(de = "Bringt eine Matte mit.", en = null),
    )

    private val workshop = content.copy(
        session = yoga,
        germanTexts = yoga.textsIn("de"),
        englishTexts = yoga.textsIn("en"),
        pick = PickState.Maybe,
        media = MediaState.None,
        change = null,
        overlaps = PlanOverlaps(
            certain = listOf(
                PlanItem.Picked(talk, PickState.Going),
                PlanItem.Own(1, "Dinner", berlin("27T14:45"), berlin("27T15:30")),
            ),
            possible = listOf(PlanItem.Picked(session("quiz", "27T14:30", "27T15:30", title = "Pub quiz"), PickState.Maybe)),
        ),
        repeats = listOf("28T10:00", "29T10:00", "30T10:00").map { session("yoga$it", it, it) },
    )

    @Test
    fun eventScreen_light() = capture(content)

    @Test
    @Config(qualifiers = "+night")
    fun eventScreen_dark() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h900dp-420dpi")
    fun eventScreen_compact360() = capture(workshop)

    @Test
    @Config(qualifiers = "de-w360dp-h2300dp-420dpi", fontScale = 2f)
    fun eventScreen_fontScale200() = capture(
        workshop.copy(
            session = talk,
            germanTexts = content.germanTexts,
            englishTexts = content.englishTexts,
            pick = PickState.WatchLater,
        ),
    )

    @Test
    @Config(qualifiers = "w800dp-h900dp-320dpi")
    fun eventScreen_widePane() = capture(workshop, onBack = null)

    private val moved = PlanChange.Moved(talk.id, talk.title, berlin("27T13:00"), berlin("27T13:40"), talk.start, talk.end, place = null)

    @Test
    fun eventScreen_moved() = capture(content.copy(change = UnseenChange(moved, oldRoom = null)))

    @Test
    fun eventScreen_changed_showsOldAndNew() {
        var uiState by mutableStateOf(content.copy(change = UnseenChange(moved, oldRoom = null)))
        composeRule.setContent { Screen(uiState) }
        composeRule.onNodeWithText("Sunday, December 27, 14:20 to 15:00").assertIsDisplayed()
        composeRule.onNodeWithText("Moved, was 13:00 to 13:40").assertIsDisplayed()

        val place = PlaceChange(SessionPlace(RoomId("dive"), null), SessionPlace(fork.id, null))
        val dive = Room(RoomId("dive"), "dive", Hall.B1, point = null)
        uiState = content.copy(change = UnseenChange(PlanChange.RoomChanged(talk.id, talk.title, place), dive))
        composeRule.onNodeWithText("fork · B7").assertIsDisplayed()
        composeRule.onNodeWithText("Other place, was dive · B1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+night")
    fun eventScreen_cancelled() = capture(content.copy(session = talk.copy(cancelled = true), colorMode = ColorMode.Track))

    @Test
    fun eventScreen_live() = capture(content.copy(media = MediaState.Live("https://streaming.media.ccc.de/40c3/fork")))

    @Test
    fun eventScreen_notFound() = capture(EventUiState.NotFound)

    @Test
    fun eventScreen_notSaved() = capture(content.copy(lastChange = PickChange.Failed(1, canUndo = true)))

    @Test
    fun eventScreen_neverLoaded() = capture(EventUiState.NotLoaded(SyncError.Offline, retrying = false))

    @Test
    fun eventScreen_neverLoaded_saysWhyAndOffersRetry() {
        var retries = 0
        var uiState by mutableStateOf<EventUiState>(EventUiState.NotLoaded(SyncError.Offline, retrying = false))
        composeRule.setContent { Screen(uiState, onRetry = { retries++ }) }
        composeRule.onNodeWithText("No connection").assertIsDisplayed()
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)

        uiState = EventUiState.Loading
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
    }

    @Test
    fun eventScreen_hub_opensInTheBrowserAndNotInThisApp() {
        show(content)

        composeRule.onNodeWithText("Open in the Hub").performScrollTo().performClick()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(talk.hubUrl, intent.dataString)
        assertNotNull(intent.selector)
    }

    @Test
    fun eventScreen_noBrowser_saysSo() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException("No app for $uri")
        }
        composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides noBrowser) { Screen(content) } }
        composeRule.onNodeWithText("Open in the Hub").performScrollTo().performClick()
        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
    }

    @Test
    fun eventScreen_noBrowserForLinkInText_saysSo() {
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException("No app for $uri")
        }
        composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides noBrowser) { Screen(content) } }
        composeRule.onNodeWithText("a small program", substring = true).performFirstLinkClick()
        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
    }

    @Test
    fun eventScreen_malformedLanguages_areLeftOut() {
        show(content.copy(session = talk.copy(languages = listOf("??", "de", ""), interpretation = listOf("??"))))

        composeRule.onNodeWithText("German").assertIsDisplayed()
        composeRule.onNodeWithText("Interpreted", substring = true).assertDoesNotExist()
    }

    @Test
    fun eventScreen_signLanguagePromised_saysSo() {
        val promise = "This talk will be interpreted into German Sign Language (DGS)."
        show(content.copy(session = talk.copy(description = LocalizedText(de = null, en = promise))))

        composeRule.onNodeWithText("Interpreted into German Sign Language, according to the description").assertIsDisplayed()
    }

    @Test
    fun eventScreen_change_offersUndo() {
        var undone = 0
        show(content.copy(lastChange = PickChange.Saved(1, PickState.Going)), onUndo = { undone++ })

        composeRule.onNodeWithText("Added to your plan").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
    }

    @Test
    fun eventScreen_picks_areToggles() {
        val picked = mutableListOf<PickState>()
        show(content, onPick = picked::add)

        composeRule.onNodeWithText("Going").assertIsOn().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText("Maybe").assertIsOff().performClick()
        composeRule.onNodeWithText("Watch later").assertIsOff().performClick()
        assertEquals(listOf(PickState.Going, PickState.Maybe, PickState.WatchLater), picked)
    }

    @Test
    fun eventScreen_watched_isAToggleBesideTheRecording() {
        var uiState by mutableStateOf<EventUiState>(content.copy(media = MediaState.Recorded("https://media.ccc.de/v/40c3-talk"), isWatched = false))
        composeRule.setContent { Screen(uiState) }

        composeRule.onNodeWithText("Watch recording").assertExists()
        composeRule.onNodeWithText("Watched").assertIsOff().assertHeightIsAtLeast(48.dp).performClick()
        uiState = content.copy(media = MediaState.RecordingPending, isWatched = true)
        composeRule.onNodeWithText("Watched").assertIsOn().performClick()
        assertEquals(listOf(true, false), watched)

        uiState = content
        composeRule.onNodeWithText("Watched").assertDoesNotExist()
    }

    @Test
    fun eventScreen_watched() = capture(content.copy(media = MediaState.Recorded("https://media.ccc.de/v/40c3-talk"), isWatched = true))

    @Test
    fun uiState_notRecorded_hidesWatchLater() {
        show(content.copy(session = talk.copy(recordingPlanned = false)))

        composeRule.onNodeWithText("Watch later").assertDoesNotExist()
        composeRule.onNodeWithText("Not recorded").assertIsDisplayed()
        composeRule.onNodeWithText("Will be recorded").assertDoesNotExist()
    }

    @Test
    fun eventScreen_recordingPlanned_saysSo() {
        show(content)

        composeRule.onNodeWithText("Will be recorded").assertIsDisplayed()
    }

    @Test
    fun eventScreen_place_isSpokenWithAComma() {
        show(content)

        composeRule.onNodeWithContentDescription("fork, B7").assertIsDisplayed()
    }

    @Test
    fun eventScreen_live_showsStreamButton() {
        val page = "https://streaming.media.ccc.de/40c3/fork"
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) { Screen(content.copy(media = MediaState.Live(page))) }
        }

        composeRule.onNodeWithText("Watch stream").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(page), opened)
        composeRule.onNodeWithText("Stream from", substring = true).assertDoesNotExist()
    }

    @Test
    fun eventScreen_beforeAndAfter_saysWhatIsToCome() {
        var uiState by mutableStateOf(content)
        composeRule.setContent { Screen(uiState) }
        composeRule.onNodeWithText("Stream from 14:20").assertIsDisplayed()
        composeRule.onNodeWithText("Will be recorded").assertIsDisplayed()

        uiState = content.copy(media = MediaState.RecordingPending)
        composeRule.onNodeWithText("Recording to follow").assertIsDisplayed()
        composeRule.onNodeWithText("Will be recorded").assertDoesNotExist()

        uiState = content.copy(media = MediaState.Recorded("https://media.ccc.de/v/40c3-talk"))
        composeRule.onNodeWithText("Watch recording").assertIsDisplayed()
        composeRule.onNodeWithText("Recording", substring = true).assertDoesNotExist()
    }

    @Test
    fun eventScreen_workshopWithoutRecording_saysNothing() {
        show(workshop)

        composeRule.onNodeWithText("Not recorded").assertDoesNotExist()
        composeRule.onNodeWithText("Will be recorded").assertDoesNotExist()
    }

    @Test
    fun eventScreen_recordingNoLongerPlanned_keepsTheActivePick() {
        show(content.copy(session = talk.copy(recordingPlanned = false), pick = PickState.WatchLater))

        composeRule.onNodeWithText("Watch later").assertIsOn()
    }

    @Test
    fun eventScreen_cancelledPick_canOnlyBeRemoved() {
        show(content.copy(session = talk.copy(cancelled = true)))

        composeRule.onNodeWithText("This event is cancelled").assertIsDisplayed()
        composeRule.onNodeWithText("Maybe").assertDoesNotExist()
        composeRule.onNodeWithText("Going").assertIsOn()
    }

    @Test
    fun eventScreen_cancelledWithoutPick_offersNoActions() {
        show(content.copy(session = talk.copy(cancelled = true), pick = null))

        composeRule.onNodeWithText("Going").assertDoesNotExist()
    }

    @Test
    fun eventScreen_overlap_opensTheOtherSession() {
        val opened = mutableListOf<SessionId>()
        show(workshop, onOpenSession = opened::add)

        composeRule.onNodeWithText("Celestial navigation", substring = true).performScrollTo().performClick()
        composeRule.onNodeWithText("Dinner", substring = true).assertHasNoClickAction()
        composeRule.onNodeWithText("Pub quiz", substring = true).performScrollTo().performClick()

        assertEquals(listOf(SessionId("talk"), SessionId("quiz")), opened)
    }

    @Test
    fun eventScreen_overlaps_setTheMaybeApart() {
        show(content.copy(overlaps = PlanOverlaps(certain = emptyList(), possible = workshop.overlaps.possible)))
        composeRule.onNodeWithText("Marked as maybe for the same time").assertExists()
        composeRule.onNodeWithText("Overlaps with your plan").assertDoesNotExist()
    }

    @Test
    fun eventScreen_repeat_opensIt() {
        val opened = mutableListOf<SessionId>()
        show(workshop, onOpenSession = opened::add)

        composeRule.onNodeWithText("Tue 10:00").performScrollTo().performClick()
        assertEquals(listOf(SessionId("yoga29T10:00")), opened)
    }

    @Test
    fun eventScreen_withoutBack_showsNoArrow() {
        show(content, onBack = null)

        composeRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeRule.onNode(isHeading()).assertIsDisplayed()
    }

    @Test
    fun eventScreen_share_isAboutTheEvent() {
        val shared = mutableListOf<EventUiState.Content>()
        show(content, onShare = { shared += it })
        composeRule.onNodeWithContentDescription("Share").performClick()

        assertEquals(listOf(content), shared)
    }

    @Test
    fun eventScreen_knownOnlyFromThePlan_hasPlaceButNoLink() {
        val planned = talk.copy(roomId = null, locationText = "Hall 3, next to the stairs", hubUrl = "")
        show(content.copy(session = planned, room = null))

        composeRule.onNodeWithText("Hall 3, next to the stairs").assertIsDisplayed()
        composeRule.onNodeWithText("Open in the Hub").assertDoesNotExist()
    }

    @Test
    fun eventScreen_otherLanguage_isMarkedForTheScreenReader() {
        show(workshop)

        val text = composeRule.onNodeWithText("Bringt eine Matte mit.").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)!!.single()
        assertEquals(listOf("de"), text.spanStyles.mapNotNull { it.item.localeList?.single()?.language })
    }

    @Test
    @Config(qualifiers = "w411dp-h500dp-420dpi")
    fun eventScreen_restored_keepsTheScrollPosition() {
        val restoration = StateRestorationTester(composeRule)
        var uiState by mutableStateOf<EventUiState>(content)
        restoration.setContent { Screen(uiState) }
        composeRule.onNodeWithText("Open in the Hub").performScrollTo()
        val before = scrollPosition()

        uiState = EventUiState.Loading
        restoration.emulateSavedInstanceStateRestore()
        uiState = content
        composeRule.waitForIdle()

        assertEquals(before, scrollPosition(), 1f)
    }

    private fun scrollPosition() = composeRule.onNode(hasScrollAction()).fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].value()

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(uiState: EventUiState, onBack: (() -> Unit)? = {}) {
        show(uiState, onBack = onBack)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }

    @Test
    @Config(qualifiers = "+de")
    fun eventScreen_way_isAskedForWithItsPlaceAndStart() {
        val asked = mutableListOf<Way>()
        composeRule.setContent { CompositionLocalProvider(LocalShowWay provides { asked += it }) { Screen(content) } }

        composeRule.onNodeWithContentDescription("Weg zeigen").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf(Way("fork", talk.start)), asked)
    }

    @Test
    fun eventScreen_placeNobodyKnows_hasNoWay() {
        show(content.copy(session = talk.copy(roomId = null, locationText = "Hall 3, next to the stairs"), room = null))

        composeRule.onNodeWithContentDescription("Show the way").assertDoesNotExist()
    }

    private fun show(
        uiState: EventUiState,
        onPick: (PickState) -> Unit = {},
        onUndo: () -> Unit = {},
        onOpenSession: (SessionId) -> Unit = {},
        onShare: (EventUiState.Content) -> Unit = {},
        onBack: (() -> Unit)? = {},
    ) = composeRule.setContent { Screen(uiState, onPick, onUndo, onOpenSession, onShare, onBack) }

    @Composable
    private fun Screen(
        uiState: EventUiState,
        onPick: (PickState) -> Unit = {},
        onUndo: () -> Unit = {},
        onOpenSession: (SessionId) -> Unit = {},
        onShare: (EventUiState.Content) -> Unit = {},
        onBack: (() -> Unit)? = {},
        onRetry: () -> Unit = {},
    ) = TaktfahrplanTheme {
        EventScreen(uiState, onRetry, onPick, onSetWatched = { watched += it }, onUndo, onChangeShown = {}, onOpenSession, onShare, onBack)
    }
}
