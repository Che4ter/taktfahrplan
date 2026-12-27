package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import app.taktfahrplan.core.ui.R as UiR

/** How many sessions start within an hour in a folded hall, and of which kinds. A tap lists them. */
@Composable
internal fun HourBlock(
    item: HourItem,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = item.kinds.map { KindLine(it.kind, stringResource(kindName(it.kind)), it.count, sessionColors(it.kind, null, ColorMode.Kind)) }
    val accent = sessionColors(item.mainKind, item.mainTrack, colorMode).accent
    val painter = remember(item, kinds, accent, style) {
        HourPainter(item, kinds, CrowdColors(accent, item.count, item.isPast, style.scheme), style)
    }
    val fade = remember(state) { CardFade(state.fades) }
    val starting = pluralStringResource(R.plurals.calendar_starting, item.count, item.count)
    val over = stringResource(R.string.calendar_over).takeIf { item.isPast }
    val description =
        (listOfNotNull(formatTime(item.start), over, groupName(item.group), starting) + kinds.map { "${it.count} ${it.name}" }).joinToString()
    Spacer(
        modifier
            .clickable(onClickLabel = stringResource(R.string.calendar_show_hour), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .drawBehind { with(painter) { draw(state.cardness, fade) } },
    )
}

/** What the header says for [group]. */
@Composable
internal fun groupName(group: CalendarGroup): String = when (group) {
    CalendarGroup.MainStages -> stringResource(R.string.calendar_main_stages)
    CalendarGroup.NoRoom -> stringResource(R.string.calendar_no_room)
    is CalendarGroup.InHall ->
        stringResource(hallName(group.hall) ?: UiR.string.other_rooms)
}

internal data class KindLine(val kind: SessionKind, val name: String, val count: Int, val colors: SessionColors)

/** The colours of an hour. They are those of its most frequent topic, which has [accent], and stronger with a larger [count]. */
internal class CrowdColors(accent: Color, count: Int, isPast: Boolean, scheme: ColorScheme) {
    private val strength = (LEAST_STRENGTH + count * STRENGTH_PER_SESSION).coerceAtMost(HIGHEST_STRENGTH)
    private val fading = if (isPast) PAST else 0f

    /** Below [number] alone. */
    val bar: Color = lerp(lerp(scheme.surface, accent, strength), scheme.surface, fading)

    /** Paler, because the icons of the kinds lie on it. */
    val card: Color = lerp(lerp(scheme.surface, accent, strength * SHARE_OF_CARDS), scheme.surface, fading)
    val number: Color = if (isPast) scheme.onSurfaceVariant else scheme.onSurface

    private companion object {
        const val LEAST_STRENGTH = 0.14f
        const val STRENGTH_PER_SESSION = 0.05f
        const val HIGHEST_STRENGTH = 0.5f
        const val SHARE_OF_CARDS = 0.4f
    }
}

internal class HourPainter(
    private val item: HourItem,
    private val kinds: List<KindLine>,
    private val colors: CrowdColors,
    private val style: CalendarStyle,
) {
    private val total = style.measure(item.count.toString(), style.count)
    private val counts = kinds.map { style.measure(it.count.toString(), style.body) }
    private val blankAroundDigits = with(style.density) { 1.dp.toPx() }
    private var names: List<TextLayoutResult> = emptyList()
    private var width = 0
    private val totalOfBar = style.narrow.map { style.measure(item.count.toString(), it) }

    fun DrawScope.draw(cardness: Float, fade: CardFade) {
        // In a wide pane the columns are as wide as cards while the hours are still as low as bars.
        val fits = cardness > 0f && fitsCard(size, cardness)
        val asCard = cardness * fade.shareNow(fits.takeIf { cardness > 0f })
        drawRoundRect(lerp(colors.bar, colors.card, asCard), cornerRadius = CornerRadius(style.radius))
        // Only cancelled sessions are not worth a number.
        if (item.count == 0) return
        if (asCard < 1f) drawTotalOfBar(cardness, 1 - asCard)
        if (fits) drawTexts(asCard, cardness)
    }

    /** What picks leave free in a cell of [size]. */
    internal fun freeWidth(size: Size, cardness: Float): Float {
        if (item.pickLanes == 0) return size.width
        val gap = style.metrics.gapOf(cardness)
        val column = size.width + 2 * gap
        val start = column * overlayStart(cardness)
        val pick = (column - start) / item.pickLanes - 2 * gap
        return with(style.density) {
            val narrowest = narrowestPick(item.pickLanes).toPx()
            if (pick < narrowest) start - (narrowest - pick) / 2 - PickHalo.toPx() else start
        }
    }

    internal fun fitsCard(size: Size, cardness: Float): Boolean =
        total.size.width <= freeWidth(size, cardness) - 2 * style.padding.x && total.size.height + style.padding.y <= size.height

    /** The number that stands alone in a cell of [size] which is no card. `null` if even the smallest one is too large. */
    internal fun totalOfBar(size: Size, cardness: Float): TextLayoutResult? =
        totalOfBar.firstOrNull { it.size.width - blankAroundDigits <= freeWidth(size, cardness) && it.size.height * SHARE_OF_DIGITS <= size.height }

    private fun DrawScope.drawTotalOfBar(cardness: Float, alpha: Float) {
        val text = totalOfBar(size, cardness) ?: return
        drawText(text, colors.number, Offset((freeWidth(size, cardness) - text.size.width) / 2, (size.height - text.size.height) / 2), alpha)
    }

    private fun DrawScope.drawTexts(alpha: Float, cardness: Float) {
        val inner = freeWidth(size, cardness) - 2 * style.padding.x
        drawText(total, colors.number, style.padding, alpha)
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
                drawText(counts[index], colors.number, Offset(style.padding.x + inner - counts[index].size.width, y), alpha)
            } else if (start + counts[index].size.width <= style.padding.x * 2 + inner) {
                drawText(counts[index], colors.number, Offset(start, y), alpha)
            }
            y += style.lineHeight
        }
    }

    private companion object {
        /** The rest of a line is above and below its digits. */
        const val SHARE_OF_DIGITS = 0.7f
        const val SHORTEST_NAME_IN_LINES = 3f
    }
}
