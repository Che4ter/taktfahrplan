package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.ui.R as CoreUiR
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.feature.schedule.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val HOURS_PER_LABEL = 3

/** The whole day at a glance. Dragging moves the calendar through it. */
@Composable
internal fun TimeScrubber(
    day: CalendarDay,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    modifier: Modifier = Modifier,
) {
    // Below the density of the day are the hours, so the height depends on the font size.
    val height = with(LocalDensity.current) { style.lineHeight.toDp() } + 40.dp
    Strip(day, colorMode, state, style, modifier.fillMaxWidth().padding(horizontal = 12.dp).height(height))
}

@Composable
private fun Strip(
    day: CalendarDay,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val colors = day.strip.layers.map { sessionColors(it.kind, it.track, colorMode).accent }
    val painter = remember(day, colors, style) { StripPainter(day, colors, style) }
    // Read in semantics only, so that moving the calendar does not compose.
    val inView by remember(state, day) {
        derivedStateOf {
            val minutes = state.minutesInView
            minutes.start.roundTo(STRIP_STEP)..minutes.endInclusive.roundTo(STRIP_STEP)
        }
    }
    val resources = LocalResources.current
    fun scrubTo(minute: Float) {
        val target = minute.coerceIn(day.first.toFloat(), day.last.toFloat())
        if (state.showsBars && state.motion != CalendarZoomState.Motion.Zoom) {
            scope.launch { state.zoomToTime(target) }
        } else {
            state.scrubTo(target)
        }
    }
    val description = stringResource(R.string.calendar_time)
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val isKeyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    Spacer(
        modifier
            .then(if (isFocused && isKeyboard) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.small) else Modifier)
            .onKeyEvent { event ->
                val hours = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                val middle = (state.minutesInView.start + state.minutesInView.endInclusive) / 2
                if (event.type == KeyEventType.KeyDown) scrubTo(middle + hours * MINUTES_PER_HOUR)
                true
            }
            .focusable(interactionSource = interactions)
            // The view can be at the edge of the screen, where a finger would else go back.
            .systemGestureExclusion()
            .semantics {
                contentDescription = description
                stateDescription = resources.getString(
                    CoreUiR.string.time_range,
                    formatTime(day.instantAt(inView.start)),
                    formatTime(day.instantAt(inView.endInclusive)),
                )
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = (inView.start + inView.endInclusive) / 2,
                    range = day.first.toFloat()..day.last.toFloat(),
                    steps = day.minutes / MINUTES_PER_HOUR - 1,
                )
                setProgress {
                    scrubTo(it)
                    true
                }
            }
            .pointerInput(day.day, day.first, day.last, state) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val scrub = Scrub(day.first, day.last, size.width.toFloat(), state.minutesInView, down.position.x)
                    if (scrub.jumps) scrubTo(scrub.minute)
                    horizontalDrag(down.id) { change ->
                        val hour = (scrub.minute / MINUTES_PER_HOUR).toInt()
                        scrub.moveBy(change.positionChange().x)
                        change.consume()
                        scrubTo(scrub.minute)
                        if ((scrub.minute / MINUTES_PER_HOUR).toInt() != hour) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                    }
                }
            }
            .drawBehind { with(painter) { draw(state.minutesInView, state.now) } },
    )
}

internal fun Float.roundTo(step: Int): Float = (this / step).roundToInt() * step.toFloat()

/** A finger on the strip. Inside of what is in view it holds on to that, elsewhere the view jumps to it. */
internal class Scrub(
    private val first: Int,
    private val last: Int,
    private val width: Float,
    inView: ClosedFloatingPointRange<Float>,
    x: Float,
) {
    val jumps: Boolean = first + x / width * (last - first) !in inView || inView.endInclusive - inView.start >= last - first

    /** The time in the middle of the view. */
    var minute: Float = if (jumps) first + x / width * (last - first) else (inView.start + inView.endInclusive) / 2
        private set

    fun moveBy(x: Float) {
        minute = (minute + x / width * (last - first)).coerceIn(first.toFloat(), last.toFloat())
    }
}

private class StripPainter(private val day: CalendarDay, private val colors: List<Color>, private val style: CalendarStyle) {
    private val labels: Map<Int, TextLayoutResult> = (day.first..day.last step MINUTES_PER_HOUR)
        .filter { (it / MINUTES_PER_HOUR) % HOURS_PER_LABEL == 0 }
        .associateWith { style.measure(formatTime(day.instantAt(it.toFloat())), style.body) }

    /** What is firm lies on top of what is not. */
    private val plan = day.strip.plan.sortedBy { it.isFirm }

    fun DrawScope.draw(inView: ClosedFloatingPointRange<Float>, now: Float?) {
        val planHeight = 5.dp.toPx()
        val top = 4.dp.toPx()
        val bottom = size.height - style.lineHeight - 4.dp.toPx()
        drawDensity(top + planHeight + 2.dp.toPx(), bottom)
        drawPlan(top, planHeight)
        drawWindow(inView, top - 2.dp.toPx(), bottom + 2.dp.toPx())
        now?.let { drawLine(style.colors.now, Offset(xOf(it), top - 2.dp.toPx()), Offset(xOf(it), bottom + 2.dp.toPx()), 2.dp.toPx()) }
        drawLabels(bottom + 3.dp.toPx())
    }

    private fun DrawScope.xOf(minute: Float) = (minute - day.first) / day.minutes * size.width

    private fun DrawScope.drawDensity(top: Float, bottom: Float) {
        val peak = day.strip.peak
        if (peak == 0) return
        val step = size.width * STRIP_STEP / day.minutes
        val bar = (step - 1.dp.toPx()).coerceAtLeast(step / 2)
        repeat(day.minutes / STRIP_STEP) { index ->
            var y = bottom
            day.strip.layers.forEachIndexed { layer, sessions ->
                val height = sessions.counts[index] * (bottom - top) / peak
                if (height > 0f) drawRect(colors[layer], Offset(index * step, y - height), Size(bar, height))
                y -= height
            }
        }
    }

    private fun DrawScope.drawPlan(top: Float, height: Float) = plan.forEach { span ->
        val left = xOf(span.from).coerceAtLeast(0f)
        val right = xOf(span.until).coerceAtMost(size.width)
        val area = Size((right - left - 1.dp.toPx()).coerceAtLeast(2.dp.toPx()), height)
        drawRoundRect(if (span.isFirm) style.colors.plan else style.scheme.surface, Offset(left, top), area, CornerRadius(height / 3))
        drawRoundRect(style.colors.planOutline, Offset(left, top), area, CornerRadius(height / 3), Stroke(1.dp.toPx()))
    }

    private fun DrawScope.drawWindow(inView: ClosedFloatingPointRange<Float>, top: Float, bottom: Float) {
        val left = xOf(inView.start.coerceAtLeast(day.first.toFloat()))
        val right = xOf(inView.endInclusive.coerceAtMost(day.last.toFloat()))
        val stroke = 2.dp.toPx()
        // What is out of view steps back.
        val veil = style.scheme.surface.copy(alpha = 0.55f)
        drawRect(veil, Offset(0f, top), Size(left, bottom - top))
        drawRect(veil, Offset(right, top), Size(size.width - right, bottom - top))
        drawRoundRect(
            color = style.scheme.onSurface,
            topLeft = Offset(left + stroke / 2, top),
            size = Size((right - left - stroke).coerceAtLeast(stroke), bottom - top),
            cornerRadius = CornerRadius(style.radius),
            style = Stroke(stroke),
        )
    }

    private fun DrawScope.drawLabels(top: Float) {
        var free = 0f
        labels.forEach { (minute, text) ->
            val x = (xOf(minute.toFloat()) - text.size.width / 2).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
            if (x < free) return@forEach
            drawText(text, style.scheme.onSurfaceVariant, Offset(x, top))
            free = x + text.size.width + 8.dp.toPx()
        }
    }
}
