package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.drawDashedOutline
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.canOnlyBeSeenLive
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.ui.PickMenuState
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.pickActions
import app.taktfahrplan.core.ui.pickIcon
import app.taktfahrplan.core.ui.pickName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.spokenPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.feature.schedule.timedPicks
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import app.taktfahrplan.core.ui.R as CoreUiR

/** One session in the calendar. A tap opens it, a long press offers what the visitor can decide about it. */
@Composable
internal fun SessionBlock(
    item: SessionItem,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    onSetPick: (PickState?) -> Unit,
    onSetTurnedDown: (Boolean) -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val row = item.row
    val colors = sessionColors(row.kind, row.track, colorMode)
    val time = timeRangeText(row.start, row.end)
    val kind = stringResource(row.track?.takeIf { colorMode == ColorMode.Track }?.let(::trackName) ?: kindName(row.kind))
    val place = if (row.room == null) placeText(row.room, row.locationText) else null
    val icon = row.iconIn(colorMode)
    val painter = remember(row, item.isPast, item.overlay, item.isNext, colors, style, time, kind, place, icon) {
        SessionPainter(row, item.isPast, colors, icon, time, kind, place, style, item.overlay, item.isNext)
    }
    // Keeps the title in view while the block leaves at the top. Constant for every block that is in view as a whole.
    val hiddenAbove by remember(item, state) { derivedStateOf { max(0f, state.scrollY - state.boundsOf(item).top) } }
    val pickMotion = rememberPickMotion(row.pick, painter.look)
    val fade = remember(state) { CardFade(state.fades) }
    val description = spokenText(row, item.isNext, item.isPast, time, colorMode)
    val pick = stringResource(pickName(row.pick))
    val actions = pickActions(row.pickMenuState, onSetPick, onSetTurnedDown, onShare, row.way)
    Spacer(
        modifier
            .combinedClickable(
                onClickLabel = stringResource(CoreUiR.string.session_open),
                role = Role.Button,
                onLongClickLabel = stringResource(CoreUiR.string.pick_action_choose),
                onLongClick = onOpenMenu,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                stateDescription = pick
                customActions = actions
            }
            .drawBehind { scale(pickMotion.scale) { with(painter) { draw(state.cardness, hiddenAbove, pickMotion.lookNow(), fade) } } },
    )
}

/** The icon for the kind or track, or `null` if the header already says it for the whole column. */
internal fun ScheduleRow.iconIn(colorMode: ColorMode): Int? {
    val isOnMainStage = kind == SessionKind.MainStage && room?.isMainStage == true
    return sessionIcon(kind, track, colorMode).takeIf { colorMode == ColorMode.Track || !isOnMainStage }
}

internal val ScheduleRow.pickMenuState: PickMenuState
    get() = PickMenuState(pick, cancelled, hasRecording = recordingPlanned, turnedDown)

@Composable
private fun spokenText(row: ScheduleRow, isNext: Boolean, isPast: Boolean, time: String, colorMode: ColorMode): String = listOfNotNull(
    row.title,
    stringResource(R.string.calendar_next).takeIf { isNext },
    stringResource(R.string.calendar_over).takeIf { isPast },
    stringResource(CoreUiR.string.session_new).takeIf { row.isNew },
    stringResource(CoreUiR.string.session_cancelled).takeIf { row.cancelled },
    stringResource(CoreUiR.string.session_dismissed).takeIf { row.turnedDown },
    row.speakers,
    time,
    row.change?.let { changeText(it) }?.let(::spokenPlace),
    spokenPlace(placeText(row.room, row.locationText)),
    stringResource(kindName(row.kind)),
    row.track?.takeIf { colorMode == ColorMode.Track }?.let { stringResource(trackName(it)) },
    stringResource(CoreUiR.string.session_not_recorded).takeIf { canOnlyBeSeenLive(row.kind, row.recordingPlanned) },
).joinToString()

/** The colours of a block, and how wide its outline is. */
internal data class BlockLook(
    val bar: Color,
    val card: Color,
    val title: Color,
    val text: Color,
    /** Of the icon for the kind or track. */
    val icon: Color,
    val outline: Color,
    val outlineWidth: Dp,
) {
    fun background(asCard: Float): Color = lerp(bar, card, asCard)
}

private fun lerp(from: BlockLook, to: BlockLook, part: Float) = BlockLook(
    bar = lerp(from.bar, to.bar, part),
    card = lerp(from.card, to.card, part),
    title = lerp(from.title, to.title, part),
    text = lerp(from.text, to.text, part),
    icon = lerp(from.icon, to.icon, part),
    outline = lerp(from.outline, to.outline, part),
    outlineWidth = lerp(from.outlineWidth, to.outlineWidth, part),
)

/** Lets a block pop once and change its colours when its pick changes. Read it while drawing only. */
internal class PickMotion(private var pick: PickState?, private var look: BlockLook) {
    private var from = look
    private var progress by mutableFloatStateOf(1f)
    var scale by mutableFloatStateOf(1f)
        private set

    /** Whether there ever was a change. Most blocks need no animation. */
    var isUsed = false
        private set

    fun lookNow(): BlockLook = if (progress == 1f) look else lerp(from, look, progress)

    fun show(newPick: PickState?, newLook: BlockLook) {
        if (newPick != pick) {
            from = lookNow()
            progress = 0f
            pick = newPick
        }
        look = newLook
    }

    suspend fun run(pop: AnimationSpec<Float>, change: AnimationSpec<Float>) {
        isUsed = true
        coroutineScope {
            launch { animate(progress, 1f, animationSpec = change) { value, _ -> progress = value.coerceIn(0f, 1f) } }
            // Outwards for a new pick, inwards for one that is gone.
            animate(scale, 1f, if (pick == null) -POP_IMPULSE else POP_IMPULSE, pop) { value, _ -> scale = value }
        }
    }

    private companion object {
        const val POP_IMPULSE = 2.5f
    }
}

@Composable
private fun rememberPickMotion(pick: PickState?, look: BlockLook): PickMotion {
    val firstPick = remember { pick }
    val motion = remember { PickMotion(pick, look) }
    SideEffect { motion.show(pick, look) }
    if (pick != firstPick || motion.isUsed) {
        val pop = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        val change = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        LaunchedEffect(motion, pick) { motion.run(pop, change) }
    }
    return motion
}

/** How far the colours of what is over fade into the background. */
internal const val PAST = 0.6f

/** Paler than [accent], so that yellow stands out. The light surface leaves less room for that. */
internal fun barColor(accent: Color, scheme: ColorScheme): Color =
    lerp(scheme.surface, accent, if (scheme.surface.luminance() > 0.5f) BAR_STRENGTH_LIGHT else BAR_STRENGTH_DARK)

private const val BAR_STRENGTH_LIGHT = 0.9f
private const val BAR_STRENGTH_DARK = 0.7f

/** Narrower picks are drawn this wide, with a [PickHalo] around them. Side by side they find less room beside the number. */
internal fun narrowestPick(lanes: Int): Dp = if (lanes > 1) 5.dp else 7.dp

internal val PickHalo = 1.dp

/** Draws a session and keeps its texts until they need another layout. */
internal class SessionPainter(
    private val row: ScheduleRow,
    isPast: Boolean,
    kindColors: SessionColors,
    /** `null` if the column already says of which kind it is. */
    private val icon: Int?,
    private val time: String,
    private val kind: String,
    /** Set if the column does not already say where it is. */
    private val place: String?,
    private val style: CalendarStyle,
    overlay: Overlay? = null,
    private val isNext: Boolean = false,
) {
    private val narrowestPick = narrowestPick(overlay?.lanes ?: 1)

    private val star: Int? = row.pick?.takeIf { it in timedPicks }?.let(::pickIcon)

    /** The symbols before the title. If only one fits, it is the first one. */
    private val marks: List<Int> = listOfNotNull(
        if (row.turnedDown) TaktfahrplanIcons.Close else row.pick?.let(::pickIcon),
        TaktfahrplanIcons.NotRecorded.takeIf { canOnlyBeSeenLive(row.kind, row.recordingPlanned) },
    )
    private val markWidth = style.iconSize + with(style.density) { MarkGap.toPx() }

    /** A line with an ellipsis ignores its indent, so a title in a single line is moved instead. */
    private val singleLineStyle = style.title.copy(
        textDecoration = TextDecoration.LineThrough.takeIf { row.cancelled },
        localeList = row.languages.firstOrNull()?.let { LocaleList(it) },
    )
    private val titleStyles = (0..marks.size).map { count ->
        singleLineStyle.copy(textIndent = TextIndent(firstLine = with(style.density) { (count * markWidth).toSp() }))
    }

    /** What follows a hyphen becomes a word of its own, because words with a hyphen are broken anywhere and not hyphenated. */
    private val title = row.title.replace(LongAfterHyphen, "-\u200B")
    val look: BlockLook = with(style) {
        when (row.pick) {
            PickState.Going -> lookOf(
                fill = colors.plan,
                title = if (isPast) scheme.onSurface else colors.onPlan,
                // The variant is too pale on what is left of the yellow in the dark.
                text = if (isPast) scheme.onSurface else colors.onPlanVariant,
                outlineWidth = 1.dp,
                isPast = isPast,
            )
            // Open, so that filled always means firm.
            PickState.Maybe -> lookOf(
                fill = scheme.surface,
                title = if (isPast) scheme.onSurfaceVariant else scheme.onSurface,
                text = scheme.onSurfaceVariant,
                icon = if (isPast) scheme.onSurfaceVariant else kindColors.accent,
                outlineWidth = 2.dp,
                isPast = isPast,
            )
            PickState.WatchLater, null -> lookOf(
                fill = kindColors.container,
                bar = barColor(kindColors.accent, scheme),
                title = if (isPast) scheme.onSurfaceVariant else kindColors.onContainer,
                text = if (isPast) scheme.onSurfaceVariant else kindColors.onContainerVariant,
                outlineWidth = 0.dp,
                isPast = isPast,
            )
        }
    }

    /** What is over steps back, but its texts stay legible. */
    private fun lookOf(
        fill: Color,
        title: Color,
        text: Color,
        outlineWidth: Dp,
        isPast: Boolean,
        bar: Color = fill,
        icon: Color = text,
    ): BlockLook {
        fun dimmed(color: Color) = if (isPast) lerp(color, style.scheme.surface, PAST) else color
        return BlockLook(dimmed(bar), dimmed(fill), title, text, icon, dimmed(style.colors.planOutline), outlineWidth)
    }

    private var plan: BlockText? = null
    private var width = 0
    private var shownMarks: List<Int> = emptyList()

    /** The last title over the whole width. It stays until the width changes or it needs other lines. */
    private var fullTitle: FullTitle? = null

    private class FullTitle(val width: Int, val marks: Int, val maxLines: Int, val text: TextLayoutResult)

    /** The laid out texts in the order from top to bottom. */
    internal var lines: List<TextLayoutResult> = emptyList()
        private set

    /** Where the title starts, right of the padding. */
    internal var titleLeft = 0f
        private set

    /** Of all lines, with the one for the icon. */
    private var textHeight = 0
    private var iconTop = 0
    private var hasIcon = false
    private var iconIsAtStart = false

    /** Whether the icon has a line of its own. */
    private var iconIsBelow = false

    fun DrawScope.draw(cardness: Float, hiddenAbove: Float, look: BlockLook, fade: CardFade) {
        if (star != null && size.width < narrowestPick.toPx()) return drawNarrowPick(look)
        val fits = cardness > 0f && fitsCard(size)
        val asCard = cardness * fade.shareNow(fits.takeIf { cardness > 0f })
        drawRoundRect(look.background(asCard), cornerRadius = CornerRadius(style.radius))
        if (look.outlineWidth > 0.dp) drawOutline(look, Offset.Zero, size, style.radius)
        // Not on bars, where it would be noise. Whoever watches it later has nowhere to be.
        if (row.pick == PickState.WatchLater && fits) drawDashedOutline(look.outline, style.radius, asCard)
        if (isNext && fits) drawRing(asCard, look.outlineWidth.toPx())
        if (asCard < 1f) drawStarOnBar(1 - asCard, look)
        if (fits) drawTexts(asCard, hiddenAbove, look)
    }

    /** In a wide pane the columns are as wide as cards while the sessions are still as low as bars. A card without text is too pale. */
    internal fun fitsCard(size: Size): Boolean {
        layOut(size)
        return plan?.isEmpty == false || onlyIcons.isNotEmpty() && size.width >= style.iconSize && size.height >= style.iconSize
    }

    /** With hundreds of thin bars around it, a pick needs more than its own width to be found. */
    private fun DrawScope.drawNarrowPick(look: BlockLook) {
        val width = narrowestPick.toPx()
        val left = (size.width - width) / 2
        val halo = PickHalo.toPx()
        val radius = width / 2
        drawRoundRect(
            color = style.scheme.surface,
            topLeft = Offset(left - halo, -halo),
            size = Size(width + 2 * halo, size.height + 2 * halo),
            cornerRadius = CornerRadius(radius),
        )
        drawRoundRect(look.bar, Offset(left, 0f), Size(width, size.height), CornerRadius(radius))
        drawOutline(look, Offset(left, 0f), Size(width, size.height), radius)
    }

    private fun DrawScope.drawOutline(look: BlockLook, topLeft: Offset, size: Size, radius: Float) {
        // At least half of a narrow bar stays open.
        val stroke = look.outlineWidth.toPx().coerceAtMost(size.width / 4)
        drawRoundRect(
            color = look.outline,
            topLeft = topLeft + Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius - stroke / 2),
            style = Stroke(stroke),
        )
    }

    /** Marks where to go next, [inset] from the edge. Bars need none, because the line of the current time is close. */
    private fun DrawScope.drawRing(alpha: Float, inset: Float) {
        val stroke = RingWidth.toPx()
        val start = inset + stroke / 2
        drawRoundRect(
            color = style.colors.onPlan,
            topLeft = Offset(start, start),
            size = Size(size.width - 2 * start, size.height - 2 * start),
            cornerRadius = CornerRadius(style.radius - start),
            alpha = alpha,
            style = Stroke(stroke),
        )
    }

    /** Tells a pick from the bars around it by more than its colour, if the bar has room for that. */
    private fun DrawScope.drawStarOnBar(alpha: Float, look: BlockLook) {
        if (star == null) return
        val starSize = (size.minDimension - 2 * StarMargin.toPx()).coerceAtMost(style.iconSize)
        if (starSize < SmallestStar.toPx()) return
        with(style) { drawIcon(star, center - Offset(starSize / 2, starSize / 2), look.title, alpha, starSize) }
    }

    private fun DrawScope.drawTexts(alpha: Float, hiddenAbove: Float, look: BlockLook) {
        val plan = plan ?: return
        if (plan.isEmpty) return drawOnlyIcons(alpha, look)
        val top = style.padding.y + hiddenAbove.coerceIn(0f, max(0f, size.height - textHeight - 2 * style.padding.y))
        val left = style.padding.x
        shownMarks.forEachIndexed { index, mark -> with(style) { drawIcon(mark, Offset(left + index * markWidth, top), look.text, alpha) } }
        var y = top
        lines.forEachIndexed { index, line ->
            val isKind = plan.kind && index == lines.lastIndex
            val x = when {
                index == 0 -> left + titleLeft
                isKind -> left + style.iconSize + MarkGap.toPx()
                else -> left
            }
            drawText(line, if (index == 0) look.title else look.text, Offset(x, y), alpha)
            y += line.size.height
        }
        // The colour alone would not tell the kind to everyone.
        if (icon != null) iconSpot(size)?.let { with(style) { drawIcon(icon, Offset(left, top) + it, look.icon, alpha) } }
    }

    /** What a block without room for text shows, one below the other for as long as they fit. */
    private val onlyIcons = listOfNotNull(marks.firstOrNull(), icon)

    private fun DrawScope.drawOnlyIcons(alpha: Float, look: BlockLook) {
        val left = (size.width - style.iconSize) / 2
        val top = ((size.height - style.iconSize) / 2).coerceAtMost(style.padding.y)
        onlyIcons.forEachIndexed { index, symbol ->
            val y = top + index * markWidth
            if (index > 0 && y + style.iconSize > size.height) return
            with(style) { drawIcon(symbol, Offset(left, y), if (symbol == icon) look.icon else look.text, alpha) }
        }
    }

    /** Lays out the texts for a block of [size], unless the last ones still fit. */
    internal fun layOut(size: Size) {
        val inner = style.steppedWidth(size.width - 2 * style.padding.x)
        val besideIcon = if (icon == null) inner else (inner - markWidth).toInt()
        val height = linesIn(size.height - 2 * style.padding.y, style.lineHeight)
        val firstLine = if (height == 1) besideIcon else inner
        // Beside a symbol there has to be room for a few letters.
        val isTooNarrow = inner < style.lineHeight * NARROWEST_TEXT_IN_LINES ||
            marks.isNotEmpty() && firstLine - markWidth < style.lineHeight
        val newMarks = if (firstLine - marks.size * markWidth < style.lineHeight * NARROWEST_TEXT_IN_LINES) marks.take(1) else marks
        val newPlan = if (isTooNarrow || height == 0) {
            BlockText(0)
        } else {
            blockText(
                lines = height,
                titleNeeds = if (height == 1) 1 else fullTitle(inner, newMarks.size, height).lineCount,
                isWide = inner >= style.lineHeight * WIDE_IN_LINES,
                hasSpeakers = row.speakers != null,
                hasPlace = place != null,
                hasKind = icon != null,
            )
        }
        if (newPlan == plan && (newPlan.isEmpty || inner == width && newMarks == shownMarks)) return
        plan = newPlan
        width = inner
        shownMarks = newMarks
        val others = listOfNotNull(
            place.takeIf { newPlan.place },
            row.speakers.takeIf { newPlan.speakers },
            time.takeIf { newPlan.time },
            kind.takeIf { newPlan.kind },
        )
        iconTop = 0
        hasIcon = false
        iconIsBelow = false
        lines = when {
            newPlan.isEmpty -> emptyList()
            others.isEmpty() && icon != null -> listOf(titleAndIcon(newPlan, inner, besideIcon))
            else -> {
                val title = measureTitle(inner, newPlan.titleLines)
                val texts = others.mapIndexed { index, text ->
                    style.measure(text, style.body, if (index == others.lastIndex) besideIcon else inner)
                }
                if (icon != null) placeIcon(title.size.height + texts.dropLast(1).sumOf { it.size.height }, isAtStart = newPlan.kind)
                listOf(title) + texts
            }
        }
        textHeight = max(lines.sumOf { it.size.height }, iconTop + if (iconIsBelow) style.lineHeight.toInt() else 0)
    }

    private fun fullTitle(width: Int, marks: Int, maxLines: Int): TextLayoutResult {
        fullTitle?.takeIf { it.width == width && it.marks == marks }?.let {
            if (it.maxLines == maxLines || !it.text.isCut && it.text.lineCount <= maxLines) return it.text
        }
        return style.measure(title, titleStyles[marks], width, maxLines).also { fullTitle = FullTitle(width, marks, maxLines, it) }
    }

    private val TextLayoutResult.isCut: Boolean
        get() = isLineEllipsized(lineCount - 1)

    private fun measureTitle(width: Int, maxLines: Int): TextLayoutResult {
        val marksWidth = shownMarks.size * markWidth
        titleLeft = if (maxLines == 1) marksWidth else 0f
        if (maxLines == 1) return style.measure(title, singleLineStyle, ceil(width - marksWidth).toInt(), 1)
        return if (width == this.width) {
            fullTitle(width, shownMarks.size, maxLines)
        } else {
            style.measure(title, titleStyles[shownMarks.size], width, maxLines)
        }
    }

    /**
     * Lays out a title that is alone in its block, and finds a place for the icon that it does not cover. If only the icon
     * would cut the title, there is none.
     */
    private fun titleAndIcon(plan: BlockText, inner: Int, besideIcon: Int): TextLayoutResult {
        val whole = measureTitle(inner, plan.titleLines)
        val last = whole.lineCount - 1
        val isNarrow = besideIcon < style.lineHeight * NARROWEST_TEXT_IN_LINES
        return when {
            titleLeft + whole.getLineRight(last) <= besideIcon -> whole.also { placeIcon(it.getLineTop(last).toInt()) }
            plan.hasSpareLine -> whole.also { placeIcon(it.size.height, isAtStart = true, isBelow = true) }
            isNarrow && plan.titleLines > 1 && whole.isCut -> measureTitle(inner, plan.titleLines - 1)
                .also { placeIcon(it.size.height, isAtStart = true, isBelow = true) }
            isNarrow && plan.titleLines > 1 -> whole
            else -> {
                val besideIt = measureTitle(besideIcon, plan.titleLines)
                if (besideIt.isCut && !whole.isCut) whole else besideIt.also { placeIcon(it.getLineTop(it.lineCount - 1).toInt()) }
            }
        }
    }

    private fun placeIcon(top: Int, isAtStart: Boolean = false, isBelow: Boolean = false) {
        hasIcon = true
        iconTop = top
        iconIsAtStart = isAtStart
        iconIsBelow = isBelow
    }

    /** Where the icon for the kind or track is in a block of [size], below and right of its padding. `null` if there is none. */
    internal fun iconSpot(size: Size): Offset? {
        if (!hasIcon) return null
        return Offset(if (iconIsAtStart) 0f else size.width - 2 * style.padding.x - style.iconSize, iconTop.toFloat())
    }

    private companion object {
        val MarkGap = 3.dp

        val RingWidth = 2.dp

        /** Between a star and the edge of its bar. */
        val StarMargin = 3.dp

        /** A smaller one is only a dot. */
        val SmallestStar = 9.dp

        /** Short parts as in "E-Mail" stay together. */
        val LongAfterHyphen = Regex("-(?=\\p{L}{5})")

        /** In lines, because that grows with the font. */
        const val NARROWEST_TEXT_IN_LINES = 2.4f
        const val WIDE_IN_LINES = 7.5f
    }
}
