package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals

class SuccessorsTest {
    private val gone = session("old", "15:00", "16:00").copy(title = "Emacs helpdesk")
    private val new = gone.copy(id = SessionId("new"))

    private fun successor(vararg added: Session) = successorsOf(listOf(gone), added.toList())[gone.id]

    @Test
    fun successorsOf_sameTitleAndStart_isTheNewOne() {
        val another = session("another", "15:00", "16:00")

        assertEquals(new.id, successor(another, new))
        assertEquals(new.id, successor(new.copy(title = " emacs Helpdesk  ")))
        assertEquals(new.id, successor(new.copy(end = PlanFixtures.at("17:00"), roomId = RoomId("other"))))
    }

    @Test
    fun successorsOf_otherTitleOrStart_isNone() {
        assertEquals(null, successor(new.copy(title = "Emacs help desk")))
        assertEquals(null, successor(new.copy(start = PlanFixtures.at("15:05"))))
        assertEquals(null, successor())
    }

    @Test
    fun successorsOf_severalFit_isNone() {
        assertEquals(null, successor(new, new.copy(id = SessionId("new too"))))

        val goneToo = gone.copy(id = SessionId("old too"))
        assertEquals(emptyMap(), successorsOf(listOf(gone, goneToo), listOf(new)))
    }
}
