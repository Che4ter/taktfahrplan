package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.ui.formatTime
import kotlin.math.abs

/** Hour labels need this much space, in lines of text. */
private const val LINES_PER_LABEL = 1.7f

/** Hours of the day after which a label may follow, so that the ones that are left are round. */
private val labelSteps = listOf(1, 2, 3, 6)

private const val HALF_HOUR = 30
private const val QUARTER_HOUR = 15

/** Marks that are closer together cannot be told apart. */
private val MarkDistance = 10.dp

/** The times of day at the left edge, with the current one marked. */
@Composable
internal fun TimeRail(day: CalendarDay, state: CalendarZoomState, style: CalendarStyle, modifier: Modifier = Modifier) {
    val hours = remember(day.day, day.first, day.last, style) {
        (day.first..day.last step MINUTES_PER_HOUR).associateWith { style.measure(formatTime(day.instantAt(it.toFloat())), style.body) }
    }
    // Only read while drawing, so that a new minute composes nothing again.
    val now by remember(day.day, state, style) {
        derivedStateOf { state.minuteOfNow?.let { style.measure(formatTime(day.instantAt(it)), style.title) } }
    }
    Spacer(
        modifier.clipToBounds().drawBehind {
            drawMarks(day, state, style)
            drawRail(hours, state.now, now, state, style)
        },
    )
}

/** Marks at the edge between the hours, a longer one for the half hour. */
private fun DrawScope.drawMarks(day: CalendarDay, state: CalendarZoomState, style: CalendarStyle) {
    val step = markStep(state.scale.minuteHeight, MarkDistance.toPx()) ?: return
    val nowY = state.now?.let { state.yOf(it) - state.headerHeight }
    for (minute in day.first..day.last step step) {
        val y = state.yOf(minute.toFloat()) - state.headerHeight
        val isBesideNow = nowY != null && abs(nowY - y) < style.lineHeight / 2 + 2.dp.toPx()
        if (minute % MINUTES_PER_HOUR == 0 || isBesideNow || y !in 0f..size.height) continue
        val length = if (minute % HALF_HOUR == 0) 10.dp else 5.dp
        drawLine(
            color = style.scheme.onSurfaceVariant,
            start = Offset(size.width - length.toPx(), y),
            end = Offset(size.width, y),
            strokeWidth = 1.5f.dp.toPx(),
        )
    }
}

/** The minutes between two marks that are at least [distance] apart, or `null` if not even half hours are. */
internal fun markStep(minuteHeight: Float, distance: Float): Int? =
    listOf(QUARTER_HOUR, HALF_HOUR).firstOrNull { it * minuteHeight >= distance }

private fun DrawScope.drawRail(
    hours: Map<Int, TextLayoutResult>,
    now: Float?,
    nowText: TextLayoutResult?,
    state: CalendarZoomState,
    style: CalendarStyle,
) {
    val step = labelStep(state.scale.minuteHeight, style.lineHeight)
    val nowY = now?.let { state.yOf(it) - state.headerHeight }
    hours.forEach { (minute, text) ->
        val y = state.yOf(minute.toFloat()) - state.headerHeight
        val isLabelled = (minute / MINUTES_PER_HOUR) % step == 0
        val isHidden = nowY != null && abs(nowY - y) < text.size.height
        if (!isLabelled || isHidden || y < -text.size.height || y > size.height) return@forEach
        // The first label would be cut in half.
        drawText(text, style.scheme.onSurfaceVariant, Offset(labelX(text), (y - text.size.height / 2).coerceAtLeast(0f)))
    }
    if (nowY == null || nowText == null) return
    val padding = 3.dp.toPx()
    val top = (nowY - nowText.size.height / 2)
    if (top < -nowText.size.height || top > size.height) return
    val left = labelX(nowText)
    drawRoundRect(
        color = style.colors.now,
        topLeft = Offset(left - padding, top.coerceAtLeast(0f)),
        size = Size(nowText.size.width + 2 * padding, nowText.size.height.toFloat()),
        cornerRadius = CornerRadius(style.radius),
    )
    drawText(nowText, style.colors.onNow, Offset(left, top.coerceAtLeast(0f)))
}

private fun DrawScope.labelX(text: TextLayoutResult) = size.width - text.size.width - 5.dp.toPx()

/** How many hours are between two labels. */
internal fun labelStep(minuteHeight: Float, lineHeight: Float): Int =
    labelSteps.firstOrNull { it * MINUTES_PER_HOUR * minuteHeight >= lineHeight * LINES_PER_LABEL } ?: labelSteps.last()

/** Lines for the hours and between the halls below the sessions, and the current time above them. */
internal fun Modifier.timeGrid(day: CalendarDay, state: CalendarZoomState, style: CalendarStyle): Modifier = drawWithContent {
    val scroll = Offset(state.scrollX, state.scrollY)
    val minuteHeight = state.scale.minuteHeight
    val line = 1.dp.toPx()
    val color = style.scheme.outlineVariant
    val step = labelStep(minuteHeight, style.lineHeight)
    for (minute in day.first..day.last step step * MINUTES_PER_HOUR) {
        val y = (minute - day.first) * minuteHeight - scroll.y
        if (y in 0f..size.height) drawLine(color, Offset(0f, y), Offset(size.width, y), line)
    }
    day.layout.groups.indices.drop(1).forEach { index ->
        val x = state.groupSpan(index).start - scroll.x
        if (x in 0f..size.width) drawLine(color, Offset(x, 0f), Offset(x, size.height), line)
    }
    val drawNow = { alpha: Float ->
        val y = ((state.now ?: day.first.toFloat()) - day.first) * minuteHeight - scroll.y
        if (state.now != null && y in 0f..size.height) {
            drawLine(style.colors.now, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), alpha = alpha)
        }
    }
    drawNow(1f)
    drawContent()
    // Lighter where it runs through the texts of the sessions.
    drawNow(0.5f)
}
