package app.taktfahrplan.feature.plan

import android.app.Application
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.espresso.Espresso
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.parseSharedText
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.util.TimeZone
import kotlin.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class DaySharingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val original = TimeZone.getDefault()

    @Before
    fun travelToBerlin() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))

    @After
    fun travelBack() = TimeZone.setDefault(original)

    private val talk = entry(session("talk", title = "Celestial navigation"), PickState.Going)
    private val film = entry(session("film", "27T14:40", "27T15:30", title = "Film"), PickState.Going)
    private val party = entry(session("party", "28T00:30", "28T02:00", title = "Party"), PickState.Going)
    private val maybe = entry(session("maybe", title = "Perhaps"), PickState.Maybe)
    private val gone = entry(session("gone", title = "Gone").copy(cancelled = true), PickState.Going)
    private val dinner = PlanEntry(
        PlanItem.Own(1, "Dinner with the crew", berlin("27T17:10"), berlin("27T18:00"), lab.id), lab, isOver = false, departure = null,
    )

    private fun entry(session: Session, state: PickState) = PlanEntry(PlanItem.Picked(session, state), fork, isOver = false, departure = null)

    private fun later(session: Session, pick: PickState?) = WatchLaterEvent(PlannedEvent(session, fork, pick), MediaState.None)

    private fun show(
        vararg rows: PlanRow,
        watchLater: List<WatchLaterEvent> = emptyList(),
        now: Instant? = null,
    ) = composeRule.setContent {
        TaktfahrplanTheme { ShareDayButton(CongressDay.Day1, now, rows.toList(), watchLater) }
    }

    private fun tapShare() = composeRule.onNodeWithContentDescription("Share day").performClick()

    private fun sharedText(): String {
        composeRule.waitForIdle()
        val sheet = checkNotNull(shadowOf(app).nextStartedActivity) { "No share sheet" }
        return checkNotNull(sheet.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun shareDay_onlyEvents_listsAllThatTakePlaceAndHowSureTheyAre() {
        show(
            PlanRow.Conflict(listOf(talk, maybe, film), isAhead = false), PlanRow.Entry(gone), PlanRow.Entry(party),
            watchLater = listOf(
                later(session("home", "27T21:00", "27T22:00", title = "For the way home"), PickState.WatchLater),
                later(session("recorded", title = "Only recorded"), pick = null),
                later(session("tomorrow", "28T14:00", "28T15:00", title = "Tomorrow"), PickState.WatchLater),
            ),
        )
        tapShare()

        val expected = """
            My 40C3 on Sunday, December 27

            14:20 to 15:00 · Going
            Celestial navigation
            fork · B7

            14:20 to 15:00 · Maybe
            Perhaps
            fork · B7

            14:40 to 15:30 · Going
            Film
            fork · B7

            21:00 to 22:00 · Watch later
            For the way home
            fork · B7

            Mon 00:30 to 02:00 · Going
            Party
            fork · B7
        """.trimIndent()
        assertEquals(expected, sharedText())
    }

    @Test
    fun shareDay_today_leavesOutWhatIsOver() {
        show(
            PlanRow.Conflict(listOf(talk, film), isAhead = false), PlanRow.Entry(party),
            watchLater = listOf(later(session("missed", title = "Missed"), PickState.WatchLater)),
            now = berlin("27T15:00"),
        )
        tapShare()

        val text = sharedText()
        assertEquals(text, listOf("Film", "Party"), listOf("Celestial navigation", "Film", "Party", "Missed").filter { it in text })
    }

    @Test
    fun shareDay_todayAllOver_isNotThere() {
        show(PlanRow.Entry(talk), now = berlin("27T15:00"))

        composeRule.onNodeWithContentDescription("Share day").assertDoesNotExist()
    }

    @Test
    fun shareDay_text_canBeImported() {
        fun linked(entry: PlanEntry): PlanEntry {
            val item = entry.item as PlanItem.Picked
            val url = "https://events.ccc.de/congress/2026/hub/event/${item.session.id.value}/"
            return entry.copy(item = item.copy(session = item.session.copy(hubUrl = url)))
        }
        show(PlanRow.Entry(linked(talk)), PlanRow.Entry(linked(maybe)), PlanRow.Entry(linked(party)))
        tapShare()

        assertEquals(listOf("talk", "maybe", "party"), parseSharedText(sharedText()).sessions.map { it.slug })
    }

    @Test
    fun shareDay_withOwnEntries_asksAndLeavesThemOut() {
        show(PlanRow.Entry(talk), PlanRow.Entry(dinner))
        tapShare()

        composeRule.onNodeWithText("Share own entries too").assertIsOff()
        assertNull("Shared without an answer", shadowOf(app).peekNextStartedActivity())
        composeRule.onNodeWithText("Share").performClick()

        val text = sharedText()
        assertEquals(text, true, "Celestial navigation" in text)
        assertEquals(text, false, "Dinner" in text)
        composeRule.onNodeWithText("Share own entries too").assertDoesNotExist()
    }

    @Test
    fun shareDay_ownEntriesAllowed_goAlongOnlyThisTime() {
        show(PlanRow.Entry(talk), PlanRow.Entry(dinner))
        tapShare()
        composeRule.onNodeWithText("Share own entries too").performClick().assertIsOn()
        composeRule.onNodeWithText("Share").performClick()

        assertEquals("17:10 to 18:00\nDinner with the crew\nQuantum Lab · B1", sharedText().substringAfterLast("\n\n"))
        tapShare()
        composeRule.onNodeWithText("Share own entries too").assertIsOff()
    }

    @Test
    fun shareDay_questionDismissed_sharesNothing() {
        show(PlanRow.Entry(talk), PlanRow.Entry(dinner))
        val ways = listOf({ composeRule.onNodeWithText("Cancel").performClick().let {} }, { Espresso.pressBack() })
        for (leave in ways) {
            tapShare()
            composeRule.onNodeWithText("Share own entries too").performClick()
            leave()

            composeRule.onNodeWithText("Share own entries too").assertDoesNotExist()
            assertNull(shadowOf(app).peekNextStartedActivity())
        }
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only way to capture a dialog
    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun shareDay_question_germanFontScale200() {
        show(PlanRow.Entry(talk), PlanRow.Entry(dinner))
        // Without a touch, whose ripple would still be fading in the picture.
        composeRule.onNodeWithContentDescription("Tag teilen").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        captureScreenRoboImage()
    }

    @Test
    @Config(qualifiers = "de")
    fun shareDay_phoneInAnotherZone_saysWhichTimeCounts() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        show(PlanRow.Entry(talk))
        composeRule.onNodeWithContentDescription("Tag teilen").performClick()

        assertEquals("Mein 40C3 am Sonntag, 27. Dezember (Zeit in Hamburg)", sharedText().lines().first())
    }

    @Test
    fun shareDay_noEventThatTakesPlace_isNotOffered() {
        show(PlanRow.Entry(gone), PlanRow.Entry(dinner))

        composeRule.onNodeWithContentDescription("Share day").assertDoesNotExist()
    }
}
