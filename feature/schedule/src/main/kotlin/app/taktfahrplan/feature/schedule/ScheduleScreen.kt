package app.taktfahrplan.feature.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.isScreenReaderOn
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.FirstStartFailed
import app.taktfahrplan.core.ui.LoadingCitizen
import app.taktfahrplan.core.ui.LoadingCitizenSize
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.ScheduleLoading
import app.taktfahrplan.core.ui.ScheduleRefreshing
import app.taktfahrplan.feature.schedule.calendar.CalendarPane
import app.taktfahrplan.feature.schedule.calendar.CalendarZoomState
import app.taktfahrplan.feature.schedule.calendar.rememberCalendarZoomStates
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun ScheduleScreen(
    uiState: ScheduleUiState,
    onOpenSession: (SessionId) -> Unit,
    onRefresh: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onShowNow: () -> Unit,
    onSearch: (String) -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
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
    search: String? = null,
    onSearchShown: () -> Unit = {},
) {
    val title = stringResource(R.string.schedule)
    when (uiState) {
        ScheduleUiState.Loading -> WithoutSchedule(modifier.semantics { paneTitle = title }) {
            ScheduleLoading()
        }

        is ScheduleUiState.Offline -> WithoutSchedule(modifier.semantics { paneTitle = title }) {
            FirstStartFailed(uiState.error, uiState.retrying, onRetry = onRefresh, Modifier.verticalScroll(rememberScrollState()))
        }

        is ScheduleUiState.Content -> {
            val lists = rememberListStates(uiState)
            val listState = lists.of(uiState)
            val dayInView = rememberDayInView(uiState, listState)
            val calendars = rememberCalendarZoomStates()
            val calendarState = calendars.show(uiState.day, uiState.today)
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
                // Else a fling of the list that leaves would hide them again.
                scope.launch { listState.stopScroll() }
                scrollBehavior.state.heightOffset = 0f
                toolbar.state.offset = 0f
            }
            var searchOpen by rememberSaveable { mutableStateOf(uiState.searching) }
            val searchField = rememberTextFieldState(uiState.filter.query)
            // A search that came from outside is there to read its results, not to type.
            var searchTakesFocus by rememberSaveable { mutableStateOf(true) }
            val snackbars = remember { SnackbarHostState() }
            val hint = uiState.hint?.takeIf { !isScreenReaderOn() }
            val nudges = hint == PickHint.Swipe && areAnimationsOn()
            var filterOpen by rememberSaveable { mutableStateOf(false) }
            val currentState by rememberUpdatedState(uiState)
            val filterMoves = rememberSaveable(saver = FilterMoves.Saver) { FilterMoves() }
            SideEffect { filterMoves.show(uiState.day) }
            val nowJob = remember { mutableStateOf<Job?>(null) }
            val selectDay = { day: CongressDay ->
                // A zoom that is running goes on, the other day takes it over.
                if (filterMoves.isGoingToNow) nowJob.value?.cancel()
                filterMoves.isGoingToNow = false
                onSelectDay(day)
                dayInView.onTap(day)
                showBars()
                if (uiState.searching) scope.launch { listState.scrollToItem(uiState.indexOfDay(day)) }
            }
            val closeSearch = {
                searchOpen = false
                searchField.clearText()
                onSearch("")
            }
            LaunchedEffect(search) {
                if (search == null) return@LaunchedEffect
                searchField.setTextAndPlaceCursorAtEnd(search)
                searchTakesFocus = false
                searchOpen = true
                onSearch(search)
                showBars()
                // Whoever comes for a room wants to know what is on there now. Not in this effect, which ends with the search.
                scope.launch {
                    val results = snapshotFlow { currentState }.first { it.filter.query == search }
                    lists.of(results).scrollToItem(results.indexOfResultAhead())
                }
                onSearchShown()
            }

            // A message about the plan goes first.
            HintLine(hint, canShow = !nudges && uiState.lastChange == null, snackbars, onSeen = onGestureKnown)
            BackHandler(enabled = searchOpen, onBack = closeSearch)
            val showNow = {
                searchOpen = false
                searchField.clearText()
                filterMoves.isGoingToNow = true
                onShowNow()
                nowJob.value?.cancel()
                nowJob.value = scope.launch {
                    // The schedule for today may arrive later than the tap.
                    val today = snapshotFlow { currentState }.first {
                        it.day == it.today && !it.searching && it.filter.startWindow == StartWindow.Any
                    }
                    if (today.calendar != null) {
                        val calendar = calendars[today.day]
                        val _ = snapshotFlow { calendar.day?.day }.first { it == today.day }
                        filterMoves.stayAtNow(today)
                        calendar.goToNow()
                    } else {
                        // First, because a finger on the list ends the scroll and this job.
                        filterMoves.stayAtNow(today)
                        today.indexOfNow()?.let { lists.of(today).scrollToItem(it) }
                    }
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
                        searchField = searchField.takeIf { searchOpen },
                        searchTakesFocus = searchTakesFocus,
                        collapse = scrollBehavior.state,
                        onOpenSearch = {
                            // The field makes the header higher, and what was scrolled away before would then be cut off.
                            showBars()
                            searchTakesFocus = true
                            searchOpen = true
                        },
                        onCloseSearch = closeSearch,
                        onSearch = onSearch,
                        onOpenFilter = { filterOpen = true },
                        onSetView = { view ->
                            showBars()
                            // Results are always a list.
                            if (view == ScheduleView.Calendar && uiState.searching) closeSearch()
                            timeInView.leave(uiState, view)
                            onSetView(view)
                        },
                        onRefresh = onRefresh,
                        onSelectDay = selectDay,
                        onToggleNew = { onSetFilter(uiState.filter.copy(onlyNew = !uiState.filter.onlyNew), uiState.followsNow) },
                        onToggleKind = onToggleKind,
                        onToggleTrack = onToggleTrack,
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
                                isCurrent = shown === uiState,
                                onOpenSession = onOpenSession,
                                onSetPick = onSetPick,
                                onSetTurnedDown = onSetTurnedDown,
                                onGestureKnown = onGestureKnown,
                                onToggleHall = onToggleHall,
                                onResetFilter = onResetFilter,
                                onSelectDay = selectDay,
                                onFilter = { filterMoves.begin(uiState) },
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
                                    onSelectDay = selectDay,
                                    nudges = nudges,
                                    onGestureKnown = onGestureKnown,
                                    modifier = Modifier.nestedScroll(dayInView),
                                )
                            }
                        }
                    }
                    ScheduleToolbar(
                        isCalendar = uiState.calendar != null,
                        zoom = calendarState.takeIf { uiState.calendar?.items?.isNotEmpty() == true },
                        showsNow = uiState.today != null,
                        scrollBehavior = toolbar,
                        onShowNow = showNow,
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
 * they would stay at the session they showed before. The results of a search start at the selected day. The list of a new
 * congress day starts at the current time, wherever the visitor had scrolled it before.
 */
@Composable
private fun rememberListStates(state: ScheduleUiState.Content): ListStates {
    val days = CongressDay.entries.map { rememberLazyListState() }
    val search = rememberLazyListState()
    val lists = remember { ListStates(days, search) }
    val shown = remember { Shown(state.choice) }
    val started = rememberSaveable(saver = StartedDay.Saver) { StartedDay(state.today) }
    SideEffect {
        val choice = state.choice
        if (shown.choice.withoutQuery() != choice.withoutQuery()) days.forEach { it.requestScrollToItem(0) }
        if (shown.choice != choice && state.searching) search.requestScrollToItem(state.indexOfDay(state.day))
        shown.choice = choice
        val isListOfToday = state.day == state.today && !state.searching && state.calendar == null
        if (isListOfToday && started.day != state.today) {
            lists.of(state).requestScrollToItem(state.indexToStartAtNow())
            started.day = state.today
        }
    }
    return lists
}

/** The last congress day whose list has started at the current time. */
private class StartedDay(var day: CongressDay?) {
    companion object {
        val Saver: Saver<StartedDay, String> =
            Saver(save = { it.day?.name.orEmpty() }, restore = { name -> StartedDay(CongressDay.entries.find { it.name == name }) })
    }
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
                ScheduleRefreshing(Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
            } else {
                PullToRefreshDefaults.IndicatorBox(
                    state = pull,
                    isRefreshing = false,
                    modifier = Modifier.align(Alignment.TopCenter).size(LoadingCitizenSize),
                    containerColor = Color.Transparent,
                    elevation = 0.dp,
                ) {
                    LoadingCitizen(progress = { pull.distanceFraction.coerceIn(0f, 1f) })
                }
            }
        },
        content = content,
    )
}

/** What the visitor chose, so without the start window that moves with the time. */
internal data class FilterChoice(val filter: ScheduleFilter, val followsNow: Boolean) {
    fun withoutQuery() = copy(filter = filter.copy(query = ""))
}

internal val ScheduleUiState.Content.choice: FilterChoice
    get() = FilterChoice(if (followsNow) filter.with(StartWindow.Any) else filter, followsNow)

private class Shown(var choice: FilterChoice)

/**
 * Lets the calendar look for the nearest event once for each day and filter, also if it left the screen in between.
 * Not where the visitor asked for the current time.
 */
internal class FilterMoves(private var handled: String? = null) {
    private var day: CongressDay? = null

    /** From the tap until the day of today is there. */
    var isGoingToNow = false

    /** Every day looks again when the visitor comes back to it, also if the other one had no time to look. */
    fun show(day: CongressDay) {
        if (this.day != null && this.day != day) handled = null
        this.day = day
    }

    /** Whether the day and the filter of [state] are new. The next call says no. */
    fun begin(state: ScheduleUiState.Content): Boolean {
        val key = keyOf(state)
        if (isGoingToNow || key == handled) return false
        handled = key
        return true
    }

    fun stayAtNow(state: ScheduleUiState.Content) {
        handled = keyOf(state)
        isGoingToNow = false
    }

    /** The same after the end of the process, when a set can have another order. */
    private fun keyOf(state: ScheduleUiState.Content): String {
        val (filter, followsNow) = state.choice
        val sorted = filter.copy(
            kinds = filter.kinds.sorted().toSet(),
            tracks = filter.tracks.sorted().toSet(),
            languages = filter.languages.sorted().toSet(),
            stages = filter.stages.sorted().toSet(),
            otherRooms = filter.otherRooms.sorted().toSet(),
            halls = filter.halls.sorted().toSet(),
        )
        return "${state.day} $followsNow $sorted"
    }

    companion object {
        val Saver: Saver<FilterMoves, String> = Saver(save = { it.handled }, restore = ::FilterMoves)
    }
}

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
private fun WithoutSchedule(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Scaffold(modifier) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { content() }
    }
}
