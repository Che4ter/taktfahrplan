package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.hallName
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.core.ui.R as CoreUiR

/** How many sessions start within an hour in a folded hall, and of which kinds. A tap lists them. */
@Composable
internal fun HourBlock(
    item: HourItem,
    state: CalendarZoomState,
    style: CalendarStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = item.kinds.map { KindLine(it.kind, stringResource(kindName(it.kind)), it.count, sessionColors(it.kind, null, ColorMode.Kind)) }
    val painter = remember(item, kinds, style) { HourPainter(item, kinds, style) }
    val starting = pluralStringResource(R.plurals.calendar_starting, item.starting.size, item.starting.size)
    val description = listOf(formatTime(item.start), groupName(item.group), starting).joinToString() +
        kinds.joinToString(prefix = ", ") { "${it.count} ${it.name}" }
    Spacer(
        modifier
            .clickable(onClickLabel = stringResource(R.string.calendar_show_hour), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .drawBehind { with(painter) { draw(state.cardness) } },
    )
}

/** What the header says for [group]. */
@Composable
internal fun groupName(group: CalendarGroup): String = when (group) {
    CalendarGroup.MainStages -> stringResource(R.string.calendar_main_stages)
    CalendarGroup.NoRoom -> stringResource(CoreUiR.string.place_not_set)
    is CalendarGroup.InHall ->
        stringResource(hallName(group.hall) ?: R.string.calendar_other_rooms)
}

private data class KindLine(val kind: SessionKind, val name: String, val count: Int, val colors: SessionColors)

private class HourPainter(private val item: HourItem, private val kinds: List<KindLine>, private val style: CalendarStyle) {
    private val total = style.measure(item.starting.size.toString(), style.count)
    private val counts = kinds.map { style.measure(it.count.toString(), style.body) }
    private var names: List<TextLayoutResult> = emptyList()
    private var width = 0

    /** Darker with more sessions. */
    private val crowd = (item.starting.size.toFloat() / CROWDED).coerceAtMost(1f)
    private val bar = lerp(style.scheme.surfaceContainer, style.scheme.outline, 0.15f + 0.6f * crowd)
    private val card = lerp(style.scheme.surfaceContainer, style.scheme.surfaceContainerHighest, crowd)
    private val bars = if (item.isPast) lerp(bar, style.scheme.surface, PAST) else bar
    private val cards = if (item.isPast) lerp(card, style.scheme.surface, PAST) else card
    private val text = if (item.isPast) style.scheme.onSurfaceVariant else style.scheme.onSurface

    fun DrawScope.draw(cardness: Float) {
        drawRoundRect(lerp(bars, cards, cardness), cornerRadius = CornerRadius(style.radius))
        if (cardness > 0f) drawTexts(cardness)
    }

    private fun DrawScope.drawTexts(alpha: Float) {
        // Picks lie on the other part of the cell.
        val inner = (if (item.isCovered) size.width * OVERLAY_START else size.width) - 2 * style.padding.x
        if (total.size.width > inner || total.size.height + style.padding.y > size.height) return
        drawText(total, text, style.padding, alpha)
        val gap = 4.dp.toPx()
        val nameWidth = style.steppedWidth(inner - style.iconSize - 2 * gap - counts.maxOf { it.size.width })
        val showsNames = nameWidth >= style.lineHeight * SHORTEST_NAME_IN_LINES
        if (showsNames && nameWidth != width) {
            width = nameWidth
            names = kinds.map { style.measure(it.name, style.body, nameWidth) }
        }
        var y = style.padding.y + total.size.height
        kinds.forEachIndexed { index, kind ->
            if (y + style.lineHeight > size.height - style.padding.y / 2) return
            with(style) { drawIcon(sessionIcon(kind.kind, null, ColorMode.Kind), Offset(padding.x, y), kind.colors.accent, alpha) }
            val start = style.padding.x + style.iconSize + gap
            if (showsNames) {
                drawText(names[index], style.scheme.onSurfaceVariant, Offset(start, y), alpha)
                drawText(counts[index], text, Offset(style.padding.x + inner - counts[index].size.width, y), alpha)
            } else if (start + counts[index].size.width <= style.padding.x * 2 + inner) {
                drawText(counts[index], text, Offset(start, y), alpha)
            }
            y += style.lineHeight
        }
    }

    private companion object {
        /** From this many on a cell gets no darker. */
        const val CROWDED = 16f
        const val SHORTEST_NAME_IN_LINES = 3f
    }
}
