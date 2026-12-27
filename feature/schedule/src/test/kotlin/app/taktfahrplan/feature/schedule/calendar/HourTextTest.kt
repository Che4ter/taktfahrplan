package app.taktfahrplan.feature.schedule.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class HourTextTest {
    @Test
    fun hourText_roomForAll_givesEveryTitleWhatItNeeds() {
        assertEquals(HourText(listOf(2, 1, 3), more = 0), hourText(lines = 9, needs = listOf(2, 1, 3)))
    }

    @Test
    fun hourText_littleRoom_sharesTheLinesEvenly() {
        assertEquals(HourText(listOf(2, 1, 1), more = 0), hourText(lines = 4, needs = listOf(4, 4, 4)))
        assertEquals(HourText(listOf(3, 1, 2), more = 0), hourText(lines = 6, needs = listOf(4, 1, 4)))
    }

    @Test
    fun hourText_moreTitlesThanLines_tellsHowManyAreMissing() {
        assertEquals(HourText(listOf(1, 1), more = 3), hourText(lines = 3, needs = listOf(1, 2, 1, 1, 1)))
    }

    @Test
    fun hourText_hardlyAnyRoom_showsNothing() {
        assertEquals(HourText(emptyList(), more = 0), hourText(lines = 1, needs = listOf(1, 1)))
        assertEquals(HourText(emptyList(), more = 0), hourText(lines = 0, needs = listOf(1)))
    }
}
