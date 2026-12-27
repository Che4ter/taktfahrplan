package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.foundation.lazy.layout.LazyLayoutMeasurePolicy
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.activeCount
import app.taktfahrplan.core.ui.PickMenu
import app.taktfahrplan.core.ui.ScheduleRefreshing
import app.taktfahrplan.core.ui.share.SessionToShare
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.feature.schedule.EmptyResult
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleUiState
import app.taktfahrplan.feature.schedule.ToolbarClearance
import app.taktfahrplan.feature.schedule.choice
import app.taktfahrplan.feature.schedule.toShare
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The [day] as a calendar with rooms side by side, and the whole day in small above it. [onFilter] is called with another
 * day or filter and says whether the calendar may move to the nearest event that is left.
 */
@Composable
internal fun CalendarPane(
    state: ScheduleUiState.Content,
    day: CalendarDay,
    zoomState: CalendarZoomState,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onGestureKnown: () -> Unit,
    onToggleHall: (CalendarGroup) -> Unit,
    onResetFilter: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onFilter: () -> Boolean,
    modifier: Modifier = Modifier,
    /** Not while it leaves the screen for another day. */
    isCurrent: Boolean = true,
) {
    val style = rememberCalendarStyle()
    var openHour by rememberSaveable { mutableStateOf<String?>(null) }
    var menuKey by rememberSaveable { mutableStateOf<String?>(null) }
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }
    val share = rememberSessionSharing(state.colorMode)
    val motionSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    SideEffect {
        zoomState.motionSpec = motionSpec
        zoomState.show(day, state.closestToNow)
    }
    LaunchedEffect(zoomState, day.layout) { zoomState.settleFold() }
    LaunchedEffect(zoomState) { zoomState.keepReadable() }
    LaunchedEffect(zoomState) { zoomState.noteRests() }
    LaunchedEffect(zoomState, day.day, state.closestToNow) { zoomState.glideToNow() }
    val cardSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(zoomState, cardSpec, fadeSpec) {
        launch { zoomState.springIntoCards(cardSpec) }
        launch { zoomState.fades.run(fadeSpec) }
    }
    val entrance = remember(zoomState) { Entrance() }
    LaunchedEffect(zoomState, day.day, state.choice, isCurrent) {
        if (!isCurrent) {
            entrance.isOver = false
            return@LaunchedEffect
        }
        if (state.filter.activeCount > 0) {
            // A day that comes in is at the right place from the start.
            zoomState.showNearestIfEmpty(animated = entrance.isOver, onFilter)
        } else {
            val _ = onFilter()
        }
        entrance.isOver = true
    }

    Column(modifier.fillMaxSize()) {
        if (day.items.isNotEmpty()) TimeScrubber(day, state.colorMode, zoomState, style)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (day.items.isEmpty()) {
                EmptyResult(state, onResetFilter, onSelectDay, Modifier.fillMaxSize(), bottomPadding = ToolbarClearance)
            } else {
                CalendarGrid(
                    day = day,
                    colorMode = state.colorMode,
                    state = zoomState,
                    style = style,
                    onOpenSession = onOpenSession,
                    onOpenHour = { openHour = it.key },
                    onOpenMenu = {
                        menuKey = it.key
                        isMenuOpen = true
                        onGestureKnown()
                    },
                    onSetPick = onSetPick,
                    onSetTurnedDown = onSetTurnedDown,
                    onShare = share,
                    onToggleHall = onToggleHall,
                )
            }
            val touched = day.items.firstOrNull { it.key == menuKey } as? SessionItem
            LaunchedEffect(touched == null) {
                // Else the menu would open by itself when the session is back.
                if (touched == null) isMenuOpen = false
            }
            if (touched != null) {
                AtBlock(touched, zoomState, style) {
                    PickMenu(
                        expanded = isMenuOpen,
                        state = touched.row.pickMenuState,
                        onSetPick = { onSetPick(touched.row.id, it) },
                        onSetTurnedDown = { onSetTurnedDown(touched.row.id, it) },
                        onDismiss = { isMenuOpen = false },
                        onShare = { share(touched.row.toShare()) },
                        way = touched.row.way,
                    )
                }
            }
            if (state.refreshing) ScheduleRefreshing(Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
        }
    }

    val hour = day.items.firstOrNull { it.key == openHour } as? HourItem
    if (hour != null) {
        HourSheet(
            hour = hour,
            colorMode = state.colorMode,
            onOpenSession = onOpenSession,
            onSetPick = onSetPick,
            onSetTurnedDown = onSetTurnedDown,
            onGestureKnown = onGestureKnown,
            onUnfold = { onToggleHall(hour.group) },
            onDismiss = { openHour = null },
        )
    }
}

private class Entrance(var isOver: Boolean = false)

/** Lays [content] over the part of the block of [item] that is in view. */
@Composable
private fun AtBlock(
    item: SessionItem,
    state: CalendarZoomState,
    style: CalendarStyle,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.layout { measurable, constraints ->
            val grid = Rect(
                left = style.metrics.railWidth,
                top = state.headerHeight,
                right = constraints.maxWidth.toFloat(),
                bottom = constraints.maxHeight.toFloat(),
            )
            val block = state.boundsOf(item).translate(grid.left - state.scrollX, grid.top - state.scrollY)
            val inView = block.intersect(grid).roundToIntRect()
            val placeable = measurable.measure(
                Constraints.fixed(inView.width.coerceAtLeast(0), inView.height.coerceAtLeast(0)),
            )
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(inView.topLeft) }
        },
        content = content,
    )
}

@Composable
private fun CalendarGrid(
    day: CalendarDay,
    colorMode: ColorMode,
    state: CalendarZoomState,
    style: CalendarStyle,
    onOpenSession: (SessionId) -> Unit,
    onOpenHour: (HourItem) -> Unit,
    onOpenMenu: (SessionItem) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onShare: (SessionToShare) -> Unit,
    onToggleHall: (CalendarGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val overscroll = rememberOverscrollEffect() ?: NoOverscroll
    val decay = rememberSplineBasedDecay<Float>()
    val nestedScroll = remember { NestedScrollDispatcher() }
    val gestures = remember(state, scope, decay, overscroll) { CalendarGestures(state, scope, decay, overscroll, nestedScroll) }
    val scroll = { distance: Offset ->
        scope.launch { state.animateScrollBy(distance) }
        Unit
    }

    val currentOnOpenSession by rememberUpdatedState(onOpenSession)
    val currentOnOpenHour by rememberUpdatedState(onOpenHour)
    val currentOnOpenMenu by rememberUpdatedState(onOpenMenu)
    val currentOnSetPick by rememberUpdatedState(onSetPick)
    val currentOnSetTurnedDown by rememberUpdatedState(onSetTurnedDown)
    val currentOnShare by rememberUpdatedState(onShare)
    val items = remember(day, colorMode, state, style) {
        CalendarItems(day) { rank, item ->
            val order = Modifier
                .semantics { traversalIndex = rank.toFloat() }
                // Only a keyboard moves the focus here.
                .onFocusChanged { if (it.isFocused) scope.launch { state.reveal(item) } }
            when (item) {
                is SessionItem -> SessionBlock(
                    item = item,
                    colorMode = colorMode,
                    state = state,
                    style = style,
                    onClick = { currentOnOpenSession(item.row.id) },
                    onOpenMenu = { currentOnOpenMenu(item) },
                    onSetPick = { currentOnSetPick(item.row.id, it) },
                    onSetTurnedDown = { currentOnSetTurnedDown(item.row.id, it) },
                    onShare = { currentOnShare(item.row.toShare()) },
                    modifier = order,
                )
                is HourItem -> HourBlock(
                    item = item,
                    colorMode = colorMode,
                    state = state,
                    style = style,
                    onClick = { item.starting.singleOrNull()?.let { currentOnOpenSession(it.id) } ?: currentOnOpenHour(item) },
                    modifier = order,
                )
            }
        }
    }

    val calendar = stringResource(R.string.view_calendar)
    val resources = LocalResources.current
    val roomActions = listOf(R.string.calendar_rooms_left to -1f, R.string.calendar_rooms_right to 1f).map { (name, pages) ->
        CustomAccessibilityAction(stringResource(name)) {
            scope.launch { state.turnPages(Offset(pages, 0f)) }
            true
        }
    }
    val focus = remember { FocusRequester() }
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val isKeyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    Layout(
        content = {
            LazyLayout(
                itemProvider = { items },
                modifier = Modifier
                    .focusRequester(focus)
                    .focusable(interactionSource = interactions)
                    .then(if (isFocused && isKeyboard) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface) else Modifier)
                    .clipToBounds()
                    .overscroll(overscroll)
                    .timeGrid(day, state, style)
                    .semantics {
                        isTraversalGroup = true
                        contentDescription = calendar
                        stateDescription = state.spokenView(resources)
                        customActions = roomActions
                        // Sideways it is the header that scrolls: with both, a screen reader would only ever go sideways.
                        verticalScrollAxisRange = ScrollAxisRange({ state.scrollY }, { state.maxScrollY })
                        scrollBy { x, y ->
                            scroll(Offset(x, y))
                            true
                        }
                    },
                measurePolicy = remember(items, state) { visibleItemsPolicy(items.day, state) },
            )
            CalendarHeader(day, state, style, onToggleHall, scroll)
            TimeRail(day, state, style)
        },
        modifier = modifier
            .fillMaxSize()
            .calendarKeys(state) { movement ->
                // What had the focus can leave with the page.
                focus.requestFocus()
                scope.launch { movement() }
            }
            .nestedScroll(NoNestedScroll, nestedScroll)
            .pointerInput(gestures) { with(gestures) { detect() } },
    ) { (body, header, rail), constraints ->
        state.measured(Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()), style.metrics)
        val left = style.metrics.railWidth.roundToInt()
        val top = state.headerHeight.roundToInt()
        val width = (constraints.maxWidth - left).coerceAtLeast(0)
        val height = (constraints.maxHeight - top).coerceAtLeast(0)
        val bodyPlaced = body.measure(Constraints.fixed(width, height))
        val headerPlaced = header.measure(Constraints.fixed(width, top))
        val railPlaced = rail.measure(Constraints.fixed(left, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            bodyPlaced.place(left, top)
            headerPlaced.place(left, 0)
            railPlaced.place(0, top)
        }
    }
}

private data class PlacedBlock(val block: Placeable, val left: Int, val top: Int, val zIndex: Float)

/** Composes what is in view. Moving the calendar only moves the layers, so it neither composes nor measures. */
private fun visibleItemsPolicy(day: CalendarDay, state: CalendarZoomState) = LazyLayoutMeasurePolicy { constraints ->
    val placed = state.visibleItems.filter { it < day.items.size }.flatMap { index ->
        val item = day.items[index]
        val bounds = state.boundsOf(item)
        val left = bounds.left.roundToInt()
        val top = bounds.top.roundToInt()
        val size = Constraints.fixed(
            width = (bounds.right.roundToInt() - left).coerceAtLeast(1),
            height = (bounds.bottom.roundToInt() - top).coerceAtLeast(1),
        )
        // Picks can be wider than their column.
        val zIndex = if ((item as? SessionItem)?.row?.pick != null) 1f else 0f
        compose(index).map { PlacedBlock(it.measure(size), left, top, zIndex) }
    }
    layout(constraints.maxWidth, constraints.maxHeight) {
        placed.forEach { (block, left, top, zIndex) ->
            block.placeWithLayer(0, 0, zIndex) {
                translationX = (left - state.scrollX).roundToInt().toFloat()
                translationY = (top - state.scrollY).roundToInt().toFloat()
                scaleX = state.blockScale
                scaleY = state.blockScale
            }
        }
    }
}

private class CalendarItems(
    val day: CalendarDay,
    private val content: @Composable (rank: Int, item: CalendarItem) -> Unit,
) : LazyLayoutItemProvider {
    /** The place of each item when they are read out: what starts first, and from left to right what starts together. */
    private val ranks = IntArray(day.items.size).also { ranks ->
        day.items.indices.sortedWith(compareBy({ day.items[it].from }, { day.items[it].column }))
            .forEachIndexed { rank, index -> ranks[index] = rank }
    }

    private val indices by lazy { day.items.withIndex().associate { (index, item) -> item.key to index } }

    override val itemCount: Int
        get() = day.items.size

    @Composable
    override fun Item(index: Int, key: Any) = content(ranks[index], day.items[index])

    override fun getKey(index: Int): Any = day.items[index].key

    override fun getContentType(index: Int): Any = day.items[index]::class

    override fun getIndex(key: Any): Int = indices[key] ?: -1
}

private object NoNestedScroll : NestedScrollConnection

private object NoOverscroll : OverscrollEffect {
    override val isInProgress: Boolean
        get() = false

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset =
        performScroll(delta)

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        val _ = performFling(velocity)
    }
}
