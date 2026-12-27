package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import app.taktfahrplan.core.model.CongressDay

/**
 * A [CalendarZoomState] for each day, so that a day can leave the screen while the next one comes in.
 * A day always starts with the zoom and the time of the day before.
 */
internal class CalendarZoomStates(first: CalendarZoomState = CalendarZoomState(), private var shown: CongressDay? = null) {
    private val states = CongressDay.entries.associateWith { if (it == (shown ?: CongressDay.Day1)) first else CalendarZoomState() }

    operator fun get(day: CongressDay): CalendarZoomState = states.getValue(day)

    /** The state for [day], which is the one to show from now on. */
    fun show(day: CongressDay): CalendarZoomState {
        val before = shown
        if (before != null && before != day) this[day].continueFrom(this[before])
        shown = day
        return this[day]
    }

    companion object {
        val Saver: Saver<CalendarZoomStates, Any> = listSaver(
            save = { states ->
                val day = states.shown ?: CongressDay.Day1
                listOf(day.ordinal) + states[day].saved()
            },
            restore = { (day, zoom, top, left) ->
                CalendarZoomStates(CalendarZoomState(zoom.toFloat(), top.toFloat(), left.toFloat()), CongressDay.entries[day.toInt()])
            },
        )
    }
}

/** Keeps the zoom and the position when the calendar leaves the screen, and over the end of the process. */
@Composable
internal fun rememberCalendarZoomStates(): CalendarZoomStates =
    rememberSaveable(saver = CalendarZoomStates.Saver) { CalendarZoomStates() }
