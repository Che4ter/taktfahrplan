package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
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
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.canOnlyBeSeenLive
import app.taktfahrplan.core.ui.PickMenuState
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.pickActions
import app.taktfahrplan.core.ui.pickName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.spokenPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.feature.schedule.ScheduleRow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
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
    val painter = remember(row, item.isPast, item.overlay, colors, style, time, kind, place, colorMode) {
        SessionPainter(row, item.isPast, colors, sessionIcon(row.kind, row.track, colorMode), time, kind, place, style, item.overlay)
    }
    // Keeps the title in view while the block leaves at the top. Constant for every block that is in view as a whole.
    val hiddenAbove by remember(item, state) { derivedStateOf { max(0f, state.scrollY - state.boundsOf(item).top) } }
    val pickMotion = rememberPickMotion(row.pick, painter.look)
    val fade = remember(state) { CardFade(state.fades) }
    val description = spokenText(row, time)
    val pick = stringResource(pickName(row.pick))
    val actions = pickActions(row.pickMenuState, onSetPick, onSetTurnedDown, onShare)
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

internal val ScheduleRow.pickMenuState: PickMenuState
    get() = PickMenuState(pick, cancelled, hasRecording = recordingPlanned, turnedDown)

@Composable
@ReadOnlyComposable
private fun spokenText(row: ScheduleRow, time: String): String = listOfNotNull(
    row.title,
    stringResource(CoreUiR.string.session_cancelled).takeIf { row.cancelled },
    stringResource(CoreUiR.string.session_dismissed).takeIf { row.turnedDown },
    row.speakers,
    time,
    spokenPlace(placeText(row.room, row.locationText)),
    stringResource(kindName(row.kind)),
    stringResource(CoreUiR.string.session_not_recorded).takeIf { canOnlyBeSeenLive(row.kind, row.recordingPlanned) },
).joinToString()

/** The colours of a block, and how wide its outline is. */
internal data class BlockLook(val bar: Color, val card: Color, val title: Color, val text: Color, val outline: Dp) {
    fun background(asCard: Float): Color = lerp(bar, card, asCard)
}

private fun lerp(from: BlockLook, to: BlockLook, part: Float) = BlockLook(
    bar = lerp(from.bar, to.bar, part),
    card = lerp(from.card, to.card, part),
    title = lerp(from.title, to.title, part),
    text = lerp(from.text, to.text, part),
    outline = lerp(from.outline, to.outline, part),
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
    colors: SessionColors,
    private val icon: Int,
    private val time: String,
    private val kind: String,
    /** Set if the column does not already say where it is. */
    private val place: String?,
    private val style: CalendarStyle,
    overlay: Overlay? = null,
) {
    private val narrowestPick = narrowestPick(overlay?.lanes ?: 1)

    /** The symbol before the title. */
    private val mark: Int? = when {
        row.turnedDown -> TaktfahrplanIcons.Close
        row.pick == PickState.WatchLater -> TaktfahrplanIcons.Play
        canOnlyBeSeenLive(row.kind, row.recordingPlanned) -> TaktfahrplanIcons.NotRecorded
        else -> null
    }
    private val titleStyle = style.title.copy(
        textDecoration = TextDecoration.LineThrough.takeIf { row.cancelled },
        textIndent = mark?.let { TextIndent(firstLine = with(style.density) { (style.iconSize + MarkGap.toPx()).toSp() }) },
        localeList = row.languages.firstOrNull()?.let { LocaleList(it) },
    )

    /** A line with an ellipsis ignores its indent, so a title in a single line is moved instead. */
    private val singleLineStyle = titleStyle.copy(textIndent = null)
    private val markWidth = if (mark == null) 0f else style.iconSize + with(style.density) { MarkGap.toPx() }

    /** What follows a hyphen becomes a word of its own, because words with a hyphen are broken anywhere and not hyphenated. */
    private val title = row.title.replace(LongAfterHyphen, "-\u200B")
    private val isGoing = row.pick == PickState.Going
    val look = BlockLook(
        bar = dimmed(if (isGoing) style.colors.plan else barColor(colors.accent, style.scheme), isPast),
        card = dimmed(if (isGoing) style.colors.plan else colors.container, isPast),
        title = when {
            isPast -> style.scheme.onSurfaceVariant
            isGoing -> style.colors.onPlan
            else -> colors.onContainer
        },
        text = when {
            isPast -> style.scheme.onSurfaceVariant
            isGoing -> style.colors.onPlanVariant
            else -> colors.onContainerVariant
        },
        outline = when (row.pick) {
            PickState.Going -> 1.dp
            PickState.Maybe -> 2.dp
            PickState.WatchLater, null -> 0.dp
        },
    )

    /** What is over steps back, but its texts stay legible. */
    private fun dimmed(color: Color, isPast: Boolean) = if (isPast) lerp(color, style.scheme.surface, PAST) else color

    private var plan: BlockText? = null
    private var width = 0

    /** The laid out texts in the order from top to bottom. */
    internal var lines: List<TextLayoutResult> = emptyList()
        private set

    /** Where the title starts, right of the padding. */
    internal var titleLeft = 0f
        private set

    /** Of all lines, with the one for the icon. */
    private var textHeight = 0
    private var iconTop = 0
    private var iconIsAtStart = false

    /** Whether the icon has a line of its own. */
    private var iconIsBelow = false

    fun DrawScope.draw(cardness: Float, hiddenAbove: Float, look: BlockLook, fade: CardFade) {
        val isPick = row.pick == PickState.Going || row.pick == PickState.Maybe
        if (isPick && size.width < narrowestPick.toPx()) return drawNarrowPick()
        val fits = cardness > 0f && fitsCard(size)
        val asCard = cardness * fade.shareNow(fits.takeIf { cardness > 0f })
        drawRoundRect(look.background(asCard), cornerRadius = CornerRadius(style.radius))
        if (look.outline > 0.dp) outline(look.outline.toPx())
        if (fits) drawTexts(asCard, hiddenAbove, look)
    }

    /** In a wide pane the columns are as wide as cards while the sessions are still as low as bars. A card without text is too pale. */
    internal fun fitsCard(size: Size): Boolean {
        layOut(size)
        return plan?.isEmpty == false || size.width >= style.iconSize && size.height >= style.iconSize
    }

    /** With hundreds of thin bars around it, a pick needs more than its own width to be found. */
    private fun DrawScope.drawNarrowPick() {
        val width = narrowestPick.toPx()
        val left = (size.width - width) / 2
        val halo = PickHalo.toPx()
        val corner = CornerRadius(width / 2)
        drawRoundRect(style.scheme.surface, Offset(left - halo, -halo), Size(width + 2 * halo, size.height + 2 * halo), corner)
        drawRoundRect(style.colors.plan, Offset(left, 0f), Size(width, size.height), corner)
        drawRoundRect(
            color = style.colors.planOutline,
            topLeft = Offset(left + halo / 2, halo / 2),
            size = Size(width - halo, size.height - halo),
            cornerRadius = corner,
            style = Stroke(halo),
        )
    }

    private fun DrawScope.outline(width: Float) {
        // A bar can be narrower than its outline.
        val stroke = width.coerceAtMost(size.width / 2)
        drawRoundRect(
            color = style.colors.planOutline,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(style.radius - stroke / 2),
            style = Stroke(stroke),
        )
    }

    private fun DrawScope.drawTexts(alpha: Float, hiddenAbove: Float, look: BlockLook) {
        val plan = plan ?: return
        if (plan.isEmpty) return drawOnlyIcon(alpha, look)
        val top = style.padding.y + hiddenAbove.coerceIn(0f, max(0f, size.height - textHeight - 2 * style.padding.y))
        val left = style.padding.x
        if (mark != null) with(style) { drawIcon(mark, Offset(left, top), look.text, alpha) }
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
        iconSpot(size)?.let { with(style) { drawIcon(icon, Offset(left, top) + it, look.text, alpha) } }
    }

    private fun DrawScope.drawOnlyIcon(alpha: Float, look: BlockLook) {
        val left = (size.width - style.iconSize) / 2
        val top = ((size.height - style.iconSize) / 2).coerceAtMost(style.padding.y)
        with(style) { drawIcon(icon, Offset(left, top), look.text, alpha) }
    }

    /** Lays out the texts for a block of [size], unless the last ones still fit. */
    internal fun layOut(size: Size) {
        val inner = style.steppedWidth(size.width - 2 * style.padding.x)
        val besideIcon = (inner - style.iconSize - with(style.density) { MarkGap.toPx() }).toInt()
        val fitting = if (inner < style.lineHeight * NARROWEST_TEXT_IN_LINES) {
            BlockText(0)
        } else {
            blockText(
                height = size.height - 2 * style.padding.y,
                lineHeight = style.lineHeight,
                isWide = inner >= style.lineHeight * WIDE_IN_LINES,
                hasSpeakers = row.speakers != null,
                hasPlace = place != null,
            )
        }
        // Beside two symbols there has to be room for a few letters.
        val isCrowded = mark != null && fitting.titleLines == 1 && besideIcon - markWidth < style.lineHeight
        val newPlan = if (isCrowded) BlockText(0) else fitting
        if (newPlan == plan && (inner == width || newPlan.isEmpty)) return
        plan = newPlan
        width = inner
        val others = listOfNotNull(
            place.takeIf { newPlan.place },
            row.speakers.takeIf { newPlan.speakers },
            time.takeIf { newPlan.time },
            kind.takeIf { newPlan.kind },
        )
        lines = when {
            newPlan.isEmpty -> emptyList()
            others.isEmpty() -> listOf(titleAndIcon(newPlan.titleLines, inner, besideIcon))
            else -> {
                val title = measureTitle(inner, newPlan.titleLines)
                val texts = others.mapIndexed { index, text ->
                    style.measure(text, style.body, if (index == others.lastIndex) besideIcon else inner)
                }
                placeIcon(title.size.height + texts.dropLast(1).sumOf { it.size.height }, isAtStart = newPlan.kind)
                listOf(title) + texts
            }
        }
        textHeight = max(lines.sumOf { it.size.height }, iconTop + if (iconIsBelow) style.lineHeight.toInt() else 0)
    }

    private fun measureTitle(width: Int, maxLines: Int): TextLayoutResult {
        titleLeft = if (maxLines == 1) markWidth else 0f
        return if (maxLines == 1) {
            style.measure(title, singleLineStyle, (width - markWidth).toInt(), 1)
        } else {
            style.measure(title, titleStyle, width, maxLines)
        }
    }

    /** Lays out a title that is alone in its block, and finds a place for the icon that it does not cover. */
    private fun titleAndIcon(maxLines: Int, inner: Int, besideIcon: Int): TextLayoutResult {
        val whole = measureTitle(inner, maxLines)
        val last = whole.lineCount - 1
        val isNarrow = besideIcon < style.lineHeight * NARROWEST_TEXT_IN_LINES
        return when {
            titleLeft + whole.getLineRight(last) <= besideIcon -> whole.also { placeIcon(it.getLineTop(last).toInt()) }
            whole.lineCount < maxLines -> whole.also { placeIcon(it.size.height, isAtStart = true, isBelow = true) }
            isNarrow && maxLines > 1 -> measureTitle(inner, maxLines - 1)
                .also { placeIcon(it.size.height, isAtStart = true, isBelow = true) }
            else -> measureTitle(besideIcon, maxLines)
                .also { placeIcon(it.getLineTop(it.lineCount - 1).toInt()) }
        }
    }

    private fun placeIcon(top: Int, isAtStart: Boolean = false, isBelow: Boolean = false) {
        iconTop = top
        iconIsAtStart = isAtStart
        iconIsBelow = isBelow
    }

    /** Where the icon for the kind or track is in a block of [size], below and right of its padding. */
    internal fun iconSpot(size: Size): Offset? {
        if (lines.isEmpty()) return null
        return Offset(if (iconIsAtStart) 0f else size.width - 2 * style.padding.x - style.iconSize, iconTop.toFloat())
    }

    private companion object {
        val MarkGap = 3.dp

        /** Short parts as in "E-Mail" stay together. */
        val LongAfterHyphen = Regex("-(?=\\p{L}{5})")

        /** In lines, because that grows with the font. */
        const val NARROWEST_TEXT_IN_LINES = 2.4f
        const val WIDE_IN_LINES = 7.5f
    }
}
