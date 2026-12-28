package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.util.lerp
import app.taktfahrplan.core.model.CalendarLayout
import app.taktfahrplan.core.model.HallGroup
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

/** How much of the pane lies above the current time after a jump to it. */
private const val SHARE_ABOVE_NOW = 0.25f

/** This part of the hour before is also in view when the calendar opens at the current time. */
internal const val MINUTES_BEFORE_NOW = 45f

/** Picks in a folded hall leave this part of the cells below them free. A bar needs more of it for its number. */
internal fun overlayStart(cardness: Float): Float = lerp(0.64f, 0.5f, cardness)

/**
 * Which part of the calendar is in view, and how large. The position is kept as a time and a column and not in pixels,
 * so it survives another zoom, another size of the pane and another day.
 *
 * Read the position and the scale only in layout or draw: they change with every frame.
 */
internal class CalendarZoomState(
    zoom: Float = ZoomLevel.Titles.zoom,
    top: Float? = null,
    left: Float = 0f,
    /** Where the running or interrupted animation goes, `null` if there is none. */
    private var zoomTarget: ZoomLevel? = null,
) {
    /** From 0 for [ZoomLevel.Overview] to 2 for [ZoomLevel.Details], and a bit further. */
    var zoom by mutableFloatStateOf(zoom)
        private set

    /** The minute at the upper edge. `NaN` until a day is shown that starts at the current time. */
    private var top by mutableFloatStateOf(top ?: Float.NaN)

    /** The column at the left edge. */
    private var left by mutableFloatStateOf(left)

    /** Moves everything. The pane sets the one of the theme. */
    var motionSpec: AnimationSpec<Float> = snap()

    // Everything below comes from the pane.

    var day by mutableStateOf<CalendarDay?>(null)
        private set
    private var metrics by mutableStateOf<CalendarMetrics?>(null)
    private var size by mutableStateOf(Size.Zero)

    // Folding

    private var columnMap by mutableStateOf<ColumnMap?>(null)
    private var foldProgress by mutableFloatStateOf(1f)
    private var pendingFold: Fold? = null

    private class Fold(val from: Float, val to: Float)

    private val totalColumns by derivedStateOf { columnMap?.total(foldProgress) ?: 1f }

    // Scale

    private val path by derivedStateOf {
        val metrics = metrics
        val day = day
        if (metrics == null || day == null || size == Size.Zero) return@derivedStateOf null
        ScalePath(metrics, size.width - metrics.railWidth, size.height, totalColumns, day.minutes)
    }

    val scale: Scale by derivedStateOf { path?.at(this.zoom) ?: Scale(1f, 1f) }

    /** The closest level, but bars are never called titles. */
    val level: ZoomLevel by derivedStateOf {
        if (showsBars) ZoomLevel.Overview else levels.minBy { abs(it.zoom - this.zoom) }
    }

    /** The levels that this pane has. */
    private val levels: List<ZoomLevel>
        get() = ZoomLevel.entries.filter { path?.has(it) != false }

    val canZoomIn: Boolean by derivedStateOf { this.zoom < ZoomLevel.Details.zoom - ZOOM_TOLERANCE }
    val canZoomOut: Boolean by derivedStateOf { this.zoom > ZOOM_TOLERANCE }

    /** 0 while the columns are too narrow for text, 1 once they are cards. */
    val cardness: Float by derivedStateOf { path?.cardness(scale.columnWidth) ?: 0f }

    val headerHeight: Float by derivedStateOf { path?.headerHeight(scale.columnWidth) ?: 0f }

    // Position

    private val first: Int
        get() = day?.first ?: 0
    private val bodyWidth: Float
        get() = (size.width - (metrics?.railWidth ?: 0f)).coerceAtLeast(0f)
    private val bodyHeight: Float
        get() = (size.height - headerHeight).coerceAtLeast(0f)

    val maxScrollX: Float
        get() = (totalColumns * scale.columnWidth + (metrics?.endPadding ?: 0f) - bodyWidth).coerceAtLeast(0f)
    val maxScrollY: Float
        get() = ((day?.minutes ?: 0) * scale.minuteHeight + (metrics?.bottomPadding ?: 0f) - bodyHeight).coerceAtLeast(0f)
    val scrollX: Float
        get() = (left * scale.columnWidth).coerceIn(0f, maxScrollX)
    val scrollY: Float
        get() = if (top.isNaN()) 0f else ((top - first) * scale.minuteHeight).coerceIn(0f, maxScrollY)

    /** The left column when the calendar is scrolled to its end. */
    val lastLeft: Float
        get() = maxScrollX / scale.columnWidth

    /** The times in view. */
    val minutesInView: ClosedFloatingPointRange<Float>
        get() = minuteAt(headerHeight)..minuteAt(size.height).coerceAtMost((day?.last ?: 0).toFloat())

    /** The times in view when the calendar last came to rest, so that a screen reader does not speak while it moves. */
    var minutesAtRest: ClosedFloatingPointRange<Float> by mutableStateOf(0f..0f)
        private set

    /** Keeps [minutesAtRest] for as long as the calendar is shown. */
    suspend fun noteRests() = snapshotFlow { if (motion == Motion.None && !isHeld) minutesInView else null }
        .filterNotNull()
        .collect { minutesAtRest = it }

    /** The time at the height [y] of the pane. */
    fun minuteAt(y: Float): Float = first + (y - headerHeight + scrollY) / scale.minuteHeight

    /** The column at [x] in the pane. */
    fun columnAt(x: Float): Float = (x - railWidth + scrollX) / scale.columnWidth

    /** Where [minute] is in the pane. */
    fun yOf(minute: Float): Float = headerHeight + (minute - first) * scale.minuteHeight - scrollY

    private val railWidth: Float
        get() = metrics?.railWidth ?: 0f

    /** Where [item] is in the whole calendar, with a gap to its neighbours. */
    fun boundsOf(item: CalendarItem): Rect = geometry()?.boundsOf(item) ?: Rect.Zero

    /** The state as of now, for the bounds of many items. */
    private fun geometry(): Geometry? {
        val metrics = metrics ?: return null
        val gap = metrics.gapOf(cardness)
        return Geometry(columnMap ?: return null, foldProgress, scale, first, gap, overlayStart(cardness))
    }

    private class Geometry(val map: ColumnMap, val fold: Float, val scale: Scale, val first: Int, val gap: Float, val overlayStart: Float) {
        fun boundsOf(item: CalendarItem): Rect {
            if (!map.hasColumn(item.column)) return Rect.Zero
            var left = map.left(item.column, fold)
            var width = map.width(item.column, fold)
            (item as? SessionItem)?.overlay?.let { overlay ->
                left += width * overlayStart
                width *= (1 - overlayStart) / overlay.lanes
                left += width * overlay.lane
            }
            return Rect(
                left = left * scale.columnWidth + gap,
                top = (item.from - first) * scale.minuteHeight + gap,
                right = (left + width) * scale.columnWidth - gap,
                bottom = (item.until - first) * scale.minuteHeight - gap,
            )
        }
    }

    /** From where to where the group [index] reaches in the whole calendar. */
    fun groupSpan(index: Int): ClosedFloatingPointRange<Float> {
        val map = columnMap?.takeIf { it.hasGroup(index) } ?: return 0f..0f
        val start = map.groupLeft(index, foldProgress) * scale.columnWidth
        return start..start + map.groupWidth(index, foldProgress) * scale.columnWidth
    }

    /** The indices of the items in or near the pane. Changes far less often than the position. */
    val visibleItems: List<Int> by derivedStateOf {
        val day = day ?: return@derivedStateOf emptyList()
        // Composed ahead, so that a fling does not have to compose what is already in view.
        val aheadX = minOf(scale.columnWidth, bodyWidth / 2) * COMPOSED_AHEAD
        val aheadY = bodyHeight / 2 * COMPOSED_AHEAD
        val area = Rect(scrollX - aheadX, scrollY - aheadY, scrollX + bodyWidth + aheadX, scrollY + bodyHeight + aheadY)
        val geometry = geometry() ?: return@derivedStateOf emptyList()
        day.items.indices.filter { geometry.boundsOf(day.items[it]).overlaps(area) }
    }

    // What the pane tells

    /** Shows the same part of the calendar as [other], which shows another day, or the part to which [other] zooms. */
    fun continueFrom(other: CalendarZoomState) {
        stop()
        zoom = other.zoom
        zoomedFrom = other.zoomedFrom
        zoomTarget = other.zoomTarget
        top = other.top
        left = other.left
        size = other.size
        metrics = other.metrics
        columnMap = other.columnMap
        foldProgress = 1f
        pendingFold = null
        day = other.day
        if (other.motion == Motion.Zoom) {
            zoom = other.zoomTarget?.zoom ?: other.zoom
            other.zoomAnchor?.let { hold(it, other.zoomShift) }
        }
    }

    /** What the constructor takes. */
    fun saved(): List<Float> = listOf(zoom, top, left, zoomTarget?.ordinal?.toFloat() ?: NO_TARGET)

    /** Lets the next day that is shown start at the current time, as if it was the first one. */
    fun startAgain() {
        stop()
        top = Float.NaN
    }

    /** Brings [minute] to the upper edge. */
    fun startAt(minute: Float) {
        stop()
        top = minute
    }

    /** The current time, or the closest one that [day] shows. `null` on another day. */
    private var closestToNow by mutableStateOf<Float?>(null)

    /** The current time, or `null` if [day] does not show it. */
    val minuteOfNow: Float?
        get() = day?.let { day -> closestToNow?.takeIf { it > day.first && it < day.last } }

    /**
     * Shows [newDay] at the same time of the day, with [closestToNow] as the current time in it. Halls that only fold or
     * unfold are still to be moved with [settleFold].
     */
    fun show(newDay: CalendarDay, closestToNow: Float?) {
        val old = day
        val nowBefore = if (old?.day == newDay.day) minuteOfNow else null
        this.closestToNow = closestToNow
        if (top.isNaN()) top = closestToNow?.minus(MINUTES_BEFORE_NOW) ?: newDay.first.toFloat()
        if (newDay == old) return
        val layout = newDay.layout
        var columnsBefore: CalendarLayout? = null
        if (old == null) {
            columnMap = ColumnMap(layout, layout)
        } else if (old.layout != layout) {
            val target = layout.sameColumn(left, old.layout)
            if (old.day == newDay.day && layout.differsOnlyInFolding(old.layout)) {
                columnMap = ColumnMap(old.layout, layout)
                foldProgress = 0f
                pendingFold = Fold(left, unfoldedGroup(old, newDay) ?: target)
            } else {
                columnMap = ColumnMap(layout, layout)
                foldProgress = 1f
                pendingFold = null
                left = target
                columnsBefore = old.layout
            }
        }
        day = newDay
        if (nowBefore == null) now = minuteOfNow
        columnsBefore?.let(::holdSameColumn)
    }

    /** Where the line for the current time is. */
    var now: Float? by mutableStateOf(null)
        private set

    /** Moves the line to where the clock is. */
    suspend fun glideToNow() {
        val end = minuteOfNow
        val start = now
        if (start != null && end != null) animate(start, end, animationSpec = motionSpec) { value, _ -> now = value }
        now = end
    }

    /** The size of the blocks. They spring once when they turn from bars into cards. */
    var blockScale by mutableFloatStateOf(1f)
        private set

    /** Blocks that turn from bar to card or back, because the zoom gives them room for a text or takes it. */
    val fades = CardFades()

    /** Runs for as long as the calendar is shown. */
    suspend fun springIntoCards(spec: AnimationSpec<Float>) =
        snapshotFlow { showsBars }.drop(1).collectLatest { bars ->
            // Inwards, because there is no room for more between the blocks.
            try {
                if (!bars) animate(1f, 1f, -CARD_IMPULSE, spec) { value, _ -> blockScale = value.coerceAtMost(1f) }
            } finally {
                blockScale = 1f
            }
        }

    /** A hall that unfolds comes to the left edge, so that as many of its rooms as possible are in view. */
    private fun unfoldedGroup(old: CalendarDay, new: CalendarDay): Float? =
        new.layout.groups.zip(old.layout.groups)
            .firstOrNull { (after, before) -> after is HallGroup.Expanded && before is HallGroup.Collapsed }
            ?.first?.firstColumn?.toFloat()?.takeIf { level != ZoomLevel.Overview }

    /** Moves the halls that were folded or unfolded to their new place. */
    suspend fun settleFold() {
        val fold = pendingFold ?: return
        try {
            animateProgress { value ->
                val progress = value.coerceIn(0f, columnMap?.farthest ?: 1f)
                // Added to what a finger does at the same time.
                left += (fold.to - fold.from) * (progress - foldProgress)
                foldProgress = progress
            }
        } finally {
            if (pendingFold === fold) {
                left += (fold.to - fold.from) * (1 - foldProgress)
                foldProgress = 1f
                pendingFold = null
            }
        }
    }

    fun measured(newSize: Size, newMetrics: CalendarMetrics) {
        size = newSize
        metrics = newMetrics
    }

    // Movement

    /** What moves on its own at the moment. */
    var motion by mutableStateOf(Motion.None)
        private set

    /** Whether a finger is on the calendar. The gestures set it. */
    var isHeld by mutableStateOf(false)
    private var moving: Job? = null

    enum class Motion { None, Scroll, Zoom }

    /** Whether the blocks are only bars. A finger cannot tell them apart. */
    val showsBars: Boolean by derivedStateOf { cardness < 0.5f }

    /** Runs [block], which moves the calendar, and ends every other movement. */
    suspend fun move(kind: Motion, block: suspend () -> Unit) {
        stop()
        coroutineScope {
            val job = coroutineContext.job
            moving = job
            motion = kind
            try {
                block()
            } finally {
                if (moving === job) {
                    moving = null
                    motion = Motion.None
                }
            }
        }
    }

    fun stop() {
        moving?.cancel()
        moving = null
        motion = Motion.None
    }

    /** Moves the view by [delta] pixels, as far as the calendar goes. Returns how far that was. */
    fun scrollBy(delta: Offset): Offset {
        val x = scrollX
        val y = scrollY
        left = (x + delta.x).coerceIn(0f, maxScrollX) / scale.columnWidth
        top = first + (y + delta.y).coerceIn(0f, maxScrollY) / scale.minuteHeight
        return Offset(scrollX - x, scrollY - y)
    }

    /** The first finger is on the calendar. It can catch an animation, but one that is long over has nothing to do with it. */
    fun touch() {
        if (motion != Motion.Zoom && !isHalfFaded) zoomTarget = null
    }

    /** Fingers begin to zoom. */
    fun startZoom() {
        stop()
        zoomedFrom = zoom
    }

    /** Spreads the time by [factor]. What is at [focus] stays there. */
    fun zoomBy(factor: Float, focus: Offset) {
        val path = path ?: return
        val anchor = anchorAt(focus)
        zoom = path.zoomed(zoom, factor)
        hold(anchor)
    }

    /** Where the fingers began to zoom, or where an animation is or was interrupted. */
    private var zoomedFrom = zoom

    /** Brings the calendar to rest after fingers zoomed it. */
    suspend fun settle() {
        val center = Offset(railWidth + bodyWidth / 2, headerHeight + bodyHeight / 2)
        when {
            zoom == 0f -> Unit
            zoom < ALMOST_OVERVIEW -> animateTo(ZoomLevel.Overview, center)
            // Half faded texts are good for a moment only.
            isHalfFaded -> animateTo(readableLevel(), center)
            else -> move(Motion.Scroll) { snapToColumn(scrollX, 0f) }
        }
    }

    /**
     * Where a zoom with half faded texts goes on to, which is never back to where the fingers began.
     * An animation that was interrupted goes to its end, unless fingers clearly turned it round.
     */
    private fun readableLevel(): ZoomLevel {
        val moved = zoom - zoomedFrom
        val hasMoved = abs(moved) > ZOOM_TOLERANCE
        val caught = zoomTarget?.takeIf { it in levels }
        if (caught != null && (!hasMoved || (caught.zoom > zoom) == (moved > 0))) return caught
        val firstWithTexts = levels.first { it != ZoomLevel.Overview }
        // Most of the way of the fingers would be undone.
        val isAlmostBack = zoomedFrom - firstWithTexts.zoom < maxOf(-moved * LEAST_SHARE_KEPT, ZOOM_TOLERANCE)
        return if (hasMoved && moved < 0 && isAlmostBack) ZoomLevel.Overview else firstWithTexts
    }

    private val isHalfFaded: Boolean
        get() = cardness > 0f && cardness < 1f

    private val isAtRest: Boolean
        get() = motion == Motion.None && !isHeld && foldProgress == 1f

    /** Whether nothing moves and the zoom is still where it must not stay. */
    private val needsToSettle: Boolean
        get() = isAtRest && path != null && zoom > 0f && (zoom < ALMOST_OVERVIEW || isHalfFaded && zoom < ZoomLevel.Titles.zoom)

    /**
     * Never lets the calendar rest with half faded texts, whatever ended the last movement or changed the columns.
     * Runs for as long as the calendar is shown.
     */
    suspend fun keepReadable(): Unit = coroutineScope {
        while (true) {
            val _ = snapshotFlow { needsToSettle }.first { it }
            // A child, because whatever interrupts it cancels only that.
            launch { if (needsToSettle) settle() }.join()
        }
    }

    /** Whether columns come to rest at the left edge. */
    val snaps: Boolean by derivedStateOf { cardness > 0f }

    /** Moves the column closest to [target] to the left edge. */
    suspend fun snapToColumn(target: Float, velocity: Float) {
        if (!snaps) return
        val width = scale.columnWidth
        val end = snappedColumn(target / width, lastLeft) * width
        arriveAt(end) { animate(scrollX, end, velocity, motionSpec) { value, _ -> scrollBy(Offset(value - scrollX, 0f)) } }
    }

    private var arrival: Float? = null

    /** Runs [block], which moves the column at [end] to the left edge. */
    suspend fun arriveAt(end: Float, block: suspend () -> Unit) {
        arrival = end
        try {
            block()
        } finally {
            // The next movement may already have begun.
            if (arrival == end) arrival = null
        }
    }

    /** Whether the last bit of a column is left, which hardly anybody sees. The calendar looks as if it were at rest. */
    val isArriving: Boolean
        get() = arrival?.let { abs(it - scrollX) < scale.columnWidth * ARRIVED } == true

    /** Scrolls without a finger. */
    suspend fun animateScrollBy(distance: Offset) = move(Motion.Scroll) {
        val start = Offset(scrollX, scrollY)
        animateProgress { scrollBy(start + distance * it - Offset(scrollX, scrollY)) }
        snapToColumn(scrollX, 0f)
    }

    /** Scrolls by most of what is in view, as far as [pages] says to the right and down. */
    suspend fun turnPages(pages: Offset) {
        val columns = floor(bodyWidth / scale.columnWidth).coerceAtLeast(1f)
        animateScrollBy(Offset(pages.x * columns * scale.columnWidth, pages.y * uncoveredHeight * SHARE_OF_PAGE))
    }

    /** Scrolls only as far as [item] needs to be in view as a whole, or from its start if it is too large for that. */
    suspend fun reveal(item: CalendarItem) {
        val bounds = boundsOf(item)
        val way = Offset(
            x = wayTo(bounds.left, bounds.right, scrollX, bodyWidth),
            y = wayTo(bounds.top, bounds.bottom, scrollY, uncoveredHeight),
        )
        if (way != Offset.Zero) animateScrollBy(way)
    }

    private fun wayTo(start: Float, end: Float, scroll: Float, pane: Float): Float = when {
        start < scroll || end - start > pane -> start - scroll
        end > scroll + pane -> end - scroll - pane
        else -> 0f
    }

    /**
     * If no session is in view, moves to the nearest one: first to what comes later that day, then to what was earlier,
     * and to what is over only if nothing else is left. A running zoom ends first, and [isWanted] is asked after it.
     */
    suspend fun showNearestIfEmpty(animated: Boolean = true, isWanted: () -> Boolean = { true }) {
        val _ = snapshotFlow { path != null && isAtRest && !needsToSettle }.first { it }
        if (!isWanted()) return
        val geometry = geometry() ?: return
        val items = day?.items.orEmpty().map { it to geometry.boundsOf(it) }
        if (items.any { (_, bounds) -> isWideInView(bounds) && isHighInView(bounds) }) return

        val from = minuteAt(headerHeight)
        val until = minuteAt(headerHeight + uncoveredHeight)
        val (_, nearest) = items.minWithOrNull(
            compareBy<Pair<CalendarItem, Rect>> { (item) -> item.isPast }
                .thenBy { (item) -> item.until <= from }
                .thenBy { (item) -> maxOf(item.from - until, from - item.until, 0f) }
                .thenBy { (_, bounds) -> maxOf(bounds.left - (scrollX + bodyWidth), scrollX - bounds.right, 0f) }
                .thenBy { (item) -> item.from },
        ) ?: return
        val width = scale.columnWidth
        val x = when {
            isWideInView(nearest) -> scrollX
            snaps -> snappedColumn(nearest.left / width, lastLeft) * width
            else -> nearest.left
        }
        val y = if (isHighInView(nearest)) scrollY else nearest.top - bodyHeight * SHARE_ABOVE_NOW
        val way = Offset(x - scrollX, y - scrollY)
        if (animated) animateScrollBy(way) else scrollBy(way)
    }

    /** The body without what the toolbar covers. */
    private val uncoveredHeight: Float
        get() = bodyHeight - (metrics?.bottomPadding ?: 0f)

    private fun isWideInView(bounds: Rect) = isInView(bounds.left, bounds.right, scrollX, bodyWidth)

    private fun isHighInView(bounds: Rect) = isInView(bounds.top, bounds.bottom, scrollY, uncoveredHeight)

    /** Whether so much lies in the [pane] pixels after [scroll] that it is noticed, and not only an edge. */
    private fun isInView(start: Float, end: Float, scroll: Float, pane: Float): Boolean =
        minOf(end, scroll + pane) - maxOf(start, scroll) >= minOf(end - start, pane / 4) / 2

    private suspend fun animateProgress(block: (Float) -> Unit) =
        animate(0f, PROGRESS_STEPS, animationSpec = motionSpec) { value, _ -> block(value / PROGRESS_STEPS) }

    /** Zooms to [level] around [focus]. The columns end at a whole one, unless the whole day is shown. */
    suspend fun animateTo(level: ZoomLevel, focus: Offset) = animateTo(level, anchorAt(focus))

    /** Shows the current time, with titles if the whole day was in view or a zoom was on its way. */
    suspend fun goToNow() {
        val now = closestToNow ?: return
        val isOnItsWay = motion == Motion.Zoom && zoom < ZoomLevel.Titles.zoom
        if (level == ZoomLevel.Overview || isHalfFaded || isOnItsWay) {
            animateTo(ZoomLevel.Titles, Anchor(now, left, Offset(railWidth, 0f), SHARE_ABOVE_NOW))
        } else {
            move(Motion.Scroll) { goTo(now - bodyHeight * SHARE_ABOVE_NOW / scale.minuteHeight) }
        }
    }

    private suspend fun goTo(minute: Float) {
        val start = first + scrollY / scale.minuteHeight
        val target = minute.coerceIn(first.toFloat(), first + maxScrollY / scale.minuteHeight)
        animate(start, target, animationSpec = motionSpec) { value, _ -> top = value }
    }

    /** Puts [minute] in the middle. If the whole day is in view, there is nothing to scroll and [zoomToTime] helps. */
    fun scrubTo(minute: Float) {
        if (motion == Motion.Zoom) {
            zoomAnchor = zoomAnchor?.copy(minute = minute, share = MIDDLE)
        } else {
            stop()
            top = (minute - bodyHeight * MIDDLE / scale.minuteHeight)
                .coerceIn(first.toFloat(), first + maxScrollY / scale.minuteHeight)
        }
    }

    /** Shows titles with [minute] in the middle. */
    suspend fun zoomToTime(minute: Float) =
        animateTo(ZoomLevel.Titles, Anchor(minute, left, Offset(railWidth, 0f), MIDDLE))

    /** A point of the calendar and where in the pane it is. With a [share] this part of the height is above it. */
    private data class Anchor(val minute: Float, val column: Float, val focus: Offset, val share: Float? = null)

    /** What the running zoom holds on to, and how far its column still moves to the left so that the columns end at a whole one. */
    private var zoomAnchor: Anchor? = null
    private var zoomShift = 0f

    /** Lets the running zoom go on around the same hall as [before], although a filter gave it another column. */
    private fun holdSameColumn(before: CalendarLayout) {
        val anchor = zoomAnchor?.takeIf { motion == Motion.Zoom } ?: return
        val layout = day?.layout ?: return
        val within = anchor.column - floor(anchor.column)
        val moved = anchor.copy(column = layout.sameColumn(floor(anchor.column), before) + within)
        zoomAnchor = moved
        zoomShift = zoomTarget?.let { shiftFor(moved, it) } ?: 0f
    }

    private fun shiftFor(anchor: Anchor, level: ZoomLevel): Float {
        val end = path?.at(level.zoom) ?: return 0f
        if (level == ZoomLevel.Overview) return 0f
        val freeLeft = anchor.column - (anchor.focus.x - railWidth) / end.columnWidth
        val endOfColumns = (totalColumns - bodyWidth / end.columnWidth).coerceAtLeast(0f)
        return snappedColumn(freeLeft.coerceIn(0f, endOfColumns), endOfColumns) - freeLeft
    }

    private fun anchorAt(focus: Offset) = Anchor(minuteAt(focus.y), columnAt(focus.x), focus)

    /** Scrolls so that [anchor] is at its place, with its column [shift] further to the left. */
    private fun hold(anchor: Anchor, shift: Float = 0f) {
        val y = anchor.share?.let { it * bodyHeight } ?: (anchor.focus.y - headerHeight)
        left = (anchor.column - (anchor.focus.x - railWidth) / scale.columnWidth + shift).coerceIn(0f, lastLeft)
        top = (anchor.minute - y / scale.minuteHeight).coerceIn(first.toFloat(), first + maxScrollY / scale.minuteHeight)
    }

    private suspend fun animateTo(level: ZoomLevel, anchor: Anchor) {
        if (path == null) return
        val start = zoom
        move(Motion.Zoom) {
            zoomAnchor = anchor
            zoomTarget = level
            zoomShift = shiftFor(anchor, level)
            animateProgress { progress ->
                zoom = lerp(start, level.zoom, progress).coerceIn(0f, MAX_ZOOM)
                zoomedFrom = zoom
                hold(zoomAnchor ?: anchor, zoomShift * progress)
            }
            zoomTarget = null
        }
    }

    /** Where the calendar is, or will be once a running zoom has ended. A quick second tap on a button counts from there. */
    private val nextRest: Float
        get() = zoomTarget?.takeIf { motion == Motion.Zoom }?.zoom ?: zoom

    /** The level after or before the current zoom, for the buttons. */
    fun nextLevel(): ZoomLevel = levels.firstOrNull { it.zoom > nextRest + ZOOM_TOLERANCE } ?: ZoomLevel.Details

    fun previousLevel(): ZoomLevel = levels.lastOrNull { it.zoom < nextRest - ZOOM_TOLERANCE } ?: ZoomLevel.Overview

    /** Where the buttons zoom: the left column stays, and so does the current time if it is in view. */
    fun focusOfButtons(): Offset {
        val now = minuteOfNow?.takeIf { it in minutesInView }
        return Offset(railWidth, if (now != null) yOf(now) else headerHeight + bodyHeight / 3)
    }

    companion object {
        private const val CARD_IMPULSE = 2.5f

        /** Differences of the zoom below this are not seen. */
        private const val ZOOM_TOLERANCE = 0.05f
        private const val ALMOST_OVERVIEW = 0.12f

        /** Stands for no level in what is saved. */
        const val NO_TARGET = -1f

        /** How much of the way of the fingers has to be left where the zoom comes to rest. */
        private const val LEAST_SHARE_KEPT = 1f / 3
        private const val COMPOSED_AHEAD = 0.5f

        /** The part of a column. */
        private const val ARRIVED = 0.1f

        /** Springs end a hundredth before their target, which must not be seen. */
        private const val PROGRESS_STEPS = 1000f
        private const val MIDDLE = 0.5f

        /** What stays in view after turning a page helps to go on reading. */
        private const val SHARE_OF_PAGE = 0.8f
    }
}
