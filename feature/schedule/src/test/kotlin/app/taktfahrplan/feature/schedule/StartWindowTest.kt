package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.CongressDay
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class StartWindowTest {
    @Test
    fun toHours_openWindow_isTheWholeCongressDay() {
        assertEquals(6f..30f, StartWindow.Any.toHours())
    }

    @Test
    fun toHours_afterMidnight_continuesTheDay() {
        assertEquals(22f..26f, StartWindow(LocalTime(22, 0), LocalTime(2, 0)).toHours())
    }

    @Test
    fun startWindowOf_hours_isTheOppositeOfToHours() {
        listOf(StartWindow.Any, StartWindow.Afternoon, StartWindow.Night, StartWindow(LocalTime(23, 30), LocalTime(5, 30)))
            .forEach { assertEquals(it, startWindowOf(it.toHours())) }
    }

    @Test
    fun nextTwoHours_acrossMidnight_keepsBothSides() {
        assertEquals(
            StartWindow(LocalTime(23, 10), LocalTime(1, 10)),
            nextTwoHours(at("27T23:10"), CongressDay.Day1),
        )
    }

    @Test
    fun nextTwoHours_endOfDay_staysInTheDay() {
        assertEquals(StartWindow(LocalTime(4, 30), null), nextTwoHours(at("28T04:30"), CongressDay.Day1))
    }
}
