package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.taktfahrplan.feature.schedule.ToolbarClearance
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The stops of the zoom. Everything between them is possible too. */
internal enum class ZoomLevel { Overview, Titles, Details }

internal fun ZoomLevel.zoom(): Float = ordinal.toFloat()

/** A bit beyond [ZoomLevel.Details], for short sessions. Only fingers get there. */
internal const val MAX_ZOOM = 2.75f

/** How large a column and a minute are, in pixels. */
internal data class Scale(val columnWidth: Float, val minuteHeight: Float)

/** Sizes in pixels that only change with the density and the font size. */
internal class CalendarMetrics(density: Density, val railWidth: Float, val lineHeight: Float) {
    /** Larger text gets more space, but less than it needs to show the same: a phone would be left with one column. */
    private val growth = 1 + (density.fontScale.coerceAtLeast(1f) - 1) * 0.5f

    val hallRow = with(density) { maxOf(24.dp.toPx(), lineHeight + 6.dp.toPx()) }
    val roomRow = with(density) { lineHeight + 6.dp.toPx() }
    val gap = with(density) { 1.5f.dp.toPx() }

    /** Bars lie closer together than cards. */
    fun gapOf(cardness: Float): Float = gap * lerp(0.35f, 1f, cardness)

    /** The last hour ends above the toolbar. */
    val bottomPadding = with(density) { ToolbarClearance.toPx() }

    /** The last column does not touch the edge of the pane. */
    val endPadding = with(density) { 6.dp.toPx() }

    /** In less there is no room for a number. Then the overview scrolls, as on a phone in landscape. */
    val shortestHour = with(density) { 12.dp.toPx() }

    /** Up to [narrow] a block is a coloured bar, from [wide] on it can be a card with text. */
    private val narrow = with(density) { 44.dp.toPx() }
    private val wide = with(density) { 64.dp.toPx() }

    val titlesColumn = with(density) { 112.dp.toPx() } * growth
    val detailsColumn = with(density) { 168.dp.toPx() } * growth
    val widestColumn = with(density) { 280.dp.toPx() }
    val widestOverviewColumn = with(density) { 200.dp.toPx() }

    /** 40 minutes have room for five lines. */
    val titlesMinute = with(density) { 2.25f.dp.toPx() } * growth
    val detailsMinute = with(density) { 3.dp.toPx() } * growth

    /** The width at which bars start to turn into cards, if the whole day rests with [overviewColumn]. */
    fun startOfCards(overviewColumn: Float): Float = if (overviewColumn < wide) maxOf(narrow, overviewColumn) else narrow

    /** 0 for a bar, 1 for a card, and between them while zooming. */
    fun cardness(columnWidth: Float, startOfCards: Float): Float =
        ((columnWidth - startOfCards) / (wide - narrow)).coerceIn(0f, 1f)
}

/**
 * The scale at every zoom, for a pane of a certain size and a day with [columns] columns and [minutes] minutes.
 * Columns and minutes have a scale of their own at every level, and each grows evenly from one level to the next.
 */
internal class ScalePath(private val metrics: CalendarMetrics, width: Float, height: Float, columns: Float, minutes: Int) {
    private val levels: List<Scale>
    private val startOfCards: Float

    init {
        val fitting = (width - metrics.endPadding) / columns.coerceAtLeast(1f)
        val overviewColumn = fitting.coerceIn(1f, metrics.widestOverviewColumn)
        startOfCards = metrics.startOfCards(overviewColumn)
        val body = height - headerHeight(overviewColumn) - metrics.bottomPadding
        val overview = Scale(overviewColumn, (body / minutes).coerceIn(metrics.shortestHour / MINUTES_PER_HOUR, metrics.titlesMinute))
        // Few columns share the whole width.
        val spread = fitting.coerceAtMost(metrics.widestColumn)
        val titles = Scale(
            columnWidth = maxOf(columnShowing(width, metrics.titlesColumn, PEEK_AT_TITLES), spread, overviewColumn),
            minuteHeight = metrics.titlesMinute,
        )
        val details = Scale(
            columnWidth = maxOf(columnShowing(width, metrics.detailsColumn, PEEK_AT_DETAILS), titles.columnWidth),
            minuteHeight = metrics.detailsMinute,
        )
        levels = listOf(overview, titles, details)
    }

    /** 0 for a bar, 1 for a card, and between them while zooming. The overview is always one of the two. */
    fun cardness(columnWidth: Float): Float = metrics.cardness(columnWidth, startOfCards)

    /** The names of the rooms need the width of cards. */
    fun headerHeight(columnWidth: Float): Float = metrics.hallRow + metrics.roomRow * cardness(columnWidth)

    fun at(zoom: Float): Scale {
        val from = zoom.toInt().coerceIn(0, levels.lastIndex - 1)
        val a = levels[from]
        val b = levels[from + 1]
        val part = zoom - from
        return Scale(
            columnWidth = a.columnWidth * (b.columnWidth / a.columnWidth).pow(part),
            minuteHeight = a.minuteHeight * (b.minuteHeight / a.minuteHeight).pow(part),
        )
    }

    /** The zoom at which a minute is [factor] times as high as at [zoom]. The columns follow in their own proportion. */
    fun zoomed(zoom: Float, factor: Float): Float {
        var rest = ln(factor)
        var at = zoom
        while (true) {
            val from = (if (rest > 0) floor(at) else ceil(at) - 1).toInt().coerceIn(0, levels.lastIndex - 1)
            // Levels that hardly differ in time still take some spreading of the fingers.
            val perLevel = maxOf(ln(levels[from + 1].minuteHeight / levels[from].minuteHeight), LEAST_LOG_PER_LEVEL)
            val end = when {
                rest <= 0 -> from.toFloat()
                from + 1 < levels.lastIndex -> from + 1f
                else -> MAX_ZOOM
            }
            val target = at + rest / perLevel
            if (rest > 0 && target <= end || rest <= 0 && target >= end) return target
            if (end == MAX_ZOOM || end == 0f) return end
            rest -= (end - at) * perLevel
            at = end
        }
    }

    private companion object {
        const val PEEK_AT_TITLES = 0.25f
        const val PEEK_AT_DETAILS = 0.15f
        val LEAST_LOG_PER_LEVEL = ln(1.3f)

        /** A whole number of columns of about [ideal], and a bit of the next one to show that there is more. */
        fun columnShowing(width: Float, ideal: Float, peek: Float): Float =
            width / ((width / ideal - peek).roundToInt().coerceAtLeast(1) + peek)
    }
}

/** Where a movement that would end at [column] comes to rest: at a whole column, or at the end of the calendar. */
internal fun snappedColumn(column: Float, end: Float): Float {
    val whole = column.roundToInt().toFloat()
    return if (whole >= end || abs(end - column) < abs(whole - column)) end else whole.coerceAtLeast(0f)
}
