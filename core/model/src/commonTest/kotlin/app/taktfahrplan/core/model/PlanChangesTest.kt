package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanChangesTest {
    private val talk = session("talk", "15:00", "16:00", room = "one")
    private val id = talk.id

    @Test
    fun planChanges_newTime_reportsMove() {
        val later = session("talk", "15:00", "16:30", room = "one")

        assertEquals(
            listOf(PlanChange.Moved(id, "talk", at("15:00"), at("16:00"), at("15:00"), at("16:30"), place = null)),
            changes(talk, later),
        )
    }

    @Test
    fun planChanges_newRoom_reportsRoomChange() {
        val elsewhere = session("talk", "15:00", "16:00", room = "two")

        assertEquals(
            listOf(PlanChange.RoomChanged(id, "talk", PlaceChange(place("one"), place("two")))),
            changes(talk, elsewhere),
        )
    }

    @Test
    fun planChanges_roomAndTime_reportsOnce() {
        val changed = session("talk", "17:00", "18:00", room = "two")

        assertEquals(
            listOf(
                PlanChange.Moved(
                    id, "talk", at("15:00"), at("16:00"), at("17:00"), at("18:00"),
                    PlaceChange(place("one"), place("two")),
                ),
            ),
            changes(talk, changed),
        )
    }

    @Test
    fun planChanges_locationTextWithoutRooms_reportsRoomChange() {
        val before = session("talk", "15:00", "16:00").copy(locationText = "Foyer")
        val after = before.copy(locationText = "Entrance")

        assertEquals(
            listOf(PlanChange.RoomChanged(id, "talk", PlaceChange(place(null, "Foyer"), place(null, "Entrance")))),
            changes(before, after),
        )
    }

    @Test
    fun planChanges_roomGivenUpForText_reportsRoomChange() {
        val after = talk.copy(roomId = null, locationText = "Foyer")

        assertEquals(
            listOf(PlanChange.RoomChanged(id, "talk", PlaceChange(place("one"), place(null, "Foyer")))),
            changes(talk, after),
        )
    }

    @Test
    fun planChanges_blanksAroundLocationText_isSilent() {
        val before = session("talk", "15:00", "16:00").copy(locationText = "Foyer")

        assertEquals(emptyList(), changes(before, before.copy(locationText = " Foyer ")))
    }

    @Test
    fun planChanges_locationTextWithinSameRoom_isSilent() {
        assertEquals(emptyList(), changes(talk, talk.copy(locationText = "by the window")))
    }

    @Test
    fun planChanges_missingSession_isCancelled() {
        assertEquals(listOf(PlanChange.Cancelled(id, "talk")), planChanges(listOf(talk), emptyList(), plan(talk)))
    }

    @Test
    fun planChanges_newlyCancelled_isCancelledOnly() {
        val cancelled = session("talk", "17:00", "18:00", room = "two", cancelled = true)

        assertEquals(listOf(PlanChange.Cancelled(id, "talk")), changes(talk, cancelled))
    }

    @Test
    fun planChanges_alreadyCancelled_isSilent() {
        val cancelled = talk.copy(cancelled = true)

        assertEquals(emptyList(), changes(cancelled, cancelled))
        assertEquals(emptyList(), changes(cancelled, cancelled.copy(roomId = RoomId("two"))))
        assertEquals(emptyList(), planChanges(listOf(cancelled), emptyList(), plan(talk)))
    }

    @Test
    fun planChanges_reinstated_carriesCurrentTimeAndPlace() {
        val back = session("talk", "17:00", "18:00", room = "two")

        assertEquals(
            listOf(PlanChange.Reinstated(id, "talk", at("17:00"), at("18:00"), place("two"))),
            changes(talk.copy(cancelled = true), back),
        )
    }

    @Test
    fun planChanges_unplannedSession_isSilent() {
        val after = talk.copy(roomId = RoomId("two"))

        assertEquals(emptyList(), planChanges(listOf(talk), listOf(after), Plan(emptyMap(), emptyList(), emptySet())))
    }

    @Test
    fun planChanges_everyPickState_isReported() {
        val after = talk.copy(roomId = RoomId("two"))

        PickState.entries.forEach { state ->
            val plan = Plan(mapOf(id to PlanFixtures.planned(talk, state)), emptyList(), emptySet())

            assertEquals(1, planChanges(listOf(talk), listOf(after), plan).size, "$state")
        }
    }

    @Test
    fun planChanges_firstSync_isSilent() {
        assertEquals(emptyList(), planChanges(emptyList(), listOf(talk), plan(talk)))
        assertEquals(emptyList(), planChanges(emptyList(), listOf(talk.copy(cancelled = true)), plan(talk)))
    }

    @Test
    fun planChanges_otherTitle_isRenamedUnlessMoreChanged() {
        val renamed = talk.copy(title = "Another one")

        assertEquals(listOf(PlanChange.Renamed(id, "Another one")), changes(talk, renamed))
        assertEquals(emptyList(), changes(talk, talk.copy(title = " TALK! ")))
        assertTrue(changes(talk, renamed.copy(roomId = RoomId("two"))).single() is PlanChange.RoomChanged)
    }

    @Test
    fun planChanges_enteredAgain_isReportedUnlessMoreChanged() {
        fun changes(after: Session?) = planChanges(listOf(talk), listOfNotNull(after), plan(talk), enteredAgain = setOf(id))

        assertEquals(listOf(PlanChange.EnteredAgain(id, "talk")), changes(talk))
        assertEquals(listOf(PlanChange.Cancelled(id, "talk")), changes(null))
        val elsewhere = PlanChange.RoomChanged(id, "talk", PlaceChange(place("one"), place("two")))
        assertEquals(listOf(elsewhere), changes(talk.copy(roomId = RoomId("two"))))
    }

    @Test
    fun planChanges_onlyDescription_isSilent() {
        val after = talk.copy(description = LocalizedText("neu", "new"))

        assertEquals(emptyList(), changes(talk, after))
    }

    @Test
    fun planChanges_several_areOrderedByNewStartThenId() {
        val moved = session("a", "12:00", "13:00")
        val gone = session("c", "14:00", "15:00")
        val other = session("b", "14:00", "15:00", room = "one")
        val before = listOf(moved, gone, other)
        val after = listOf(session("a", "16:00", "17:00"), other.copy(roomId = RoomId("two")))

        val changes = planChanges(before, after, plan(moved, gone, other))

        assertEquals(listOf("b", "c", "a"), changes.map { it.id.value })
    }

    private fun changes(before: Session, after: Session): List<PlanChange> =
        planChanges(listOf(before), listOf(after), plan(before))

    private fun plan(vararg sessions: Session): Plan =
        Plan(sessions.associate { it.id to PlanFixtures.planned(it) }, emptyList(), emptySet())

    private fun place(room: String?, text: String? = null): SessionPlace = SessionPlace(room?.let(::RoomId), text)
}
