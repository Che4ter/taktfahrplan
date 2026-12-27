package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MapPoint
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
        assertEquals("fork · B7", textOf { placeText(room(Hall.B7), locationText = "ignored") })
    }

    @Test
    fun placeText_buildingWithFloors_namesTheFloor() {
        assertEquals("fork · B4 upper floor", textOf { placeText(room(Hall.B4, FIRST_FLOOR), locationText = null) })
    }

    @Test
    fun shortBuildingText_buildingWithFloors_keepsTheFloor() {
        assertEquals("B4 upper floor", textOf { shortBuildingText(room(Hall.B4, FIRST_FLOOR)).orEmpty() })
    }

    @Test
    @Config(qualifiers = "de")
    fun shortBuildingText_conferenceRooms_areUpperFloorsOfA4() {
        assertEquals("A4 3. OG", textOf { shortBuildingText(room(Hall.A4Upper, THIRD_FLOOR)).orEmpty() })
    }

    @Test
    fun placeText_unknownFloor_isLeftOut() {
        assertEquals("fork · B4", textOf { placeText(room(Hall.B4), locationText = null) })
    }

    @Test
    fun placeText_oneFloorOnly_isNotWorthAWord() {
        assertEquals("fork · A1", textOf { placeText(room(Hall.A1, GROUND_FLOOR), locationText = null) })
    }

    @Test
    @Config(qualifiers = "de")
    fun placeText_german_usesTheNamesOfTheMap() {
        val rooms = listOf(
            room(Hall.B3, GROUND_FLOOR),
            room(Hall.B4, FIRST_FLOOR),
            room(Hall.A4Upper, THIRD_FLOOR),
            room(Hall.Entrance, GROUND_FLOOR),
            room(Hall.FoyerEast, FIRST_FLOOR),
        )

        assertEquals(
            listOf("B3 EG", "B4 OG", "A4 Conference 3. OG", "Eingang Mitte EG", "Foyer Ost OG").map { "fork · $it" }.joinToString(),
            textOf { rooms.map { placeText(it, locationText = null) }.joinToString() },
        )
    }

    @Test
    fun withStrongPlace_stressesTheRoomOnly() {
        val text = withStrongPlace("12:00 to 13:00 · fork · B7", place = "fork · B7")

        assertEquals("12:00 to 13:00 · fork · B7", text.text)
        val strong = text.spanStyles.single { it.item.fontWeight == FontWeight.SemiBold }
        assertEquals("fork", text.text.substring(strong.start, strong.end))
    }

    @Test
    fun withStrongPlace_noBuilding_stressesNothing() {
        assertEquals(AnnotatedString("12:00 · Ort offen"), withStrongPlace("12:00 · Ort offen", place = "Ort offen"))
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

    private fun room(hall: Hall, level: Int? = null) =
        Room(RoomId("r1"), "fork", hall, point = level?.let { MapPoint(it, 0.0, 0.0) })

    /** Levels as the map counts them. */
    private companion object {
        const val GROUND_FLOOR = 2
        const val FIRST_FLOOR = 214
        const val THIRD_FLOOR = 216
    }

    private fun textOf(text: @Composable () -> String): String {
        lateinit var result: String
        composeRule.setContent { result = text() }
        composeRule.waitForIdle()
        return result
    }
}
