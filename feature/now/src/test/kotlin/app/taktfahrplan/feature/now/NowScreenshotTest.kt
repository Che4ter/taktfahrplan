package app.taktfahrplan.feature.now

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.listPane
import app.taktfahrplan.core.designsystem.rememberListDetailStrategy
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.StreamRoom
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import kotlin.time.Duration.Companion.hours
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class NowScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val rooms = congressRooms()
    private val access = rooms.values.first { it.name == "access" }
    private val sessions = congressSessions()

    /** 2 minutes within a hall and 9 to every other one. */
    private val walking = MeasuredWalks(
        rooms.mapValues { (_, from) -> rooms.mapValues { (_, to) -> if (from.hall == to.hall) 2 else 9 } },
    )

    /** All five main stages are streamed. */
    private val streams = Media(
        streams = rooms.values.filter { it.isMainStage }
            .associate { it.id to StreamRoom("https://streaming.media.ccc.de/40c3/${it.name}", isStreaming = true, onAir = null) },
        streamsLoaded = null,
        recordings = emptyMap(),
    )

    /** The next talk in fork, and the one after it. */
    private val talks = sessions.filter { rooms[it.roomId]?.name == "fork" && it.start > at("27T14:04") }.sortedBy { it.start }.take(2)

    @Test
    fun nowScreen_light() = capture { Now(content()) }

    @Test
    fun nowScreen_durations_areSpokenInFullWords() {
        composeRule.setContent { TaktfahrplanTheme { Now(content()) } }

        composeRule.onAllNodesWithContentDescription("minutes", substring = true, useUnmergedTree = true).onFirst().assertExists()
        composeRule.onNodeWithContentDescription("9 minutes walk", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithContentDescription("\u00A0min", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun nowScreen_timeToLeave() = capture { Now(content("27T14:12", planOf(talks[0]))) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_startsNow() = capture { Now(content("27T14:20", planOf(talks[0]))) }

    /** The next talk and what else is on are in a hall of which only the longest ways are known. */
    @Test
    fun nowScreen_estimatedWalk() {
        val content = content()
        val spontaneous = checkNotNull(content.spontaneous)
        fun NowList.estimated() = copy(rows = rows.map { it.copy(isWalkEstimate = true) })
        val estimated = spontaneous.copy(startingSoon = spontaneous.startingSoon.estimated(), running = spontaneous.running.estimated())
        capture { Now(content.copy(next = content.next?.copy(isWalkEstimate = true), spontaneous = estimated)) }
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_stream() {
        val live = LiveStream(talks[0].id, talks[0].title, rooms[talks[0].roomId], talks[0].end, MediaState.Live("https://media.ccc.de"))
        val maybe = live.copy(id = SessionId("maybe"), title = "A talk that may be worth it", isMaybe = true)
        capture { Now(content("27T14:40", planOf(talks[1])).copy(streams = listOf(live, maybe))) }
    }

    @Test
    fun nowScreen_streamOfTheNextEvent() {
        capture { Now(content("27T14:24", planOf(talks[0]), media = streams)) }
    }

    /** Nothing is planned, and the visitor stands in front of a stage. */
    @Test
    @Config(qualifiers = "de-w411dp-h2000dp-420dpi")
    fun nowScreen_streamsSoonAndRunning() = capture { Now(stages()) }

    @Test
    @Config(qualifiers = "de-w360dp-h3600dp-night-420dpi", fontScale = 2f)
    fun nowScreen_streamsFontScale200_dark() = capture { Now(stages()) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_moved() {
        val talk = talks[1]
        val move = PlanChange.Moved(talk.id, talk.title, talk.start - 1.hours, talk.end - 1.hours, talk.start, talk.end, place = null)
        capture { Now(content(changes = listOf(UnseenChange(move, oldRoom = null)))) }
    }

    @Test
    fun nowScreen_justStarted() = capture { Now(content("27T14:24", planOf(talks[0]))) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_overlap() {
        val overlapping = sessions.first { it.id != talks[0].id && it.start > talks[0].start && it.start < talks[0].end }
        capture { Now(content("27T14:12", planOf(talks[0], overlapping))) }
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-420dpi")
    fun nowScreen_dark() = capture { Now(content()) }

    @Test
    @Config(qualifiers = "de-w360dp-h1800dp-420dpi", fontScale = 2f)
    fun nowScreen_fontScale200() = capture { Now(content()) }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun nowScreen_expandedWidth() = capture { ListBesideDetail(content()) }

    /** The list gets 300 dp here, less than on any phone. */
    @Test
    @Config(qualifiers = "de-w600dp-h891dp-420dpi")
    fun nowScreen_mediumWidth() = capture { ListBesideDetail(content()) }

    @Test
    @Config(qualifiers = "de-w411dp-h2000dp-420dpi")
    fun nowScreen_wholeWithoutRoom() = capture { Now(content("27T14:12", room = null)) }

    /** Nobody chose a room, but the visitor should be in a talk, and the next one is in the same room. */
    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_assumedRoom() {
        val next = sessions.first { it.roomId == talks[0].roomId && it.start >= talks[0].end }
        capture { Now(content("27T14:40", planOf(talks[0], next), room = null)) }
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_nothingLeftAndFiltered() =
        capture { Now(content("27T21:30", input = NowInput(FreeTime.HalfHour, setOf(SessionKind.Tour)))) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_onlyMaybes() = capture { Now(content("27T14:12", planOf(*talks.toTypedArray(), state = PickState.Maybe))) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_night() = capture { Now(content("28T04:00", plan = planOf(sessions.first { it.start > at("28T06:00") }))) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun nowScreen_beforeTheCongress() = capture { Now(content("26T20:00")) }

    @Test
    fun nowScreen_afterTheCongress() = capture { Now(content("31T12:00")) }

    @Test
    fun nowScreen_offline() = capture { Now(NowUiState.Offline(SyncError.Offline, retrying = false)) }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun roomSheet_light() = capture { Rooms() }

    @Test
    @Config(qualifiers = "w360dp-h891dp-night-420dpi", fontScale = 2f)
    fun roomSheet_fontScale200_dark() = capture { Rooms() }

    private fun stages() =
        content("27T14:36", planOf(), rooms[talks[0].roomId], NowInput(kinds = setOf(SessionKind.MainStage)), media = streams)

    @Composable
    private fun Rooms() {
        val spontaneous = checkNotNull(content(media = streams).spontaneous)
        val recent = rooms.values.filter { it.name in setOf("access", "fork", "Späti x Komona") }
        Surface { RoomSheetContent(spontaneous.rooms.copy(recent = recent), selected = access, onSelect = {}, onOpenStream = {}) }
    }

    private fun content(
        time: String = "27T14:04",
        plan: Plan = planOf(talks[1]),
        room: Room? = access,
        input: NowInput = NowInput(),
        changes: List<UnseenChange> = emptyList(),
        media: Media = Media.Empty,
    ) = contentOf(
        momentOf(at(time), sessions, plan, room, rooms, walking), changes.associateBy { it.id }, recentRooms = emptyList(), ColorMode.Kind, input, media,
    )

    @Composable
    private fun ListBesideDetail(state: NowUiState) {
        NavDisplay(
            backStack = listOf("list"),
            sceneStrategies = listOf(rememberListDetailStrategy()),
            onBack = {},
            entryProvider = { key ->
                NavEntry(key, metadata = listPane("now") { Surface(Modifier.fillMaxSize()) {} }) { Now(state) }
            },
        )
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(content: @Composable () -> Unit) {
        composeRule.setContent { TaktfahrplanTheme { content() } }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning))
    }
}

@Composable
internal fun Now(state: NowUiState) = NowScreen(
    uiState = state,
    showsContent = { true },
    onOpenSession = {},
    onOpenSettings = {},
    onOpenSchedule = {},
    onOpenPlan = {},
    onOpenShortlist = {},
    onRetry = {},
    onSetRoom = {},
    onRoomNotSavedShown = {},
    onSetFreeTime = {},
    onToggleKind = {},
    onResetKinds = {},
    onSetPick = { _, _ -> },
    onTurnDown = {},
    onGestureKnown = {},
    onUndo = {},
    onChangeShown = {},
)
