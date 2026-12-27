package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import app.taktfahrplan.core.model.CongressDay

/**
 * A [CalendarZoomState] for each day, so that a day can leave the screen while the next one comes in.
 * A day always starts with the zoom and the time of the day before, and with the current time once that is on another day.
 */
internal class CalendarZoomStates(
    first: CalendarZoomState = CalendarZoomState(),
    private var shown: CongressDay? = null,
    private var today: CongressDay? = null,
) {
    private val states = CongressDay.entries.associateWith { if (it == (shown ?: CongressDay.Day1)) first else CalendarZoomState() }

    operator fun get(day: CongressDay): CalendarZoomState = states.getValue(day)

    /** The state for [day], which is the one to show from now on. [today] is `null` outside the congress. */
    fun show(day: CongressDay, today: CongressDay?): CalendarZoomState {
        val state = this[day]
        val before = shown
        if (before != null && before != day) state.continueFrom(this[before])
        if (today != null && today != this.today) state.startAgain()
        shown = day
        this.today = today
        return state
    }

    companion object {
        val Saver: Saver<CalendarZoomStates, Any> = listSaver(
            save = { states ->
                val day = states.shown ?: CongressDay.Day1
                listOf(day.ordinal) + states[day].saved() + listOfNotNull(states.today?.ordinal)
            },
            restore = { saved ->
                val (day, zoom, top, left) = saved
                CalendarZoomStates(
                    first = CalendarZoomState(zoom.toFloat(), top.toFloat(), left.toFloat()),
                    shown = CongressDay.entries[day.toInt()],
                    today = saved.getOrNull(4)?.let { CongressDay.entries[it.toInt()] },
                )
            },
        )
    }
}

/** Keeps the zoom and the position when the calendar leaves the screen, and over the end of the process. */
@Composable
internal fun rememberCalendarZoomStates(): CalendarZoomStates =
    rememberSaveable(saver = CalendarZoomStates.Saver) { CalendarZoomStates() }
