package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.ui.buildingText
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.shortBuildingText
import app.taktfahrplan.feature.schedule.R
import kotlin.math.max
import kotlin.math.roundToInt

/** The halls and their rooms above the columns. A tap folds or unfolds a hall. */
@Composable
internal fun CalendarHeader(
    day: CalendarDay,
    state: CalendarZoomState,
    style: CalendarStyle,
    onToggleHall: (CalendarGroup) -> Unit,
    onScroll: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val painters = day.layout.groups.map { rememberHeaderPainter(it, day, style) }
    val nameSize by remember(painters, state) { derivedStateOf { sharedNameSize(painters, state) } }
    Layout(
        content = {
            day.layout.groups.forEachIndexed { index, group ->
                key(group.group) {
                    HallHeader(index, group, painters[index], { nameSize }, state, onClick = { onToggleHall(group.group) })
                }
            }
        },
        modifier = modifier.clipToBounds().semantics {
            isTraversalGroup = true
            horizontalScrollAxisRange = ScrollAxisRange({ state.scrollX }, { state.maxScrollX })
            scrollBy { x, y ->
                onScroll(Offset(x, y))
                true
            }
        },
    ) { measurables, constraints ->
        val spans = measurables.indices.map { state.groupSpan(it) }
        val headers = measurables.mapIndexed { index, measurable ->
            val width = (spans[index].endInclusive - spans[index].start).roundToInt().coerceAtLeast(1)
            measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            headers.forEachIndexed { index, header ->
                header.placeWithLayer(0, 0) { translationX = (spans[index].start - state.scrollX).roundToInt().toFloat() }
            }
        }
    }
}

@Composable
private fun HallHeader(
    index: Int,
    group: HallGroup,
    painter: HeaderPainter,
    /** Changes while zooming. */
    nameSize: () -> Int,
    state: CalendarZoomState,
    onClick: () -> Unit,
) {
    val name = groupName(group.group)
    val roomsText = roomsText(group)
    // Keeps the name of the hall in view. Constant for every hall that starts in view.
    val hidden by remember(index, state) { derivedStateOf { max(0f, state.scrollX - state.groupSpan(index).start) } }
    val isFolded = group is HallGroup.Collapsed
    val toggle = if (group.canFold) {
        Modifier.clickable(
            onClickLabel = stringResource(if (isFolded) R.string.calendar_unfold else R.string.calendar_fold),
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Spacer(
        toggle
            .semantics {
                contentDescription = listOf(name, roomsText).filter { it.isNotEmpty() }.joinToString()
                heading()
                if (group.canFold) {
                    val change = {
                        onClick()
                        true
                    }
                    if (isFolded) expand(action = change) else collapse(action = change)
                }
            }
            .drawBehind { with(painter) { draw(hidden, state.scale.columnWidth, state.cardness, nameSize()) } },
    )
}

/** The size of the short names, one for the whole row. An index in [CalendarStyle.narrow]. */
internal fun sharedNameSize(painters: List<HeaderPainter>, state: CalendarZoomState): Int =
    painters.withIndex().maxOfOrNull { (index, painter) -> painter.nameSizeFor(state.groupSpan(index).let { it.endInclusive - it.start }) } ?: 0

@Composable
private fun roomsText(group: HallGroup): String {
    val count = when (group) {
        is HallGroup.Collapsed -> group.roomCount
        is HallGroup.Expanded -> group.rooms.count { it.roomId != null }
    }
    return if (count == 0) "" else pluralStringResource(R.plurals.calendar_rooms, count, count)
}

@Composable
internal fun rememberHeaderPainter(group: HallGroup, day: CalendarDay, style: CalendarStyle): HeaderPainter {
    val name = groupName(group.group)
    val shortNames = shortGroupNames(group.group)
    val roomsText = roomsText(group)
    // The main stages share a header, but not a building.
    val stages = (group as? HallGroup.Expanded)?.rooms.orEmpty().takeIf { group.group == CalendarGroup.MainStages }.orEmpty()
    val buildings = stages.mapNotNull { day.rooms[it.roomId] }.associate { room ->
        room.id to (listOfNotNull(buildingText(room), shortBuildingText(room)) + shortGroupNames(CalendarGroup.InHall(room.hall)).last()).distinct()
    }
    return remember(group, day.rooms, name, shortNames, buildings, roomsText, style) {
        HeaderPainter(group, day, name, shortNames, buildings, roomsText, style)
    }
}

/** For halls that are only a few bars wide, the longest first. */
@Composable
private fun shortGroupNames(group: CalendarGroup): List<String> = when (group) {
    CalendarGroup.MainStages -> listOf(stringResource(R.string.calendar_main_stages_short))
    CalendarGroup.NoRoom -> listOf(stringResource(R.string.calendar_no_room_short))
    is CalendarGroup.InHall -> when (group.hall) {
        Hall.A4Upper -> listOf(stringResource(R.string.calendar_conference_short), Hall.A4.name)
        Hall.FoyerEast -> listOf(stringResource(R.string.calendar_foyer_short), stringResource(R.string.calendar_foyer_shortest))
        Hall.Entrance -> listOf(stringResource(R.string.calendar_entrance_short), stringResource(R.string.calendar_entrance_shortest))
        Hall.Unknown -> listOf(stringResource(R.string.calendar_other_rooms_short))
        else -> listOf(group.hall.name)
    }
}

/** A cut name says enough from this width on, else the short one is better. */
private const val SHORTEST_CUT_NAME_IN_LINES = 3.5f

internal class HeaderPainter(
    private val group: HallGroup,
    day: CalendarDay,
    private val name: String,
    shortNames: List<String>,
    /** For each room from the longest name to the shortest. */
    buildings: Map<RoomId, List<String>>,
    private val roomsText: String,
    private val style: CalendarStyle,
) {
    private val fullName = style.measure(name, style.title)

    /** For each size from the longest name to the shortest. */
    private val shortNames = style.narrow.map { size -> (listOf(name) + shortNames).map { style.measure(it, size) } }
    private val rooms = (group as? HallGroup.Expanded)?.rooms.orEmpty().map { day.rooms[it.roomId] }
    private val buildingsOfRoom = rooms.map { room -> room?.let { buildings[it.id] }.orEmpty().flatMap(::measuredBuilding) }
    private val icon = when {
        !group.canFold -> null
        group is HallGroup.Collapsed -> TaktfahrplanIcons.UnfoldMore
        else -> TaktfahrplanIcons.UnfoldLess
    }
    private val iconSpace = if (icon != null) style.iconSize + with(style.density) { 2.dp.toPx() } else 0f

    private fun measuredBuilding(building: String) = style.narrow.map { style.measure(building, it.copy(fontWeight = FontWeight.Normal)) }

    fun DrawScope.draw(hidden: Float, columnWidth: Float, cardness: Float, nameSize: Int) {
        val gap = style.metrics.gap * (if (cardness > 0f) 1f else 0.5f)
        drawRoundRect(
            color = style.scheme.surfaceContainer,
            topLeft = Offset(gap, 0f),
            size = Size((size.width - 2 * gap).coerceAtLeast(1f), size.height - gap),
            cornerRadius = CornerRadius(style.radius),
        )
        drawName(hidden, nameSize)
        if (cardness > 0f) drawRooms(hidden, columnWidth, cardness)
    }

    /** The largest size in which a header of the [width] shows a name, or 0 if it does not need a short one. */
    internal fun nameSizeFor(width: Float): Int {
        val largest = shortNames.indexOfFirst { names -> names.last().size.width <= width - style.metrics.gap }
        return when {
            showsWholeName(width) -> 0
            largest >= 0 -> largest
            // Then it shows a symbol.
            shortNames.last().last().size.width > width -> 0
            else -> shortNames.lastIndex
        }
    }

    private fun showsWholeName(width: Float): Boolean {
        val space = spaceForName(width)
        return fullName.size.width <= space || space >= style.lineHeight * SHORTEST_CUT_NAME_IN_LINES
    }

    /** Beside the padding and the icon. */
    private fun spaceForName(width: Float) = width - 2 * style.metrics.gap - iconSpace - 2 * style.padding.x

    /** The name for a header without space for a cut one. [size] is an index in [CalendarStyle.narrow]. */
    internal fun shortName(width: Float, size: Int): TextLayoutResult? =
        shortNames[size].firstOrNull { it.size.width <= width - style.metrics.gap } ?: shortNames[size].last().takeIf { it.size.width <= width }

    /** Whether a symbol stands for the name in a header of the width [room]. */
    internal fun showsSymbol(room: Float): Boolean =
        shortNames.last().last().size.width > room && group.group == CalendarGroup.MainStages && style.iconSize <= room

    private fun DrawScope.drawName(hidden: Float, nameSize: Int) {
        val padding = style.padding.x
        val space = spaceForName(size.width)
        if (showsWholeName(size.width)) {
            val text = if (fullName.size.width <= space) fullName else style.measure(name, style.title, style.steppedWidth(space))
            val y = (style.metrics.hallRow - text.size.height) / 2
            val x = padding + hidden.coerceAtMost(size.width - text.size.width - iconSpace - 2 * padding)
            drawText(text, style.scheme.onSurface, Offset(x, y))
            if (icon != null) {
                with(style) { drawIcon(icon, Offset(x + text.size.width + 2.dp.toPx(), y), scheme.onSurfaceVariant) }
            }
            return
        }
        val short = shortName(size.width, nameSize)
        if (short != null) {
            drawText(
                textLayoutResult = short,
                color = style.scheme.onSurface,
                topLeft = Offset((size.width - short.size.width) / 2, (style.metrics.hallRow - short.size.height) / 2),
            )
        } else if (showsSymbol(size.width)) {
            val topLeft = Offset((size.width - style.iconSize) / 2, (style.metrics.hallRow - style.iconSize) / 2)
            with(style) { drawIcon(sessionIcon(SessionKind.MainStage, null, ColorMode.Kind), topLeft, scheme.onSurface) }
        }
    }

    private fun DrawScope.drawRooms(hidden: Float, columnWidth: Float, alpha: Float) {
        val color = style.scheme.onSurfaceVariant
        val top = style.metrics.hallRow
        val gap = 4.dp.toPx()
        when (group) {
            is HallGroup.Collapsed -> {
                val width = style.steppedWidth(size.width - 2 * style.padding.x)
                if (width > 0) drawText(style.measure(roomsText, style.body, width), color, Offset(style.padding.x, top), alpha)
            }
            is HallGroup.Expanded -> group.rooms.forEachIndexed { index, room ->
                val left = (room.firstColumn - group.firstColumn) * columnWidth
                val right = left + room.laneCount * columnWidth
                val start = max(left, hidden.coerceAtMost(right - columnWidth))
                val width = style.steppedWidth(right - start - 2 * style.padding.x)
                // While the hall unfolds, its columns are not yet as wide as the others.
                if (right <= hidden || width <= 0 || left > size.width) return@forEachIndexed
                val name = style.measure(rooms[index]?.name.orEmpty(), style.title, width)
                val x = start + style.padding.x
                drawText(name, style.scheme.onSurface, Offset(x, top), alpha)
                val building = buildingsOfRoom[index].firstOrNull { x + name.size.width + gap + it.size.width <= right }
                if (building != null) {
                    val baseline = top + name.firstBaseline - building.firstBaseline
                    drawText(building, color, Offset(x + name.size.width + gap, baseline), alpha)
                }
            }
        }
    }
}
