package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.pickActions
import app.taktfahrplan.core.ui.pickName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.core.ui.R as CoreUiR
import kotlin.math.max

/** One session in the calendar. A tap opens it, a long press puts it into the plan or takes it out. */
@Composable
internal fun SessionBlock(
    item: SessionItem,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    onClick: () -> Unit,
    onTogglePick: () -> Unit,
    onSetPick: (PickState?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val row = item.row
    val colors = sessionColors(row.kind, row.track, colorMode)
    val time = timeRangeText(row.start, row.end)
    val kind = stringResource(row.track?.takeIf { colorMode == ColorMode.Track }?.let(::trackName) ?: kindName(row.kind))
    val painter = remember(row, item.isPast, colors, style, time, kind, colorMode) {
        SessionPainter(row, item.isPast, colors, sessionIcon(row.kind, row.track, colorMode), time, kind, style)
    }
    // Keeps the title in view while the block leaves at the top. Constant for every block that is in view as a whole.
    val hiddenAbove by remember(item, state) { derivedStateOf { max(0f, state.scrollY - state.boundsOf(item).top) } }
    val description = spokenText(row, time)
    val pick = stringResource(pickName(row.pick))
    val actions = pickActions(row.pick, onSetPick)
    Spacer(
        modifier
            .combinedClickable(
                onClickLabel = stringResource(CoreUiR.string.session_open),
                role = Role.Button,
                onLongClickLabel = stringResource(
                    if (row.pick == null) R.string.calendar_plan else CoreUiR.string.pick_remove,
                ),
                onLongClick = onTogglePick,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                stateDescription = pick
                customActions = actions
            }
            .drawBehind { with(painter) { draw(state.cardness, hiddenAbove) } },
    )
}

@Composable
@ReadOnlyComposable
private fun spokenText(row: ScheduleRow, time: String): String = listOfNotNull(
    row.title,
    stringResource(CoreUiR.string.session_cancelled).takeIf { row.cancelled },
    row.speakers,
    time,
    placeText(row.room, row.locationText),
    stringResource(kindName(row.kind)),
    stringResource(CoreUiR.string.session_not_recorded).takeIf { row.notRecorded },
).joinToString()

/** How far the colours of what is over fade into the background. */
internal const val PAST = 0.6f

/** Draws a session and keeps its texts until they need another layout. */
internal class SessionPainter(
    private val row: ScheduleRow,
    isPast: Boolean,
    colors: SessionColors,
    private val icon: Int,
    private val time: String,
    private val kind: String,
    private val style: CalendarStyle,
) {
    /** The symbol before the title. */
    private val mark: Int? = when {
        row.pick == PickState.WatchLater -> TaktfahrplanIcons.Play
        row.notRecorded -> TaktfahrplanIcons.NotRecorded
        else -> null
    }
    private val titleStyle = style.title.copy(
        textDecoration = TextDecoration.LineThrough.takeIf { row.cancelled },
        textIndent = mark?.let { TextIndent(firstLine = with(style.density) { (style.iconSize + MarkGap.toPx()).toSp() }) },
        localeList = row.languages.firstOrNull()?.let { LocaleList(it) },
    )
    private val isGoing = row.pick == PickState.Going
    private val onContainer = when {
        isPast -> style.scheme.onSurfaceVariant
        isGoing -> style.colors.onPlan
        else -> colors.onContainer
    }
    private val onContainerVariant = when {
        isPast -> style.scheme.onSurfaceVariant
        isGoing -> style.colors.onPlanVariant
        else -> colors.onContainerVariant
    }
    private val bar = dimmed(if (isGoing) style.colors.plan else lerp(style.scheme.surface, colors.accent, BAR_STRENGTH), isPast)
    private val card = dimmed(if (isGoing) style.colors.plan else colors.container, isPast)

    /** What is over steps back, but its texts stay legible. */
    private fun dimmed(color: Color, isPast: Boolean) = if (isPast) lerp(color, style.scheme.surface, PAST) else color

    private var plan: BlockText? = null
    private var width = 0

    /** The laid out texts in the order from top to bottom. */
    internal var lines: List<TextLayoutResult> = emptyList()
        private set

    fun DrawScope.draw(cardness: Float, hiddenAbove: Float) {
        val isPick = row.pick == PickState.Going || row.pick == PickState.Maybe
        if (isPick && size.width < NarrowestPick.toPx()) return drawNarrowPick()
        drawRoundRect(lerp(bar, card, cardness), cornerRadius = CornerRadius(style.radius))
        when (row.pick) {
            PickState.Going -> outline(1.dp.toPx())
            PickState.Maybe -> outline(2.dp.toPx())
            PickState.WatchLater, null -> Unit
        }
        if (cardness > 0f) drawTexts(cardness, hiddenAbove)
    }

    /** With hundreds of thin bars around it, a pick needs more than its own width to be found. */
    private fun DrawScope.drawNarrowPick() {
        val width = NarrowestPick.toPx()
        val left = (size.width - width) / 2
        val halo = 1.dp.toPx()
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

    private fun DrawScope.drawTexts(alpha: Float, hiddenAbove: Float) {
        layOut(size)
        val plan = plan ?: return
        if (plan.isEmpty) return drawOnlyIcon(alpha)
        val height = lines.sumOf { it.size.height }
        val top = style.padding.y + hiddenAbove.coerceIn(0f, max(0f, size.height - height - 2 * style.padding.y))
        val left = style.padding.x
        if (mark != null) with(style) { drawIcon(mark, Offset(left, top), onContainerVariant, alpha) }
        var y = top
        lines.forEachIndexed { index, line ->
            val isKind = plan.kind && index == lines.lastIndex
            if (isKind) with(style) { drawIcon(icon, Offset(left, y), onContainerVariant, alpha) }
            val x = if (isKind) left + style.iconSize + MarkGap.toPx() else left
            drawText(line, if (index == 0) onContainer else onContainerVariant, Offset(x, y), alpha)
            y += line.size.height
        }
        // Beside who speaks, where the last line has room. The colour alone would not tell the kind to everyone.
        if (plan.speakers && !plan.kind) {
            with(style) {
                drawIcon(icon, Offset(size.width - padding.x - iconSize, y - lines.last().size.height), onContainerVariant, alpha)
            }
        }
    }

    private fun DrawScope.drawOnlyIcon(alpha: Float) {
        if (size.width < style.iconSize || size.height < style.iconSize) return
        val left = (size.width - style.iconSize) / 2
        val top = ((size.height - style.iconSize) / 2).coerceAtMost(style.padding.y)
        with(style) { drawIcon(icon, Offset(left, top), onContainerVariant, alpha) }
    }

    /** Lays out the texts for a block of [size], unless the last ones still fit. */
    internal fun layOut(size: Size) {
        val inner = style.steppedWidth(size.width - 2 * style.padding.x)
        val newPlan = if (inner < style.lineHeight * NARROWEST_TEXT_IN_LINES) {
            BlockText(0)
        } else {
            blockText(
                height = size.height - 2 * style.padding.y,
                lineHeight = style.lineHeight,
                isWide = inner >= style.lineHeight * WIDE_IN_LINES,
                hasSpeakers = row.speakers != null,
            )
        }
        if (newPlan == plan && (inner == width || newPlan.isEmpty)) return
        plan = newPlan
        width = inner
        val besideIcon = (inner - style.iconSize - with(style.density) { MarkGap.toPx() }).toInt()
        lines = if (newPlan.isEmpty) {
            emptyList()
        } else {
            buildList {
                add(style.measure(row.title, titleStyle, inner, newPlan.titleLines))
                if (newPlan.speakers) add(style.measure(row.speakers.orEmpty(), style.body, if (newPlan.kind) inner else besideIcon))
                if (newPlan.time) add(style.measure(time, style.body, if (newPlan.kind || newPlan.speakers) inner else besideIcon))
                if (newPlan.kind) add(style.measure(kind, style.body, besideIcon))
            }
        }
    }

    private companion object {
        val MarkGap = 3.dp
        val NarrowestPick = 7.dp

        /** How much of its colour a bar has. Below 1, so that yellow stands out. */
        const val BAR_STRENGTH = 0.7f

        /** In lines, because that grows with the font. */
        const val NARROWEST_TEXT_IN_LINES = 2.4f
        const val WIDE_IN_LINES = 7.5f
    }
}
