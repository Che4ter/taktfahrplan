package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class ChosenDayTest {
    private fun at(time: String) = Instant.parse("2026-12-$time:00+01:00")

    private fun CongressDay.shownAt(time: String, chosen: String): CongressDay = chosenAt(at(chosen)).dayAt(at(time))

    @Test
    fun dayAt_noChoice_isTheCurrentDay() {
        assertEquals(CongressDay.Day2, null.dayAt(at("28T12:00")))
        assertEquals(CongressDay.Day1, null.dayAt(at("26T12:00")))
    }

    @Test
    fun chosenAt_currentDay_isNoChoice() {
        assertNull(CongressDay.Day1.chosenAt(at("27T12:00")))
        assertNull(CongressDay.Day1.chosenAt(at("28T05:59")))
        assertNull(CongressDay.Day1.chosenAt(at("26T12:00")))
        assertNull(CongressDay.Day4.chosenAt(at("31T12:00")))
    }

    @Test
    fun dayAt_anotherDay_countsUntilSixInTheMorning() {
        for (chosen in listOf("27T06:00", "27T12:00", "28T01:30")) {
            assertEquals(CongressDay.Day3, CongressDay.Day3.shownAt("28T05:59", chosen))
            assertEquals(CongressDay.Day2, CongressDay.Day3.shownAt("28T06:00", chosen))
        }
    }

    @Test
    fun dayAt_chosenBeforeTheCongress_countsUntilItBegins() {
        assertEquals(CongressDay.Day3, CongressDay.Day3.shownAt("27T05:59", chosen = "26T12:00"))
        assertEquals(CongressDay.Day1, CongressDay.Day3.shownAt("27T06:00", chosen = "26T12:00"))
    }

    @Test
    fun dayAt_chosenAfterTheCongress_stays() {
        assertEquals(CongressDay.Day2, CongressDay.Day2.chosenAt(at("31T06:00")).dayAt(at("31T06:00") + 300.days))
    }
}
