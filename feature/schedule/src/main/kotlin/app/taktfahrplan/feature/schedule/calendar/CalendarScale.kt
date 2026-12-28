package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.taktfahrplan.feature.schedule.ToolbarClearance
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The stops of the zoom. Everything between them is possible too, as long as the texts are not half faded. */
internal enum class ZoomLevel(val zoom: Float) {
    Overview(0f),

    /** As many rooms as have space for the start of a title. Not every pane has it, see [ScalePath.has]. */
    ShortTitles(0.7f),
    Titles(1f),
    Details(2f),
}

/** A bit beyond [ZoomLevel.Details], for short sessions. Only fingers get there. */
internal const val MAX_ZOOM = 2.75f

/** A text in less space is left out. In lines, because that grows with the font. */
internal const val NARROWEST_TEXT_IN_LINES = 2.4f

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

    val shortTitlesColumn = with(density) { 72.dp.toPx() } * growth

    /** A column in which every block has room for a text, with the padding of the block and the steps of its width. */
    val narrowestTextColumn = lineHeight * NARROWEST_TEXT_IN_LINES + with(density) { (2 * 7 + 8).dp.toPx() } + gap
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

    /** The least width that surely is a card, whatever the rounding does. */
    fun surelyCard(startOfCards: Float): Float = startOfCards + (wide - narrow) * 1.05f
}

/**
 * The scale at every zoom, for a pane of a certain size and a day with [columns] columns and [minutes] minutes.
 * Columns and minutes have a scale of their own at every level, and each grows evenly from one level to the next.
 */
internal class ScalePath(private val metrics: CalendarMetrics, width: Float, height: Float, columns: Float, minutes: Int) {
    /** The levels that this pane has, each with its scale. */
    private val stops: List<Pair<ZoomLevel, Scale>>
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
        stops = listOfNotNull(
            ZoomLevel.Overview to overview,
            shortTitles(width, overview, titles)?.let { ZoomLevel.ShortTitles to it },
            ZoomLevel.Titles to titles,
            ZoomLevel.Details to details,
        )
    }

    /** `null` if the overview or the titles already have columns of about that width, as with few columns. */
    private fun shortTitles(pane: Float, overview: Scale, titles: Scale): Scale? {
        val column = maxOf(
            columnShowing(pane, metrics.shortTitlesColumn, PEEK_AT_SHORT_TITLES),
            metrics.surelyCard(startOfCards),
            metrics.narrowestTextColumn,
        )
        if (column <= overview.columnWidth / CLOSEST_LEVELS || column >= titles.columnWidth * CLOSEST_LEVELS) return null
        // Where the level is about to go, it already has the scale that the zoom has without it. So nothing jumps while a hall unfolds.
        val without = overview.columnWidth * (titles.columnWidth / overview.columnWidth).pow(ZoomLevel.ShortTitles.zoom)
        val leaving = ((overview.columnWidth / column - LEAVES_FROM) / (LEAVES_UNTIL - LEAVES_FROM)).coerceIn(0f, 1f)
        val width = column * (maxOf(without, column) / column).pow(leaving)
        val part = ln(width / overview.columnWidth) / ln(titles.columnWidth / overview.columnWidth)
        return Scale(width, overview.minuteHeight * (titles.minuteHeight / overview.minuteHeight).pow(part))
    }

    fun has(level: ZoomLevel): Boolean = stops.any { it.first == level }

    /** 0 for a bar, 1 for a card, and between them while zooming. The overview is always one of the two. */
    fun cardness(columnWidth: Float): Float = metrics.cardness(columnWidth, startOfCards)

    /** The names of the rooms need the width of cards. */
    fun headerHeight(columnWidth: Float): Float = metrics.hallRow + metrics.roomRow * cardness(columnWidth)

    fun at(zoom: Float): Scale {
        val from = stops.indexOfLast { it.first.zoom <= zoom }.coerceIn(0, stops.lastIndex - 1)
        val (levelA, a) = stops[from]
        val (levelB, b) = stops[from + 1]
        val part = (zoom - levelA.zoom) / (levelB.zoom - levelA.zoom)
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
            val from = stops.indexOfLast { if (rest > 0) it.first.zoom <= at else it.first.zoom < at }.coerceIn(0, stops.lastIndex - 1)
            val (levelA, a) = stops[from]
            val (levelB, b) = stops[from + 1]
            // Levels that hardly differ in time still take some spreading of the fingers.
            val perZoom = maxOf(ln(b.minuteHeight / a.minuteHeight) / (levelB.zoom - levelA.zoom), LEAST_LOG_PER_ZOOM)
            val end = when {
                rest <= 0 -> levelA.zoom
                from + 1 < stops.lastIndex -> levelB.zoom
                else -> MAX_ZOOM
            }
            val target = at + rest / perZoom
            if (rest > 0 && target <= end || rest <= 0 && target >= end) return target
            if (end == MAX_ZOOM || end == 0f) return end
            rest -= (end - at) * perZoom
            at = end
        }
    }

    private companion object {
        const val PEEK_AT_SHORT_TITLES = 0.1f
        const val PEEK_AT_TITLES = 0.25f
        const val PEEK_AT_DETAILS = 0.15f
        val LEAST_LOG_PER_ZOOM = ln(1.3f)

        /** Columns that differ by less look like the same level. */
        const val CLOSEST_LEVELS = 0.8f

        /** How wide the columns of the overview are, as a share of those with short titles, while that level leaves. */
        const val LEAVES_FROM = 0.64f
        const val LEAVES_UNTIL = 0.7f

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
