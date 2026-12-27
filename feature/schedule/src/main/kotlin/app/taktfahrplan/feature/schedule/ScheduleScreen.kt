package app.taktfahrplan.feature.schedule

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.feature.schedule.calendar.CalendarPane
import app.taktfahrplan.feature.schedule.calendar.rememberCalendarZoomState
import app.taktfahrplan.feature.schedule.calendar.timeScrubberHeight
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
    onTogglePick: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onTurnDown: (SessionId) -> Unit,
    onHintShown: (PickHint) -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        ScheduleUiState.Loading -> WithoutSchedule(onOpenSettings, modifier) {
            val description = stringResource(R.string.loading)
            CircularProgressIndicator(Modifier.semantics { contentDescription = description })
        }

        is ScheduleUiState.Offline -> WithoutSchedule(onOpenSettings, modifier) {
            FirstStartFailed(uiState, onRetry = onRefresh)
        }

        is ScheduleUiState.Content -> {
            val listState = rememberListState(uiState)
            val dayInView = rememberDayInView(uiState, listState)
            val calendarState = rememberCalendarZoomState()
            val scope = rememberCoroutineScope()
            val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(listState)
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
            if (hint != null && !nudges && uiState.lastChange == null) HintMessage(hint, snackbars, onHintShown)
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
                modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                        onSetView = {
                            scrollBehavior.state.heightOffset = 0f
                            onSetView(it)
                        },
                        onRefresh = onRefresh,
                        onSelectDay = { day ->
                            onSelectDay(day)
                            dayInView.onTap(day)
                            scrollBehavior.state.heightOffset = 0f
                            if (uiState.searching) scope.launch { listState.scrollToItem(uiState.indexOfDay(day)) }
                        },
                        onOpenFilter = { filterOpen = true },
                        onShowNow = {
                            searchOpen = false
                            nowRequested = true
                            onShowNow()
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
                        modifier = Modifier.padding(bottom = if (uiState.calendar == null) 0.dp else timeScrubberHeight()),
                        hostState = snackbars,
                    )
                },
            ) { padding ->
                if (uiState.calendar != null) {
                    CalendarPane(
                        state = uiState,
                        day = uiState.calendar,
                        zoomState = calendarState,
                        onOpenSession = onOpenSession,
                        onTogglePick = onTogglePick,
                        onSetPick = onSetPick,
                        onTurnDown = onTurnDown,
                        onToggleHall = onToggleHall,
                        onResetFilter = onResetFilter,
                        modifier = Modifier.padding(padding),
                    )
                    return@Scaffold
                }
                PullToRefreshBox(uiState.refreshing, onRefresh, Modifier.fillMaxSize().padding(padding)) {
                    ScheduleListPane(
                        state = uiState,
                        listState = listState,
                        onOpenSession = onOpenSession,
                        onExpandGroup = onExpandGroup,
                        onToggleEarlier = onToggleEarlier,
                        onSetPick = onSetPick,
                        onTurnDown = onTurnDown,
                        onResetFilter = onResetFilter,
                        nudges = nudges,
                        onNudged = { onHintShown(PickHint.Swipe) },
                        modifier = Modifier.nestedScroll(dayInView),
                    )
                }
            }

            if (filterOpen) {
                FilterSheet(uiState, onSetFilter, onDismiss = { filterOpen = false })
            }
        }
    }
}

/**
 * Each day keeps its scroll position, also during a search. When the filter changes, all lists start from the top, else
 * they would stay at the session they showed before. The results of a search start at the selected day.
 */
@Composable
private fun rememberListState(state: ScheduleUiState.Content): LazyListState {
    val days = CongressDay.entries.map { rememberLazyListState() }
    val search = rememberLazyListState()
    val shown = remember { Shown(state.choice) }
    SideEffect {
        val choice = state.choice
        if (shown.choice.withoutQuery() != choice.withoutQuery()) days.forEach { it.requestScrollToItem(0) }
        if (shown.choice != choice && state.searching) search.requestScrollToItem(state.indexOfDay(state.day))
        shown.choice = choice
    }
    return if (state.searching) search else days[state.day.ordinal]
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
            TaktfahrplanTopAppBar(stringResource(R.string.schedule), actions = { SettingsButton(onOpenSettings) })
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
