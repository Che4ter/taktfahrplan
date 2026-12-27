package app.taktfahrplan.core.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PlaceChange
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.UnseenChange
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class ChangeTextTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val id = SessionId("talk")
    private val dive = Room(RoomId("dive"), "dive", Hall.B1, point = null)
    private val fromDive = PlaceChange(SessionPlace(dive.id, null), SessionPlace(RoomId("fork"), null))

    private fun at(time: String) = Instant.parse("2026-12-$time:00+01:00")

    private fun moved(oldStart: String, oldEnd: String, place: PlaceChange? = null) =
        PlanChange.Moved(id, "Talk", at(oldStart), at(oldEnd), at("28T14:20"), at("28T15:00"), place)

    private fun textsOf(vararg changes: UnseenChange): List<String?> {
        var texts = emptyList<String?>()
        composeRule.setContent { texts = changes.map { changeText(it) } }
        composeRule.waitForIdle()
        return texts
    }

    @Test
    fun changeText_everyKind_namesTheOldValues() {
        val texts = textsOf(
            UnseenChange(moved("28T13:00", "28T13:40"), oldRoom = null),
            UnseenChange(moved("27T23:30", "28T00:10", fromDive), dive),
            UnseenChange(PlanChange.RoomChanged(id, "Talk", fromDive), dive),
            UnseenChange(PlanChange.Renamed(id, "Talk"), oldRoom = null, oldTitle = "Lecture"),
            UnseenChange(PlanChange.Cancelled(id, "Talk"), oldRoom = null),
        )

        val expected = listOf(
            "Moved, was 13:00 to 13:40",
            "Moved, was Sun 23:30 to 00:10, dive · B1",
            "Other place, was dive · B1",
            "Was called “Lecture”",
            null,
        )
        assertEquals(expected, texts)
    }

    @Test
    @Config(qualifiers = "de")
    fun changeText_oldPlaceUnknown_leavesItOut() {
        val texts = textsOf(
            UnseenChange(PlanChange.RoomChanged(id, "Talk", fromDive), oldRoom = null),
            UnseenChange(PlanChange.RoomChanged(id, "Talk", fromDive.copy(old = SessionPlace(null, "Bällebad"))), oldRoom = null),
            UnseenChange(PlanChange.Reinstated(id, "Talk", at("28T14:20"), at("28T15:00"), fromDive.new), oldRoom = null),
        )

        assertEquals(listOf("Anderer Ort", "Anderer Ort, vorher Bällebad", "Findet doch statt"), texts)
    }

    @Test
    @Config(qualifiers = "de")
    fun changeText_takenBack_namesWhatHadChanged() {
        val texts = textsOf(
            UnseenChange(moved("27T15:00", "27T15:40", fromDive), dive, isTakenBack = true),
            UnseenChange(moved("28T14:20", "28T15:20"), oldRoom = null, isTakenBack = true),
            UnseenChange(PlanChange.RoomChanged(id, "Talk", fromDive), dive, isTakenBack = true),
        )

        assertEquals(listOf("Wieder um 14:20", "Wieder bis 15:00", "Wieder am alten Ort"), texts)
    }
}
