package app.taktfahrplan.feature.schedule

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.activeCount
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.feature.schedule.calendar.CalendarPane
import app.taktfahrplan.feature.schedule.calendar.CalendarZoomState
import app.taktfahrplan.feature.schedule.calendar.rememberCalendarZoomStates
import kotlinx.coroutines.launch

@Composable
internal fun ScheduleScreen(
    uiState: ScheduleUiState,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onShowNow: () -> Unit,
    onSearch: (String) -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
    onSetColorMode: (ColorMode) -> Unit,
    onSetFilter: (filter: ScheduleFilter, followsNow: Boolean) -> Unit,
    onResetFilter: () -> Unit,
    onExpandGroup: (String) -> Unit,
    onSetView: (ScheduleView) -> Unit,
    onToggleHall: (CalendarGroup) -> Unit,
    onToggleEarlier: () -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    /** The visitor has seen or used the gestures that plan a session. */
    onGestureKnown: () -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.schedule)
    when (uiState) {
        ScheduleUiState.Loading -> WithoutSchedule(onOpenSettings, modifier.semantics { paneTitle = title }) { Loading() }

        is ScheduleUiState.Offline -> WithoutSchedule(onOpenSettings, modifier.semantics { paneTitle = title }) {
            FirstStartFailed(uiState, onRetry = onRefresh)
        }

        is ScheduleUiState.Content -> {
            val lists = rememberListStates(uiState)
            val listState = lists.of(uiState)
            val dayInView = rememberDayInView(uiState, listState)
            val calendars = rememberCalendarZoomStates()
            val calendarState = calendars.show(uiState.day)
            val timeInView = remember(lists, calendars) { TimeInView(lists, calendars) }
            SideEffect { timeInView.arrive(uiState, onShowEarlier = onToggleEarlier) }
            val scope = rememberCoroutineScope()
            val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(listState)
            val toolbar = rememberToolbarScrollBehavior(
                isScrolling = {
                    listState.isScrollInProgress || calendarState.isHeld || calendarState.motion != CalendarZoomState.Motion.None
                },
            )
            val showBars = {
                scrollBehavior.state.heightOffset = 0f
                toolbar.state.offset = 0f
            }
            var searchOpen by rememberSaveable { mutableStateOf(uiState.searching) }
            val snackbars = remember { SnackbarHostState() }
            val hint = uiState.hint?.takeIf { !isScreenReaderOn() }
            val nudges = hint == PickHint.Swipe && areAnimationsOn()
            var filterOpen by rememberSaveable { mutableStateOf(false) }
            var nowRequested by remember { mutableStateOf(false) }
            val closeSearch = {
                searchOpen = false
                onSearch("")
            }

            // A message about the plan goes first.
            HintLine(hint, canShow = !nudges && uiState.lastChange == null, snackbars, onSeen = onGestureKnown)
            BackHandler(enabled = searchOpen, onBack = closeSearch)
            LaunchedEffect(nowRequested, uiState) {
                // The list for today may arrive later than the tap.
                val isThere = uiState.day == uiState.today && !uiState.searching && uiState.filter.startWindow == StartWindow.Any
                if (nowRequested && isThere) {
                    if (uiState.calendar != null) {
                        // Outlives this effect, which ends with the next state.
                        scope.launch { calendarState.goToNow() }
                    } else {
                        uiState.indexOfNow()?.let { listState.scrollToItem(it) }
                    }
                    nowRequested = false
                }
            }

            Scaffold(
                modifier = modifier
                    .semantics { paneTitle = title }
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .nestedScroll(toolbar),
                topBar = {
                    ScheduleHeader(
                        state = uiState,
                        selectedDay = dayInView.day,
                        searchOpen = searchOpen,
                        collapse = scrollBehavior.state,
                        onOpenSearch = { searchOpen = true },
                        onCloseSearch = closeSearch,
                        onSearch = onSearch,
                        onOpenSettings = onOpenSettings,
                        onSetView = { view ->
                            showBars()
                            // Results are always a list.
                            if (view == ScheduleView.Calendar && uiState.searching) closeSearch()
                            timeInView.leave(uiState, view)
                            onSetView(view)
                        },
                        onRefresh = onRefresh,
                        onSelectDay = { day ->
                            onSelectDay(day)
                            dayInView.onTap(day)
                            showBars()
                            if (uiState.searching) scope.launch { listState.scrollToItem(uiState.indexOfDay(day)) }
                        },
                        onToggleKind = onToggleKind,
                        onToggleTrack = onToggleTrack,
                        onSetColorMode = onSetColorMode,
                    )
                },
                snackbarHost = {
                    PickSnackbarHost(
                        change = uiState.lastChange,
                        onUndo = onUndo,
                        onShown = onChangeShown,
                        modifier = Modifier.padding(bottom = ToolbarClearance),
                        hostState = snackbars,
                    )
                },
            ) { padding ->
                // A group, so that a screen reader reads the toolbar before the content, but not before the header.
                Box(Modifier.fillMaxSize().padding(padding).semantics { isTraversalGroup = true }) {
                    ScheduleViews(uiState) { shown ->
                        if (shown.calendar != null) {
                            CalendarPane(
                                state = shown,
                                day = shown.calendar,
                                zoomState = calendars[shown.day],
                                onOpenSession = onOpenSession,
                                onSetPick = onSetPick,
                                onSetTurnedDown = onSetTurnedDown,
                                onGestureKnown = onGestureKnown,
                                onToggleHall = onToggleHall,
                                onResetFilter = onResetFilter,
                            )
                        } else {
                            Refreshable(shown.refreshing, onRefresh) {
                                ScheduleListPane(
                                    state = shown,
                                    listState = lists.of(shown),
                                    onOpenSession = onOpenSession,
                                    onExpandGroup = onExpandGroup,
                                    onToggleEarlier = onToggleEarlier,
                                    onSetPick = onSetPick,
                                    onSetTurnedDown = onSetTurnedDown,
                                    onResetFilter = onResetFilter,
                                    nudges = nudges,
                                    onGestureKnown = onGestureKnown,
                                    modifier = Modifier.nestedScroll(dayInView),
                                )
                            }
                        }
                    }
                    ScheduleToolbar(
                        zoom = calendarState.takeIf { uiState.calendar?.items?.isNotEmpty() == true },
                        showsNow = uiState.today != null,
                        activeFilters = uiState.filter.activeCount,
                        scrollBehavior = toolbar,
                        onShowNow = {
                            searchOpen = false
                            nowRequested = true
                            onShowNow()
                        },
                        onOpenFilter = { filterOpen = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            if (filterOpen) {
                FilterSheet(uiState, onSetFilter, onRefresh, onDismiss = { filterOpen = false })
            }
        }
    }
}

/**
 * Each day keeps its scroll position, also during a search. When the filter changes, all lists start from the top, else
 * they would stay at the session they showed before. The results of a search start at the selected day.
 */
@Composable
private fun rememberListStates(state: ScheduleUiState.Content): ListStates {
    val days = CongressDay.entries.map { rememberLazyListState() }
    val search = rememberLazyListState()
    val lists = remember { ListStates(days, search) }
    val shown = remember { Shown(state.choice) }
    SideEffect {
        val choice = state.choice
        if (shown.choice.withoutQuery() != choice.withoutQuery()) days.forEach { it.requestScrollToItem(0) }
        if (shown.choice != choice && state.searching) search.requestScrollToItem(state.indexOfDay(state.day))
        shown.choice = choice
    }
    return lists
}

internal class ListStates(private val days: List<LazyListState>, private val search: LazyListState) {
    fun of(state: ScheduleUiState.Content): LazyListState = if (state.searching) search else days[state.day.ordinal]
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class) // reason: the loading indicator has no stable API yet
@Composable
private fun Refreshable(isRefreshing: Boolean, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pull,
        indicator = {
            if (isRefreshing) {
                Loading(Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
            } else {
                PullToRefreshDefaults.LoadingIndicator(pull, isRefreshing = false, Modifier.align(Alignment.TopCenter))
            }
        },
        content = content,
    )
}

/** What the visitor chose, so without the start window that moves with the time. */
private data class FilterChoice(val filter: ScheduleFilter, val followsNow: Boolean) {
    fun withoutQuery() = copy(filter = filter.copy(query = ""))
}

private val ScheduleUiState.Content.choice: FilterChoice
    get() = FilterChoice(if (followsNow) filter.with(StartWindow.Any) else filter, followsNow)

private class Shown(var choice: FilterChoice)

@Composable
private fun rememberDayInView(state: ScheduleUiState.Content, listState: LazyListState): DayInView {
    val currentState by rememberUpdatedState(state)
    return remember(listState, state.filter.query) { DayInView({ currentState }, listState) }
}

/**
 * The day of the selected tab. In the results of a search it follows the list, but few hits may not reach the top.
 * Then the tab that was tapped counts until the visitor scrolls.
 */
private class DayInView(state: () -> ScheduleUiState.Content, listState: LazyListState) : NestedScrollConnection {
    private var tapped by mutableStateOf<CongressDay?>(null)

    val day: CongressDay by derivedStateOf {
        val content = state()
        if (content.searching) tapped ?: content.groupAt(listState.firstVisibleItemIndex)?.day ?: content.day else content.day
    }

    fun onTap(day: CongressDay) {
        tapped = day
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f) tapped = null
        return Offset.Zero
    }
}

@Composable
private fun WithoutSchedule(onOpenSettings: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Scaffold(
        modifier = modifier,
        topBar = {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets).padding(4.dp), Alignment.CenterEnd) {
                SettingsButton(onOpenSettings)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun FirstStartFailed(state: ScheduleUiState.Offline, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(firstStartText(state.error)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            text = stringResource(R.string.first_start_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry, enabled = !state.retrying, shape = MaterialTheme.shapes.medium) {
            Text(stringResource(if (state.retrying) R.string.loading else R.string.retry))
        }
    }
}

@StringRes
private fun firstStartText(error: SyncError) = when (error) {
    SyncError.Offline -> R.string.first_start_offline
    SyncError.Server -> R.string.first_start_server
    SyncError.Format -> R.string.first_start_format
    SyncError.Storage -> R.string.first_start_storage
}
