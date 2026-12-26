package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PlanItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnEntryDraftTest {
    private val draft = OwnEntryDraft("Dinner", berlin("27T18:00"), "45", fork.id)

    @Test
    fun toItem_complete_isTrimmedAndEndsAfterItsDuration() {
        val item = draft.copy(title = "  Dinner ").toItem(id = 3, CongressDay.Day1)

        assertEquals(PlanItem.Own(3, "Dinner", berlin("27T18:00"), berlin("27T18:45"), fork.id), item)
    }

    @Test
    fun title_blankOrLongerThan80_isInvalid() {
        assertFalse(draft.copy(title = " ").isTitleValid)
        assertFalse(draft.copy(title = "x".repeat(81)).isTitleValid)
        assertTrue(draft.copy(title = "x".repeat(80)).isTitleValid)
        assertNull(draft.copy(title = "").toItem(0, CongressDay.Day1))
    }

    @Test
    fun minutes_outsideTheRangeOrNoNumber_areInvalid() {
        listOf("", "x", "4", "721", "99999999999").forEach {
            assertFalse(it, draft.copy(minutes = it).areMinutesValid)
            assertNull(draft.copy(minutes = it).toItem(0, CongressDay.Day1))
        }
        listOf("5", "720").forEach { assertTrue(it, draft.copy(minutes = it).areMinutesValid) }
    }

    @Test
    fun start_outsideTheDay_isInvalid() {
        assertNull(draft.toItem(0, CongressDay.Day2))
        assertNull(draft.copy(start = berlin("28T06:00")).toItem(0, CongressDay.Day1))
    }

    @Test
    fun at_beforeSixInTheMorning_isTheNextDate() {
        assertEquals(berlin("27T06:00"), CongressDay.Day1.at(6, 0))
        assertEquals(berlin("27T23:59"), CongressDay.Day1.at(23, 59))
        assertEquals(berlin("28T00:30"), CongressDay.Day1.at(0, 30))
        assertEquals(berlin("28T05:59"), CongressDay.Day1.at(5, 59))
    }
}
