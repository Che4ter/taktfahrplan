package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.feature.schedule.calendar.congressContent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterMovesTest {
    private val filter = ScheduleFilter(
        kinds = linkedSetOf(SessionKind.Workshop, SessionKind.MainStage),
        tracks = linkedSetOf(Track.Hardware, Track.Security),
        languages = linkedSetOf("en", "de"),
        stages = linkedSetOf("fork", "access"),
        halls = linkedSetOf(Hall.B1, Hall.A1),
    )

    /** What a set looks like after the process ended depends on hashes, not on the order of the taps. */
    private val restored = ScheduleFilter(
        kinds = filter.kinds.reversed().toSet(),
        tracks = filter.tracks.reversed().toSet(),
        languages = filter.languages.reversed().toSet(),
        stages = filter.stages.reversed().toSet(),
        halls = filter.halls.reversed().toSet(),
    )

    private fun contentWith(filter: ScheduleFilter, day: CongressDay = CongressDay.Day2) =
        congressContent(ScheduleInput(day = chosen(day), filter = filter))

    @Test
    fun begin_sameFilterInAnotherOrder_isNotNew() {
        val moves = FilterMoves()
        assertTrue(moves.begin(contentWith(filter)))

        assertFalse(moves.begin(contentWith(restored)))
    }

    @Test
    fun begin_anotherDayOrFilter_isNew() {
        val moves = FilterMoves()
        moves.begin(contentWith(filter))

        assertTrue(moves.begin(contentWith(filter, CongressDay.Day3)))
        assertTrue(moves.begin(contentWith(filter.copy(stages = setOf("fork")), CongressDay.Day3)))
    }
}
