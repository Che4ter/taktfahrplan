package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.PAST_FADE
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.hallName
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleRow
import kotlin.math.max
import app.taktfahrplan.core.ui.R as UiR

/** What starts within an hour in a folded hall. A tap lists it, or opens it if it is only one. */
@Composable
internal fun HourBlock(
    item: HourItem,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = sessionColors(item.mainKind, item.mainTrack, colorMode).accent
    val events = item.titled.map { HourEvent(it, sessionIcon(it.kind, it.track, colorMode), sessionColors(it.kind, it.track, colorMode).accent) }
    val resources = LocalResources.current
    val painter = remember(item, events, accent, style, resources) {
        HourPainter(item, events, CrowdColors(accent, item.count, item.isPast, style.scheme), style) { count ->
            resources.getQuantityString(R.plurals.calendar_more, count, count)
        }
    }
    // Keeps titles in view while the block leaves at the top, as long as there is room below them.
    val hiddenAbove by remember(item, state) { derivedStateOf { max(0f, state.scrollY - state.boundsOf(item).top) } }
    val fade = remember(state) { CardFade(state.fades) }
    Spacer(
        modifier
            .clickable(
                onClickLabel = stringResource(if (item.starting.size == 1) UiR.string.session_open else R.string.calendar_show_hour),
                role = Role.Button,
                onClick = onClick,
            )
            .spokenHour(item)
            .drawBehind { with(painter) { draw(state.cardness, hiddenAbove, fade) } },
    )
}

/** The hour, the hall and how much starts, then the first titles. A tap leads to the others. */
@Composable
private fun Modifier.spokenHour(item: HourItem): Modifier {
    val starting = pluralStringResource(R.plurals.calendar_starting, item.count, item.count)
    val over = stringResource(R.string.calendar_over).takeIf { item.isPast }
    val more = (item.count - SPOKEN_TITLES).takeIf { it > 0 }?.let { pluralStringResource(R.plurals.calendar_more, it, it) }
    val titles = item.onSchedule.take(SPOKEN_TITLES).map { it.title }
    val description = (listOfNotNull(formatTime(item.start), over, groupName(item.group), starting) + titles + listOfNotNull(more)).joinToString()
    return semantics { contentDescription = description }
}

private const val SPOKEN_TITLES = 4

/** What the header says for [group]. */
@Composable
internal fun groupName(group: CalendarGroup): String = when (group) {
    CalendarGroup.MainStages -> stringResource(R.string.calendar_main_stages)
    CalendarGroup.NoRoom -> stringResource(R.string.calendar_no_room)
    is CalendarGroup.InHall ->
        stringResource(hallName(group.hall) ?: UiR.string.other_rooms)
}

/** A session in an [HourBlock], with the [icon] and its colour for the kind or track. */
internal data class HourEvent(val row: ScheduleRow, val icon: Int, val accent: Color)

/** The colours of an hour. They are those of its most frequent topic, which has [accent], and stronger with a larger [count]. */
internal class CrowdColors(accent: Color, count: Int, isPast: Boolean, scheme: ColorScheme) {
    private val strength = (LEAST_STRENGTH + count * STRENGTH_PER_SESSION).coerceAtMost(HIGHEST_STRENGTH)
    private val fading = if (isPast) PAST_FADE else 0f

    /** Below [number] alone. */
    val bar: Color = lerp(lerp(scheme.surface, accent, strength), scheme.surface, fading)

    /** Paler, because titles and icons lie on it. */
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
    private val events: List<HourEvent>,
    private val colors: CrowdColors,
    private val style: CalendarStyle,
    /** Tells how many events do not fit. */
    private val more: (count: Int) -> String,
) {
    private val total = style.measure(item.count.toString(), style.count)
    private val blankAroundDigits = with(style.density) { 1.dp.toPx() }
    private val totalOfBar = style.narrow.map { style.measure(item.count.toString(), it) }

    private val texts = events.map { (row) ->
        buildAnnotatedString {
            // The time rail already says when the hour starts, and the title needs the room.
            if (row.start != item.start) {
                withStyle(SpanStyle(style.scheme.onSurfaceVariant, fontWeight = FontWeight.Normal)) { append(formatTime(row.start)) }
                append(' ')
            }
            append(row.title)
        }
    }
    private val titleStyles = events.map { (row) -> style.title.copy(localeList = row.languages.firstOrNull()?.let { LocaleList(it) }) }

    private var width = 0

    /** How many lines each title needs in this [width]. Only known once all of them can be shown. */
    private var needs: List<Int>? = null
    private var plan: HourText? = null

    /** The laid out texts in the order from top to bottom, the last one tells what is missing if [HourText.more] is set. */
    internal var lines: List<TextLayoutResult> = emptyList()
        private set

    fun DrawScope.draw(cardness: Float, hiddenAbove: Float, fade: CardFade) {
        // In a wide pane the columns are as wide as cards while the hours are still as low as bars.
        val fits = cardness > 0f && fitsCard(size, cardness)
        val asCard = cardness * fade.shareNow(fits.takeIf { cardness > 0f })
        drawRoundRect(lerp(colors.bar, colors.card, asCard), cornerRadius = CornerRadius(style.radius))
        // Only cancelled sessions are not worth a number.
        if (item.count == 0) return
        if (asCard < 1f) drawTotalOfBar(cardness, 1 - asCard)
        if (fits) drawTexts(asCard, cardness, hiddenAbove)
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

    /** Lays out the titles for [height] pixels, unless the last ones still fit. Returns whether there is room for any. */
    internal fun layOut(freeWidth: Float, height: Float): Boolean {
        val newWidth = style.steppedWidth(freeWidth - 2 * style.padding.x - iconWidth)
        if (newWidth < style.lineHeight * NARROWEST_TITLE_IN_LINES) return false
        if (newWidth != width) {
            width = newWidth
            plan = null
            needs = null
        }
        val room = linesIn(height, style.lineHeight)
        val newPlan = if (texts.size > room) hourText(room, texts.map { 1 }) else hourText(room, needs ?: measureTitles())
        if (newPlan != plan) {
            plan = newPlan
            lines = newPlan.titles.mapIndexed { index, count -> style.measure(texts[index], titleStyles[index], width, count) } +
                listOfNotNull(newPlan.more.takeIf { it > 0 }?.let { style.measure(more(it), style.body, width) })
        }
        return lines.isNotEmpty()
    }

    private fun measureTitles(): List<Int> =
        texts.zip(titleStyles) { text, title -> style.measure(text, title, width, MOST_LINES).lineCount }.also { needs = it }

    private val iconWidth = style.iconSize + with(style.density) { 4.dp.toPx() }

    private fun DrawScope.drawTexts(alpha: Float, cardness: Float, hiddenAbove: Float) {
        // Everything that starts is in the plan, and lies on top of this.
        if (events.isEmpty()) return
        val height = size.height - 2 * style.padding.y
        // A pick can leave too little beside it.
        if (!layOut(freeWidth(size, cardness), height)) return drawText(total, colors.number, style.padding, alpha)
        val titles = plan?.titles ?: return
        val used = lines.sumOf { it.size.height }
        val gap = if (lines.size > 1) ((height - used) / (lines.size - 1)).coerceIn(0f, WidestGap.toPx()) else 0f
        val spare = (height - used - gap * (lines.size - 1)).coerceAtLeast(0f)
        var y = style.padding.y + hiddenAbove.coerceIn(0f, spare)
        lines.forEachIndexed { index, line ->
            if (index < titles.size) {
                with(style) { drawIcon(events[index].icon, Offset(padding.x, y), events[index].accent, alpha) }
                drawText(line, colors.number, Offset(style.padding.x + iconWidth, y), alpha)
            } else {
                drawText(line, style.scheme.onSurfaceVariant, Offset(style.padding.x + iconWidth, y), alpha)
            }
            y += line.size.height + gap
        }
    }

    private companion object {
        /** The rest of a line is above and below its digits. */
        const val SHARE_OF_DIGITS = 0.7f
        const val NARROWEST_TITLE_IN_LINES = 3f

        /** Of one title. */
        const val MOST_LINES = 8
        val WidestGap = 4.dp
    }
}
