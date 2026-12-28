package app.taktfahrplan.feature.plan

import android.content.Intent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextLayoutResult
import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlaceChange
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.plannedDays
import app.taktfahrplan.core.testing.startShareProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2000dp-420dpi")
class PlanScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<Any?>()

    private val over = talk("over", "27T11:00", "27T11:40", "End-to-End Encryption is not the End of the Story")
        .copy(speakers = listOf("Alice"))
    private val next = talk("next", "27T14:20", "27T15:00", "Celestial navigation with lots of math")
        .copy(speakers = listOf("Trammell Hudson"), recordingPlanned = false)
    private val fab = talk("fab", "27T15:40", "27T16:20", "Building Open Chips in a Closed Fab")
        .copy(speakers = listOf("Alice", "Bob", "Carol from the chip lab", "Dave from the other chip lab"))
    private val quantum = session("quantum", "27T16:10", "27T17:00", title = "Calculating on Real Quantum Computers").copy(roomId = lab.id)
    private val yoga = session("yoga", "27T19:00", "27T20:00", title = "Yoga")
    private val lego = session("lego", "27T19:10", "27T20:10", SessionKind.Community, "Building with Lego")
    private val film = talk("film", "27T19:30", "27T20:30", "A SpaceX Odyssey")
        .copy(speakers = listOf("Carol"), track = Track.Hardware)
    private val gone = session("gone", "27T21:00", "27T22:00", SessionKind.Community, "CDC Assemblies Intro").copy(cancelled = true)
    private val fits = talk("fits", "27T12:30", "27T13:30", "Hacking washing machines").copy(recordingPlanned = false)
    private val later = talk("later", "29T11:00", "29T12:00", "Lessons learned")
    private val yogaTomorrow = session("yoga2", "28T10:00", "28T11:00", title = "Yoga")
    private val dinner = PlanItem.Own(1, "Dinner with the crew", berlin("27T17:10"), berlin("27T18:00"), fork.id)
    private val club = session("club", "27T20:35", "27T20:55", SessionKind.SelfOrganized, "Chess club").copy(roomId = lab.id)

    private val rooms = listOf(fork, lab)
    private val media = Media(emptyMap(), null, mapOf(over.id to "https://media.ccc.de/v/40c3-over"))
    private val picks = mapOf(
        over to PickState.Going,
        next to PickState.Going,
        fab to PickState.Going,
        quantum to PickState.Maybe,
        yoga to PickState.Maybe,
        lego to PickState.Going,
        film to PickState.Going,
        club to PickState.Going,
        gone to PickState.Going,
        later to PickState.WatchLater,
    )
    private val content = contentOf(picks, listOf(dinner))
    private val neverLoaded = contentOf(emptyMap(), emptyList())
        .copy(openCount = 0, noSchedule = NoSchedule.Failed(SyncError.Offline, retrying = false))

    private val ownNeverLoaded = contentOf(emptyMap(), listOf(dinner)).copy(openCount = 0, noSchedule = neverLoaded.noSchedule)

    @Test
    fun planScreen_light() = capture(content)

    @Test
    @Config(qualifiers = "+night")
    fun planScreen_dark() = capture(content)

    @Test
    @Config(qualifiers = "de-w360dp-h4400dp-420dpi", fontScale = 2f)
    fun planScreen_fontScale200() = capture(content)

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-420dpi")
    fun planScreen_empty() = capture(contentOf(emptyMap(), emptyList()))

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-420dpi")
    fun planScreen_neverLoaded_german() = capture(neverLoaded)

    @Test
    fun planScreen_neverLoaded_offersRetryAndOwnEntries() {
        show(neverLoaded)

        composeRule.onNodeWithText("No connection").assertIsDisplayed()
        composeRule.onNodeWithText("Nothing planned for this day.").assertDoesNotExist()
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(listOf<Any?>("retry"), events)
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").assertIsDisplayed()
    }

    @Test
    fun planScreen_loading_saysSo() {
        show(PlanUiState.Loading)

        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
    }

    @Test
    fun planScreen_firstScheduleLoads_offersOwnEntries() {
        show(neverLoaded.copy(noSchedule = NoSchedule.Loading))

        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Title").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-420dpi")
    fun planScreen_ownEntriesNeverLoaded_german() = capture(ownNeverLoaded)

    @Test
    fun planScreen_ownEntriesNeverLoaded_sayWhyAndOfferRetry() {
        show(ownNeverLoaded)

        composeRule.onNodeWithText(dinner.title).assertIsDisplayed()
        composeRule.onNodeWithText("No connection").assertIsDisplayed()
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(listOf<Any?>("retry"), events)
    }

    @Test
    @Config(qualifiers = "w411dp-h500dp-420dpi")
    fun gapSheet_light() {
        composeRule.setContent {
            TaktfahrplanTheme {
                Surface {
                    GapSheetContent(
                        firstGap(), ColorMode.Kind,
                        onSetPick = { _, _ -> },
                        onTurnDown = {},
                        onGestureKnown = {},
                        onOpenSession = {},
                    )
                }
            }
        }
        composeRule.capture()
    }

    @Test
    fun planScreen_tiles_leadToTheirPlaces() {
        show(content)

        composeRule.onNodeWithContentDescription("Plan, 2 open events").performClick()
        assertEquals(listOf<Any?>(CongressDay.Day1), events)
        composeRule.onNodeWithContentDescription("2 conflicts").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h500dp-420dpi")
    fun planScreen_conflictTile_scrollsThere() {
        show(content)
        scrollToTop()

        composeRule.onNodeWithContentDescription("2 conflicts").performClick()
        composeRule.onNodeWithText(fab.title).assertIsDisplayed()
    }

    /** Without a touch. Its ripple fades in real time, whatever the clock of the test says, and would be in a picture. */
    private fun showWatchLater(name: String = "Watch later") =
        composeRule.onNodeWithContentDescription(name, substring = true).performSemanticsAction(SemanticsActions.OnClick)

    @Test
    fun planScreen_watchLater_isATabBesideTheDays() {
        show(content)
        composeRule.onNodeWithText(later.title).assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Watch later, 2 events").assertIsNotSelected().performClick()

        composeRule.onNodeWithContentDescription("Watch later, 2 events").assertIsSelected()
        composeRule.onNodeWithText(later.title).assertIsDisplayed()
        composeRule.onNodeWithText(fab.title).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Share day").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Sunday, December 27", substring = true).assertIsNotSelected().performClick()
        assertEquals(listOf<Any?>(CongressDay.Day1), events)
        composeRule.onNodeWithText(fab.title).assertExists()
    }

    @Test
    fun planScreen_nothingToWatchLater_saysWhatComesThere() {
        show(contentOf(emptyMap(), emptyList()))
        showWatchLater()

        composeRule.onNodeWithText("Nothing here yet", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-420dpi")
    fun planScreen_watchLater_germanDark() = capture(content) { showWatchLater("Nachschauen") }

    @Test
    @Config(qualifiers = "de-w320dp-h700dp-320dpi", fontScale = 2f)
    fun planScreen_watchLater_smallPhoneFontScale200() = capture(content) { showWatchLater("Nachschauen") }

    /** Two that are watched and one that waits for its recording. */
    private val watched = contentOf(picks + (fits to PickState.WatchLater), listOf(dinner)).run {
        val early = WatchLaterEvent(PlannedEvent(yogaTomorrow, fork, PickState.WatchLater), MediaState.RecordingPending, isWatched = true)
        copy(watchLater = watchLater.map { if (it.event.session.id == over.id) it.copy(isWatched = true) else it } + early)
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun planScreen_watched_german() = capture(watched) { showWatchLater("Nachschauen") }

    @Test
    @Config(qualifiers = "de-w360dp-h1800dp-night-420dpi", fontScale = 2f)
    fun planScreen_watched_fontScale200_dark() = capture(watched) { showWatchLater("Nachschauen") }

    @Test
    fun planScreen_watchedButton_marksOnlyWhatHasBegun() {
        show(content)
        showWatchLater()

        composeRule.onNodeWithContentDescription("Watched, ${later.title}").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Watched, ${over.title}").assertIsOff().assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf<Any?>(over.id to true), events)
    }

    @Test
    fun planScreen_watched_isBelowTheOthersAndNotCounted() {
        show(watched)
        showWatchLater()

        composeRule.onNodeWithContentDescription("Watch later, 2 events").assertIsSelected()
        fun top(text: String) = composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top(later.title) < top("Watched (2)"))
        assertTrue(top("Watched (2)") < top(over.title))
        composeRule.onNodeWithContentDescription("Watch recording, ${over.title}").assertExists()

        composeRule.onNodeWithContentDescription("Watched, ${over.title}").assertIsOn().performClick()
        assertEquals(listOf<Any?>(over.id to false), events)
    }

    @Test
    @Config(qualifiers = "w360dp-h2000dp-420dpi")
    fun planScreen_watchLaterButtons_areInOneLineInEveryLanguage() {
        var language by mutableStateOf("en")
        var state by mutableStateOf<MediaState>(MediaState.None)
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) {
                Screen(content.copy(watchLater = content.watchLater.map { it.copy(media = state) }))
            }
        }
        composeRule.onNodeWithContentDescription("Watch later, 2 events").performClick()

        val states = listOf(MediaState.Recorded("https://media.ccc.de/v/40c3-over"), MediaState.Live("https://streaming.media.ccc.de/40c3/fork"))
        for ((it, media) in listOf("en", "de", "es", "fr", "it", "nl", "pl").flatMap { states.map { state -> it to state } }) {
            language = it
            state = media
            composeRule.waitForIdle()
            val tops = composeRule.onAllNodes(hasContentDescription(", ${over.title}", substring = true))
                .fetchSemanticsNodes().map { node -> node.boundsInRoot.top }
            assertEquals("$it $media $tops", 2 to 1, tops.size to tops.distinct().size)
        }
    }

    /** The first row on the screen moves to the end and back, and the list does not go there with it. */
    @Test
    @Config(qualifiers = "w411dp-h700dp-420dpi")
    fun planScreen_firstRowWatchedAndUndone_listStaysInPlace() {
        val sessions = (10..29).map { talk("t$it", "27T09:00", "27T10:00", "Talk $it") }
        fun state(vararg watched: Int) = content.copy(
            watchLater = sessions.mapIndexed { index, it ->
                WatchLaterEvent(PlannedEvent(it, fork, PickState.WatchLater), MediaState.RecordingPending, isWatched = index in watched)
            },
            changes = emptyList(),
        )
        var uiState by mutableStateOf<PlanUiState>(state())
        composeRule.setContent { Screen(uiState) }
        composeRule.onNodeWithContentDescription("Watch later, 20 events").performClick()
        fun top(title: String) = composeRule.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
        val first = top("Talk 10")

        uiState = state(0)
        composeRule.waitForIdle()
        assertEquals(first, top("Talk 11"), 1f)

        uiState = state()
        composeRule.waitForIdle()
        assertEquals(first, top("Talk 10"), 1f)

        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        val scrolled = top("Talk 15")
        uiState = state(5)
        composeRule.waitForIdle()
        assertEquals(scrolled, top("Talk 16"), 1f)
    }

    @Test
    fun planScreen_watchedTitle_foldsAndOpens() {
        show(watched)
        showWatchLater()
        val title = composeRule.onNodeWithText("Watched (2)")

        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)).performClick()
        composeRule.onNodeWithText(over.title).assertDoesNotExist()
        composeRule.onNodeWithText(later.title).assertExists()

        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performClick()
        composeRule.onNodeWithText(over.title).assertExists()
    }

    /** The lecture was earlier and in another room, and one entry is cancelled. */
    private val changed = run {
        val place = PlaceChange(SessionPlace(lab.id, null), SessionPlace(fork.id, null))
        val moved = PlanChange.Moved(next.id, next.title, berlin("27T13:00"), berlin("27T13:40"), next.start, next.end, place)
        val news = listOf(
            PlannedEvent(next, fork, PickState.Going, UnseenChange(moved, lab)),
            PlannedEvent(gone, fork, PickState.Going, UnseenChange(PlanChange.Cancelled(gone.id, gone.title), null)),
        )
        content.copy(
            changes = news,
            rows = content.rows.map { row ->
                if (row is PlanRow.Entry && row.key == next.id.value) PlanRow.Entry(row.entry.copy(change = news.first().change)) else row
            },
        )
    }

    @Test
    @Config(qualifiers = "de-w411dp-h900dp-420dpi")
    fun planScreen_changes() = capture(changed)

    @Test
    fun planScreen_newTitle_isToldWithTheOldOne() {
        val news = changed.changes.first().change?.copy(oldTitle = "Old one")
        val renamed = UnseenChange(PlanChange.Renamed(gone.id, gone.title), null, oldTitle = "Old two")
        show(
            changed.copy(
                changes = listOf(changed.changes.first().copy(change = news), PlannedEvent(gone, fork, PickState.Going, renamed)),
                rows = emptyList(),
            ),
        )

        composeRule.onNodeWithText("Old one").assertExists()
        composeRule.onNodeWithText("Now called “${next.title}”").assertExists()
        composeRule.onNodeWithText("Old two").assertExists()
        composeRule.onNodeWithText("Now called “${gone.title}”").assertExists()
        composeRule.onNodeWithText("Cancelled").assertDoesNotExist()
    }

    @Test
    fun planScreen_enteredAgain_isALineAndNoCancellation() {
        val news = listOf(
            changed.changes.first().run { copy(change = change?.copy(isEnteredAgain = true)) },
            PlannedEvent(gone, fork, PickState.Maybe, UnseenChange(PlanChange.EnteredAgain(gone.id, gone.title), null, isEnteredAgain = true)),
        )
        show(changed.copy(changes = news, rows = emptyList()))

        composeRule.onAllNodesWithText("Entered again by the host").assertCountEquals(2)
        composeRule.onNodeWithText("Cancelled").assertDoesNotExist()
    }

    @Test
    fun planScreen_changes_areReadAndOpened() {
        show(changed)
        composeRule.onNodeWithText("2 changes in your plan").assertIsDisplayed()
        composeRule.onAllNodesWithText("Moved, was 13:00 to 13:40, Quantum Lab · B1").assertCountEquals(2)

        composeRule.onAllNodesWithText(next.title)[0].performClick()
        composeRule.onNodeWithText("Got it").performClick()
        assertEquals(listOf<Any?>(next.id, changed.changes.map { it.change }), events)
    }

    @Test
    @Config(qualifiers = "w411dp-h500dp-420dpi")
    fun planScreen_changes_comeBeforeTheCurrentTime() {
        show(changed)

        composeRule.onNodeWithText("2 changes in your plan").assertIsDisplayed()
    }

    @Test
    fun planScreen_watchLater_opensRecording() {
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides browser) { Screen(content) } }
        showWatchLater()

        composeRule.onNodeWithContentDescription("Watch recording, ${over.title}").performScrollTo().performClick()
        assertEquals(listOf("https://media.ccc.de/v/40c3-over"), opened)
    }

    @Test
    fun planScreen_watchLater_offersTheStreamShortlyBeforeTheStart() {
        val soon = MediaState.StreamFrom(later.start, "https://streaming.media.ccc.de/40c3/fork")
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        val about = content.copy(watchLater = content.watchLater.map { if (it.event.session.id == later.id) it.copy(media = soon) else it })
        composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides browser) { Screen(about) } }
        showWatchLater()

        composeRule.onNodeWithContentDescription("Watch stream, ${later.title}").performScrollTo().performClick()
        assertEquals(listOf(soon.url), opened)
    }

    @Test
    fun planScreen_watchLaterStar_opensTheMenuAndChangesNothing() {
        show(content)
        showWatchLater()
        composeRule.onNodeWithContentDescription("Plan “${over.title}”").performScrollTo().performClick()
        assertTrue(events.isEmpty())

        // A conflict has a button with the same text.
        composeRule.onNode(hasText("Remove from plan") and isSelectable()).performClick()
        assertEquals(listOf<Any?>(over to null), events)
    }

    @Test
    fun planScreen_noBrowser_saysSo() {
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException("No app for $uri")
        }
        composeRule.setContent { CompositionLocalProvider(LocalUriHandler provides noBrowser) { Screen(content) } }
        showWatchLater()

        composeRule.onNodeWithContentDescription("Watch recording, ${over.title}").performScrollTo().performClick()
        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
    }

    @Test
    fun planScreen_nothingToDo_disablesTiles() {
        show(contentOf(emptyMap(), emptyList()))

        composeRule.onNodeWithContentDescription("0 conflicts").assertIsNotEnabled()
    }

    @Test
    fun planScreen_emptyDay_leadsToTheShortlist() {
        show(contentOf(emptyMap(), emptyList()))

        composeRule.onNode(hasText("Plan") and hasClickAction()).performClick()
        assertEquals(listOf<Any?>(CongressDay.Day1), events)
    }

    @Test
    fun planScreen_emptyDay_leadsToTheImport() {
        val empty = contentOf(emptyMap(), emptyList())
        show(empty)
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()
        // A day that is over keeps the way to it, as favourites are of all days.
        composeRule.runOnIdle { state = empty.copy(openCount = 0) }
        composeRule.onNodeWithText("Import events").performScrollTo().performClick()

        assertEquals(listOf<Any?>("import", "import"), events)
    }

    @Test
    fun planScreen_card_opensAndSaysItsTime() {
        show(content)

        composeRule.onNodeWithText(next.title).assert(hasStateDescription("14:20 to 15:00")).performClick()
        assertEquals(listOf<Any?>(next.id), events)
    }

    @Test
    fun planScreen_card_namesTheSpeakersOnOneLine() {
        show(content)

        composeRule.onNodeWithText(next.title).assert(hasText("Trammell Hudson"))
        val names = "Alice, Bob, Carol from the chip lab, Dave from the other chip lab"
        composeRule.onNodeWithText(fab.title).assert(hasText(names))
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(names, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout -> assertTrue(getLayout(layouts)) }
        assertEquals(1, layouts.single().lineCount)
        assertTrue(layouts.single().isLineEllipsized(0))
    }

    @Test
    fun planScreen_cards_areYellowIfTheyAreMine() = assertCardColours()

    @Test
    @Config(qualifiers = "+night")
    fun planScreen_cardsInTheDark_areYellowIfTheyAreMine() = assertCardColours()

    private fun assertCardColours() {
        var plan = Color.Unspecified
        lateinit var scheme: ColorScheme
        composeRule.setContent {
            TaktfahrplanTheme {
                plan = TaktfahrplanTheme.colors.plan
                scheme = MaterialTheme.colorScheme
                Screen(content)
            }
        }

        listOf(next.title, fab.title, dinner.title, lego.title, club.title).forEach { assertEquals(it, plan.toArgb(), colourOf(it)) }
        listOf(quantum.title, yoga.title).forEach { assertEquals(it, scheme.surface.toArgb(), colourOf(it)) }
        assertEquals(lerp(plan, scheme.surface, 0.6f).toArgb(), colourOf(over.title))
        assertEquals(scheme.surfaceContainer.toArgb(), colourOf(gone.title))
    }

    /** Of the card, where nothing is written. */
    private fun colourOf(title: String): Int {
        val card = composeRule.onAllNodes(hasText(title) and hasClickAction()).onFirst().captureToImage()
        return card.toPixelMap()[card.width / 2, 8].toArgb()
    }

    @Test
    fun planScreen_nextEvent_isTheOnlyOneWithTheTimeUntilThen() {
        show(content)

        composeRule.onAllNodes(hasContentDescription("Starts in 2 hours, 20 minutes", substring = true), useUnmergedTree = true)
            .assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "w800dp-h2000dp-240dpi")
    fun planScreen_nextEventOverlaps_standsAboveTheOther() {
        show(contentOf(mapOf(fab to PickState.Going, quantum to PickState.Maybe), emptyList()))

        val first = composeRule.onNodeWithText(fab.title).getUnclippedBoundsInRoot()
        val second = composeRule.onNodeWithText(quantum.title).getUnclippedBoundsInRoot()
        assertTrue("$first $second", first.bottom <= second.top)
    }

    @Test
    fun planScreen_cancelledCard_canBeRemoved() {
        show(content)

        composeRule.onNodeWithText("Remove from plan").performClick()
        assertEquals(listOf<Any?>(gone.id), events)
    }

    @Test
    fun planScreen_tooLittleTimeToWalk_saysSo() {
        show(content)

        composeRule.onNodeWithText("9\u00A0min walk to fork · B7").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("9 minutes walk to fork, B7").assertIsDisplayed()
        composeRule.onNodeWithText("9\u00A0min walk, you only have 5 min").assertIsDisplayed()
    }

    private val estimatedWalk = content.rows.firstNotNullOf { it as? PlanRow.Walk }.copy(minutes = 9, isEstimate = true, isOver = false)

    @Test
    fun planScreen_estimatedWalk_saysThatItIsOne() {
        show(
            content.copy(
                rows = listOf(
                    estimatedWalk.copy(to = null, available = null, key = "one"),
                    estimatedWalk.copy(to = lab, available = null, key = "two"),
                    estimatedWalk.copy(to = lab, available = 5, key = "three"),
                ),
            ),
        )

        composeRule.onNodeWithText("about 9\u00A0min walk").assertIsDisplayed()
        composeRule.onNodeWithText("about 9\u00A0min walk to Hall B1").assertIsDisplayed()
        composeRule.onNodeWithText("about 9\u00A0min walk, you only have 5 min").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+de")
    fun planScreen_estimatedWalkInGerman_saysThatItIsOne() {
        show(content.copy(rows = listOf(estimatedWalk.copy(to = null, available = null))))

        composeRule.onNodeWithText("etwa 9\u00A0min Weg").assertIsDisplayed()
    }

    @Test
    fun planScreen_dayWithPicks_canImportMore() {
        show(content)

        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Import events").performClick()
        composeRule.onNodeWithText("Import events").assertDoesNotExist()
        assertEquals(listOf<Any?>("import"), events)
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only way to capture a menu
    @Test
    @Config(qualifiers = "de-w411dp-h900dp-night-420dpi")
    fun planScreen_addMenu_germanDark() {
        show(content)
        composeRule.onNodeWithContentDescription("Hinzufügen").performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithText("Eigenen Eintrag hinzufügen").assertIsDisplayed()
        captureScreenRoboImage()
    }

    @Test
    fun planScreen_overlap_isOnlyAWarning() {
        show(content)

        composeRule.onAllNodes(hasText("These overlap")).assertCountEquals(2)
        composeRule.onNodeWithText("Apply").assertDoesNotExist()
    }

    @Test
    fun planScreen_overlapIsOver_warnsNoMore() {
        val conflict = content.rows.filterIsInstance<PlanRow.Conflict>().first()
        show(content.copy(rows = listOf(conflict.copy(isAhead = false))))

        composeRule.onNodeWithText("These overlap").assertDoesNotExist()
    }

    @Test
    fun planScreen_places_areSpokenWithAComma() {
        show(content)
        scrollToTop()

        composeRule.onAllNodes(hasContentDescription("fork, B7", substring = true)).onFirst().assertExists()
        composeRule.onAllNodes(hasContentDescription(" · ", substring = true)).assertCountEquals(0)
    }

    @Test
    fun planScreen_gap_opensWhatFitsAndPicksIt() {
        show(content)
        composeRule.onAllNodes(hasText("No event fits")).assertCountEquals(2)

        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Plan “${fits.title}”").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(fits to PickState.Going), events)
        composeRule.onNodeWithText(fits.title).assertDoesNotExist()
    }

    @Test
    fun planScreen_gapDraggedWhileItCloses_keepsTheChoice() {
        show(content)
        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Plan “${fits.title}”").performClick()
        // Less than half of the way out.
        composeRule.mainClock.advanceTimeBy(32)
        composeRule.onNodeWithContentDescription("Drag handle").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -40f)) }
            up()
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(fits to PickState.Going), events)
        composeRule.onNodeWithText(fits.title).assertDoesNotExist()
    }

    /** The second tap holds on to the sheet, which is on its way out. */
    @Test
    fun planScreen_gapTappedTwice_choosesOnce() {
        show(content)
        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        repeat(2) { composeRule.onNodeWithContentDescription("Plan “${fits.title}”").performClick() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(fits to PickState.Going), events)
        composeRule.onNodeWithText(fits.title).assertDoesNotExist()
    }

    @Test
    fun planScreen_gap_offersEveryChoiceAndTheSwipes() {
        show(content)
        listOf<TouchInjectionScope.() -> Unit>({ swipeLeft() }, { swipeRight() }).forEach { swipe ->
            composeRule.onNodeWithText("1 event fits").performClick()
            composeRule.onNodeWithText(fits.title).performTouchInput(swipe)
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).performTouchInput { longClick() }
        composeRule.onNodeWithText("No").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(fits to PickState.Maybe, fits to PickState.Going, fits), events)
        assertEquals(3, timesKnown)
    }

    @Test
    fun planScreen_gapMenu_sharesTheEvent() {
        RuntimeEnvironment.getApplication().startShareProvider()
        show(content)
        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).performTouchInput { longClick() }
        composeRule.onNodeWithText("Share").performClick()

        val app = shadowOf(RuntimeEnvironment.getApplication())
        composeRule.waitUntil(10_000) { app.peekNextStartedActivity() != null }
        val message = app.nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals(fits.title, message?.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue(events.isEmpty())
    }

    @Test
    fun planScreen_planFromANewerApp_offersNothingThatCannotBeSaved() {
        show(contentOf(emptyMap(), emptyList()).copy(isPlanFromNewerApp = true))

        composeRule.onNodeWithText("Your plan comes from a newer version of the app. Update the app to see it again.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add").assertDoesNotExist()
        composeRule.onNodeWithText("Plan").assertDoesNotExist()
        composeRule.capture()
    }

    @Test
    fun planScreen_openGapIsFilledElsewhere_staysClosedWhenThatIsUndone() {
        show(content)
        composeRule.onNodeWithText("1 event fits").performClick()
        composeRule.onNodeWithText(fits.title).assertIsDisplayed()

        composeRule.runOnIdle { state = content.copy(rows = content.rows.filter { it !is PlanRow.Gap }) }
        composeRule.onNodeWithText(fits.title).assertDoesNotExist()
        composeRule.runOnIdle { state = content }

        composeRule.onNodeWithText("1 event fits").assertIsDisplayed()
        composeRule.onNodeWithText(fits.title).assertDoesNotExist()
    }

    @Test
    fun planScreen_ownEntry_isAddedAfterFixingWhatIsWrong() {
        show(content)

        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Save").performScrollTo().performClick()
        composeRule.onNodeWithText("Enter a title.").assertExists()
        composeRule.onNodeWithText("Title").performTextInput("Shift")
        composeRule.onNodeWithText("Duration in minutes").performTextReplacement("3")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.onNodeWithText("Enter 5 to 720 minutes.").assertExists()
        assertTrue(events.isEmpty())

        composeRule.onNodeWithText("Duration in minutes").performTextReplacement("90")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<Any?>(PlanItem.Own(0, "Shift", berlin("27T12:00"), berlin("27T13:30"))), events)
    }

    @Test
    fun planScreen_ownEntry_isChangedAndDeleted() {
        show(content)

        composeRule.onNodeWithText(dinner.title).performClick()
        composeRule.onNode(hasText("Edit entry") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Place").performClick()
        composeRule.onNode(hasText("No place") and hasAnyAncestor(isPopup())).performClick()
        composeRule.onNodeWithText("Save").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<Any?>(dinner.copy(roomId = null)), events)

        composeRule.onNodeWithText(dinner.title).performClick()
        composeRule.onNodeWithText("Delete").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1L, events.last())
    }

    @Test
    fun planScreen_ownEntry_isChangedWhileTheDayTurns() {
        show(content)
        composeRule.onNodeWithText(dinner.title).performClick()

        composeRule.runOnIdle { state = content.copy(day = CongressDay.Day2, rows = emptyList()) }
        composeRule.onNode(hasText("Edit entry") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Duration in minutes").performTextReplacement("90")
        composeRule.onNodeWithText("Save").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(dinner.copy(end = berlin("27T18:40"))), events)
    }

    @Test
    fun planScreen_otherDay_isSelected() {
        show(content)

        composeRule.onNodeWithContentDescription("Monday, December 28").performClick()
        assertEquals(listOf<Any?>(CongressDay.Day2), events)
    }

    @Test
    fun planScreen_edited_offersUndo() {
        show(content.copy(lastChange = PickChange.Edited(1, PlanEdit.OwnSaved)))

        composeRule.onNodeWithText("Entry saved").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<Any?>("undo"), events)
    }

    @Test
    @Config(qualifiers = "w411dp-h500dp-420dpi")
    fun planScreen_today_showsNowOnceAndThenKeepsThePosition() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen(content) }
        composeRule.onNodeWithContentDescription("Now, 12:00").assertIsDisplayed()

        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(dinner.title))
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(dinner.title).assertIsDisplayed()
    }

    @Test
    fun planScreen_ownEntrySheet_survivesProcessDeath() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen(content) }
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("Add own entry").performClick()
        composeRule.onNodeWithText("Title").performTextInput("Shift")
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Shift").assertExists()
    }

    private var timesKnown = 0
    private var state by mutableStateOf<PlanUiState>(PlanUiState.Loading)

    private fun show(uiState: PlanUiState) {
        state = uiState
        composeRule.setContent { Screen(state) }
    }

    private fun capture(uiState: PlanUiState, before: () -> Unit = {}) {
        show(uiState)
        before()
        scrollToTop()
        composeRule.capture()
    }

    private fun scrollToTop() {
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
    }

    @Composable
    private fun Screen(uiState: PlanUiState) = TaktfahrplanTheme {
        PlanScreen(
            uiState = uiState,
            onRetry = { events += "retry" },
            onSelectDay = events::add,
            onSetPick = { session, pick -> events += session to pick },
            onSetWatched = { id, isWatched -> events += id to isWatched },
            onTurnDown = events::add,
            onGestureKnown = { timesKnown++ },
            onRemovePick = events::add,
            onSaveOwn = events::add,
            onDeleteOwn = events::add,
            onUndo = { events += "undo" },
            onChangeShown = {},
            onChangesSeen = events::add,
            onOpenSession = events::add,
            onOpenShortlist = events::add,
            onOpenSettings = {},
            onImport = { events += "import" },
        )
    }

    private fun firstGap() = content.rows.firstNotNullOf { it as? PlanRow.Gap }

    /** As the view model does it at noon. */
    private fun contentOf(picks: Map<Session, PickState>, own: List<PlanItem.Own>): PlanUiState.Content {
        val now = berlin("27T12:00")
        val sessions = picks.keys + fits + yogaTomorrow + talk("open", "27T23:00", "27T23:30", "Late talk")
        val plan = Plan(
            picks = picks.entries.associate { (session, state) -> session.id to session.run { PlannedSession(id, state, title, start, end, null) } },
            own = own,
            dismissed = emptySet(),
        )
        val roomsById = rooms.associateBy { it.id }
        val walking = MeasuredWalks(mapOf(fork.id to mapOf(lab.id to 9), lab.id to mapOf(fork.id to 9)))
        val outlook = Outlook(plan, sessions.toList(), roomsById, position = null, positionSetAt = null, walking)
        val rows = rowsOf(CongressDay.Day1, Moment(now, outlook))
        return PlanUiState.Content(
            day = CongressDay.Day1,
            now = now,
            plannedDays = plan.plannedDays(),
            changes = emptyList(),
            openCount = shortlistOf(CongressDay.Day1, sessions.toList(), plan, now).count { it.isOpen },
            conflictCount = rows.count { it is PlanRow.Conflict },
            rows = rows,
            watchLater = watchLaterOf(sessions.toList(), roomsById, plan, media, now),
            rooms = rooms,
            newEntryStart = newEntryStart(CongressDay.Day1, now),
            colorMode = ColorMode.Kind,
            lastChange = null,
        )
    }

    private fun talk(id: String, start: String, end: String, title: String) =
        session(id, start, end, SessionKind.MainStage, title).copy(recordingPlanned = true)
}
