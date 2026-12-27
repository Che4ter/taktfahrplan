package app.taktfahrplan.core.ui.share

import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import java.util.TimeZone
import kotlin.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal val fork = Room(RoomId("fork"), "fork", Hall.B7, point = null)

internal val talk = SessionToShare(
    title = "Celestial navigation with lots of math",
    speakers = "Trammell Hudson, Ray",
    start = Instant.parse("2026-12-27T14:20:00+01:00"),
    end = Instant.parse("2026-12-27T15:00:00+01:00"),
    room = fork,
    locationText = null,
    languages = listOf("en"),
    kind = SessionKind.MainStage,
    track = Track.Science,
    cancelled = false,
    hubUrl = "https://events.ccc.de/congress/2026/hub/event/celestial-navigation/",
)

@RunWith(RobolectricTestRunner::class)
class ShareTextTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val original = TimeZone.getDefault()

    @Before
    fun travelToBerlin() = travelTo("Europe/Berlin")

    @After
    fun travelBack() = TimeZone.setDefault(original)

    private fun travelTo(zone: String) = TimeZone.setDefault(TimeZone.getTimeZone(zone))

    private fun textOf(session: SessionToShare): String {
        lateinit var text: String
        composeRule.setContent { text = shareText(session) }
        composeRule.waitForIdle()
        return text
    }

    @Test
    fun shareText_english_hasOneFactPerLine() {
        val expected = """
            Celestial navigation with lots of math
            Trammell Hudson, Ray
            Sunday, December 27, 14:20 to 15:00
            fork · B7
            English
            https://events.ccc.de/congress/2026/hub/event/celestial-navigation/
        """.trimIndent()

        assertEquals(expected, textOf(talk))
    }

    @Test
    @Config(qualifiers = "de")
    fun shareText_phoneInAnotherZone_saysWhichTimeCounts() {
        travelTo("Asia/Tokyo")

        assertEquals("Sonntag, 27. Dezember, 14:20 bis 15:00 (Zeit in Hamburg)", textOf(talk).lines()[2])
    }

    @Test
    fun shareText_phoneInAZoneWithTheSameTime_saysNothingAboutIt() {
        travelTo("Europe/Zurich")

        assertEquals("Sunday, December 27, 14:20 to 15:00", textOf(talk).lines()[2])
    }

    @Test
    fun shareText_littleKnown_leavesLinesOut() {
        val planned = talk.copy(
            speakers = null, room = null, locationText = "Hall 3, next to the stairs", languages = emptyList(),
            hubUrl = "https://example.org/event", cancelled = true,
        )

        val expected = """
            Celestial navigation with lots of math
            Cancelled
            Sunday, December 27, 14:20 to 15:00
            Hall 3, next to the stairs
        """.trimIndent()
        assertEquals(expected, textOf(planned))
    }

    @Test
    fun shareText_endlessTextsOfTheSchedule_areCut() {
        val text = textOf(
            talk.copy(
                title = "a".repeat(158) + "🚀🚀", speakers = "b".repeat(9_000), room = null, locationText = "c".repeat(9_000),
                hubUrl = talk.hubUrl + "d".repeat(9_000),
            ),
        )

        val (title, speakers, _, place, language) = text.lines()
        // Half an emoji would be no character at all.
        assertEquals("a".repeat(158) + "…", title)
        assertEquals("b".repeat(159) + "…", speakers)
        assertEquals("c".repeat(159) + "…", place)
        assertEquals("English", language)
        assertEquals(5, text.lines().size)
    }
}
