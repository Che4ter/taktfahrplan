package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class FormatTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val start = Instant.parse("2026-12-27T23:30:00Z")
    private val end = Instant.parse("2026-12-28T00:10:00Z")

    @Test
    fun formatTime_phoneInOtherTimeZone_showsBerlinTime() {
        val phoneZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Auckland"))
            assertEquals("00:30", formatTime(start))
        } finally {
            TimeZone.setDefault(phoneZone)
        }
    }

    @Test
    fun timeTexts_english_readNaturally() {
        assertEquals("00:30 to 01:10", textOf { timeRangeText(start, end) })
    }

    @Test
    @Config(qualifiers = "de")
    fun timeTexts_german_readNaturally() {
        assertEquals("bis 01:10", textOf { untilText(end) })
    }

    @Test
    fun placeText_roomInHall_namesBoth() {
        assertEquals("fork · Hall B7", textOf { placeText(room(Hall.B7), locationText = "ignored") })
    }

    @Test
    fun placeText_roomWithoutHall_namesTheRoom() {
        assertEquals("fork", textOf { placeText(room(Hall.Unknown), locationText = null) })
    }

    @Test
    fun placeText_noRoom_showsLocationText() {
        assertEquals("c-base", textOf { placeText(room = null, locationText = "c-base") })
    }

    @Test
    @Config(qualifiers = "de")
    fun placeText_nothingKnown_saysSo() {
        assertEquals("Ort offen", textOf { placeText(room = null, locationText = " ") })
    }

    private fun room(hall: Hall) = Room(RoomId("r1"), "fork", hall, point = null)

    private fun textOf(text: @Composable () -> String): String {
        lateinit var result: String
        composeRule.setContent { result = text() }
        composeRule.waitForIdle()
        return result
    }
}
