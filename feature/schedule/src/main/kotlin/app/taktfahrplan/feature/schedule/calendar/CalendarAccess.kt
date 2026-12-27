package app.taktfahrplan.feature.schedule.calendar

import android.content.res.Resources
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.feature.schedule.R
import kotlin.math.roundToInt
import app.taktfahrplan.core.ui.R as CoreUiR

/** What the calendar shows since it last came to rest, for whoever does not see it: from when to when, and how much of it. */
internal fun CalendarZoomState.spokenView(resources: Resources): String {
    val day = day ?: return ""
    val minutes = minutesAtRest
    val level = when (level) {
        ZoomLevel.Overview -> R.string.calendar_level_overview
        ZoomLevel.Titles -> R.string.calendar_level_titles
        ZoomLevel.Details -> R.string.calendar_level_details
    }
    val times = resources.getString(
        CoreUiR.string.time_range,
        formatTime(day.instantAt(minutes.start.toStep())),
        formatTime(day.instantAt(minutes.endInclusive.toStep())),
    )
    return listOf(times, resources.getString(level)).joinToString()
}

private fun Float.toStep(): Float = (this / STRIP_STEP).roundToInt() * STRIP_STEP.toFloat()

/** Page up, page down, plus and minus. The arrows go from block to block. */
internal fun Modifier.calendarKeys(state: CalendarZoomState, onMove: (suspend () -> Unit) -> Unit): Modifier = onKeyEvent { event ->
    val movement: suspend () -> Unit = when (event.key) {
        Key.PageUp -> { { state.turnPages(Offset(0f, -1f)) } }
        Key.PageDown -> { { state.turnPages(Offset(0f, 1f)) } }
        Key.Plus, Key.Equals, Key.NumPadAdd -> { { state.animateTo(state.nextLevel(), state.focusOfButtons()) } }
        Key.Minus, Key.NumPadSubtract -> { { state.animateTo(state.previousLevel(), state.focusOfButtons()) } }
        else -> return@onKeyEvent false
    }
    if (event.type == KeyEventType.KeyDown) onMove(movement)
    true
}
