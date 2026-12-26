package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class CongressDayTest {
    @Test
    fun dayOf_halfPastOneAtNight_belongsToPreviousDay() {
        assertEquals(CongressDay.Day1, dayOf("2026-12-28T01:30:00+01:00"))
    }

    @Test
    fun dayOf_sixInTheMorning_startsNewDay() {
        assertEquals(CongressDay.Day2, dayOf("2026-12-28T06:00:00+01:00"))
    }

    @Test
    fun dayOf_outsideCongress_isNull() {
        assertNull(dayOf("2026-12-31T12:00:00+01:00"))
    }

    @Test
    fun dayOf_beforeFirstMorning_isNull() {
        assertNull(dayOf("2026-12-27T05:59:59+01:00"))
    }

    @Test
    fun dayOf_lastNight_belongsToLastDay() {
        assertEquals(CongressDay.Day4, dayOf("2026-12-31T05:59:59+01:00"))
    }

    @Test
    fun bounds_everyDay_runFromSixToSixInBerlin() {
        val sixOClock = (27..31).map { Instant.parse("2026-12-${it}T06:00:00+01:00") }

        assertEquals(sixOClock.dropLast(1), CongressDay.entries.map { it.start })
        assertEquals(sixOClock.drop(1), CongressDay.entries.map { it.end })
    }

    private fun dayOf(time: String) = congressDayOf(Instant.parse(time))
}
