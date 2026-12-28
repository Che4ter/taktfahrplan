package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.speakerNames
import app.taktfahrplan.core.model.wayTo
import app.taktfahrplan.core.ui.CountTab
import app.taktfahrplan.core.ui.DayTabs
import app.taktfahrplan.core.ui.DayTabsDefaults
import app.taktfahrplan.core.ui.EmptyState
import app.taktfahrplan.core.ui.EmptyStateButton
import app.taktfahrplan.core.ui.FirstStartFailed
import app.taktfahrplan.core.ui.FirstStartFailedLine
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.ScheduleLoading
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.SessionRowState
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.rememberReportingUriHandler
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.core.ui.share.toShare
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.taktfahrplan.core.ui.R as UiR

@Composable
internal fun PlanScreen(
    uiState: PlanUiState,
    onRetry: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onSetPick: (Session, PickState?) -> Unit,
    onSetWatched: (SessionId, Boolean) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    onRemovePick: (SessionId) -> Unit,
    onSaveOwn: (PlanItem.Own) -> Unit,
    onDeleteOwn: (Long) -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    onChangesSeen: (List<UnseenChange>) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    onOpenSettings: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    otherMessages: @Composable (hostState: SnackbarHostState, isCovered: Boolean) -> Unit = { _, _ -> },
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val content = uiState as? PlanUiState.Content
    // Up here, so that the positions outlive the moment without content after a restart.
    val listStates = CongressDay.entries.associateWith { day -> key(day) { rememberLazyListState() } }
    val watchLaterState = rememberLazyListState()
    var showsWatchLater by rememberSaveable { mutableStateOf(false) }
    var showsWatched by rememberSaveable { mutableStateOf(true) }
    var openGap by rememberSaveable { mutableStateOf<String?>(null) }
    var openOwnEntry by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TaktfahrplanTopAppBar(
                    title = stringResource(R.string.plan_title),
                    actions = {
                        if (content != null && !showsWatchLater) {
                            ShareDayButton(content.day, content.now, content.rows, content.watchLater)
                            // Nothing could be saved in a plan of a newer version.
                            if (!content.isPlanFromNewerApp) {
                                AddButton(onAddOwn = { openOwnEntry = NEW_ENTRY }, onImport = dropUnlessResumed(block = onImport))
                            }
                        }
                        SettingsButton(onClick = dropUnlessResumed(block = onOpenSettings))
                    },
                )
                if (content != null) {
                    Tabs(
                        day = content.day.takeIf { !showsWatchLater },
                        onSelectDay = {
                            showsWatchLater = false
                            onSelectDay(it)
                        },
                        plannedDays = content.plannedDays,
                        watchLaterCount = content.watchLater.count { !it.isWatched },
                        onShowWatchLater = { showsWatchLater = true },
                    )
                }
            }
        },
        snackbarHost = { PickSnackbarHost(content?.lastChange, onUndo, onChangeShown, hostState = snackbarHostState) },
    ) { padding ->
        if (content == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { ScheduleLoading() }
            return@Scaffold
        }
        // Nothing could be saved, so nothing is offered.
        if (content.isPlanFromNewerApp) {
            Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.plan_from_newer_app),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return@Scaffold
        }
        CompositionLocalProvider(LocalUriHandler provides rememberReportingUriHandler(snackbarHostState)) {
            if (showsWatchLater) {
                WatchLater(
                    content = content,
                    listState = watchLaterState,
                    onRetry = onRetry,
                    showsWatched = showsWatched,
                    onShowWatched = { showsWatched = it },
                    onSetPick = onSetPick,
                    onSetWatched = onSetWatched,
                    onTurnDown = onTurnDown,
                    onGestureKnown = onGestureKnown,
                    onChangesSeen = onChangesSeen,
                    onOpenSession = onOpenSession,
                    modifier = Modifier.padding(padding),
                )
                return@CompositionLocalProvider
            }
            Day(
                content = content,
                listState = listStates.getValue(content.day),
                onRetry = onRetry,
                onRemovePick = onRemovePick,
                onChangesSeen = onChangesSeen,
                onOpenSession = onOpenSession,
                onOpenShortlist = { onOpenShortlist(content.day) },
                onImport = onImport,
                onOpenGap = { openGap = it.key },
                onOpenOwn = { openOwnEntry = it },
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (content == null) return
    val gap = content.rows.firstNotNullOfOrNull { row -> (row as? PlanRow.Gap)?.takeIf { it.key == openGap } }
    // Filled in the meantime, for example by an import. Undoing that must not open the sheet again.
    LaunchedEffect(gap == null) { if (gap == null) openGap = null }
    otherMessages(snackbarHostState, gap != null || openOwnEntry != null)
    if (gap != null) {
        GapSheet(
            gap = gap,
            colorMode = content.colorMode,
            onSetPick = onSetPick,
            onTurnDown = onTurnDown,
            onGestureKnown = onGestureKnown,
            onOpenSession = onOpenSession,
            onClosed = { openGap = null },
        )
    }
    openOwnEntry?.let { id ->
        OwnEntrySheet(
            entry = content.rows.firstNotNullOfOrNull { it.ownEntry(id) },
            day = content.day,
            suggestedStart = content.newEntryStart,
            rooms = content.rooms,
            onSave = onSaveOwn,
            onDelete = onDeleteOwn,
            onClosed = { openOwnEntry = null },
        )
    }
}

/** The days, and beside them where the program has its buttons, what to watch later. Without a [day] that is selected. */
@Composable
private fun Tabs(
    day: CongressDay?,
    onSelectDay: (CongressDay) -> Unit,
    plannedDays: Set<CongressDay>,
    watchLaterCount: Int,
    onShowWatchLater: () -> Unit,
) {
    val watchLater = @Composable { modifier: Modifier ->
        CountTab(
            label = stringResource(UiR.string.pick_watch_later),
            icon = TaktfahrplanIcons.Play,
            count = watchLaterCount,
            description = pluralStringResource(R.plurals.plan_watch_later_count, watchLaterCount, watchLaterCount),
            isSelected = day == null,
            onClick = onShowWatchLater,
            modifier = modifier,
        )
    }
    BoxWithConstraints {
        if (maxWidth >= DayTabsDefaults.NarrowestSharedRow) {
            Row(Modifier.padding(DayTabsDefaults.SharedRowPadding), verticalAlignment = Alignment.CenterVertically) {
                DayTabs(day, onSelectDay, Modifier.weight(1f), marked = plannedDays)
                watchLater(Modifier.width(DayTabsDefaults.ButtonsWidth))
            }
        } else {
            Column(Modifier.padding(DayTabsDefaults.OwnRowPadding)) {
                DayTabs(day, onSelectDay, marked = plannedDays)
                watchLater(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun PlanRow.ownEntry(id: Long): PlanItem.Own? = when (this) {
    is PlanRow.Entry -> listOf(entry)
    is PlanRow.Conflict -> entries
    is PlanRow.Walk, is PlanRow.Gap, is PlanRow.Now -> emptyList()
}.firstNotNullOfOrNull { entry -> (entry.item as? PlanItem.Own)?.takeIf { it.id == id } }

@Composable
private fun Day(
    content: PlanUiState.Content,
    listState: LazyListState,
    onRetry: () -> Unit,
    onRemovePick: (SessionId) -> Unit,
    onChangesSeen: (List<UnseenChange>) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onOpenShortlist: () -> Unit,
    onImport: () -> Unit,
    onOpenGap: (PlanRow.Gap) -> Unit,
    onOpenOwn: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val items = remember(content) { content.dayItems() }
    fun scrollTo(isGoal: (DayItem) -> Boolean) {
        val index = items.indexOfFirst(isGoal)
        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
    }
    ShowNowOnce(items, listState, isAllowed = content.changes.isEmpty())

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = ListPadding,
    ) {
        items(items, key = { it.key }, contentType = { it.contentType }) { item ->
            when (item) {
                DayItem.Tiles -> {
                    if (content.changes.isNotEmpty()) {
                        PlanChanges(content.changes, onOpenSession, onChangesSeen, Modifier.padding(bottom = 12.dp))
                    }
                    PlanTiles(
                        openCount = content.openCount,
                        conflictCount = content.conflictCount,
                        onOpenShortlist = onOpenShortlist,
                        onShowConflict = { scrollTo { ((it as? DayItem.Row)?.row as? PlanRow.Conflict)?.isAhead == true } },
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    val noSchedule = content.noSchedule
                    if (noSchedule is NoSchedule.Failed && content.rows.isNotEmpty()) {
                        FirstStartFailedLine(noSchedule.error, noSchedule.retrying, onRetry, Modifier.padding(start = 4.dp, bottom = 8.dp))
                    }
                }
                DayItem.Empty -> NoSchedule(content.noSchedule, onRetry) {
                    EmptyDay(hasOpen = content.openCount > 0, onOpenShortlist, onImport)
                }
                is DayItem.Row -> TimelineRow(
                    row = item.row,
                    colorMode = content.colorMode,
                    onOpenSession = onOpenSession,
                    onOpenOwn = onOpenOwn,
                    onOpenGap = onOpenGap,
                    onRemovePick = onRemovePick,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

private val ListPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 16.dp)

/** What to watch later, from all days, and below it what the visitor has watched. */
@Composable
private fun WatchLater(
    content: PlanUiState.Content,
    listState: LazyListState,
    showsWatched: Boolean,
    onShowWatched: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onSetPick: (Session, PickState?) -> Unit,
    onSetWatched: (SessionId, Boolean) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    onChangesSeen: (List<UnseenChange>) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (watched, open) = content.watchLater.partition { it.isWatched }
    KeepPlaceWhenWatched(listState, watched.mapTo(HashSet()) { it.event.session.id })
    LazyColumn(modifier.fillMaxSize(), listState, ListPadding) {
        fun rows(events: List<WatchLaterEvent>) =
            items(events, key = { it.event.session.id.value }, contentType = { "event" }) { event ->
                WatchLaterRow(
                    item = event,
                    colorMode = content.colorMode,
                    onOpenSession = onOpenSession,
                    onSetPick = onSetPick,
                    onSetWatched = onSetWatched,
                    onTurnDown = onTurnDown,
                    onGestureKnown = onGestureKnown,
                    modifier = Modifier.animateItem().padding(bottom = 3.dp),
                )
            }
        if (content.changes.isNotEmpty()) {
            item(key = "changes", contentType = "changes") {
                PlanChanges(content.changes, onOpenSession, onChangesSeen, Modifier.padding(bottom = 12.dp))
            }
        }
        if (content.watchLater.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                NoSchedule(content.noSchedule, onRetry) {
                    EmptyState(TaktfahrplanIcons.Play, stringResource(R.string.plan_watch_later_empty)) {}
                }
            }
        }
        rows(open)
        if (watched.isNotEmpty()) {
            item(key = "watched", contentType = "title") {
                WatchedTitle(watched.size, showsWatched, onShowWatched, Modifier.animateItem())
            }
            if (showsWatched) rows(watched)
        }
    }
}

/**
 * A list follows its first visible row. If that is the one that moves to or from the [watched] ones, the list would jump
 * there with it, so it stays where it is instead. At the very top it also stays, to show a row that comes back above.
 */
@Composable
private fun KeepPlaceWhenWatched(listState: LazyListState, watched: Set<SessionId>) {
    val shown = remember { arrayOf(watched) }
    SideEffect {
        val moved = (shown[0] - watched) + (watched - shown[0])
        shown[0] = watched
        if (moved.isEmpty()) return@SideEffect
        val index = listState.firstVisibleItemIndex
        val offset = listState.firstVisibleItemScrollOffset
        val first = listState.layoutInfo.visibleItemsInfo.find { it.index == index }?.key
        if (index == 0 && offset == 0 || moved.any { it.value == first }) listState.requestScrollToItem(index, offset)
    }
}

/** Says why there is no schedule, or shows what is [otherwise] in its place. */
@Composable
private fun NoSchedule(reason: NoSchedule?, onRetry: () -> Unit, otherwise: @Composable () -> Unit) = when (reason) {
    null -> otherwise()
    NoSchedule.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) { ScheduleLoading() }
    is NoSchedule.Failed -> FirstStartFailed(reason.error, reason.retrying, onRetry, Modifier.fillMaxWidth())
}

/** What stands in the list. Whoever scrolls looks for the goal in [dayItems]. */
private sealed class DayItem(val key: String, val contentType: Any) {
    data object Tiles : DayItem("tiles", "tiles")

    data object Empty : DayItem("empty", "empty")

    data class Row(val row: PlanRow) : DayItem(row.key, row::class)
}

/** From top to bottom. */
private fun PlanUiState.Content.dayItems(): List<DayItem> = buildList {
    add(DayItem.Tiles)
    if (rows.isEmpty()) add(DayItem.Empty)
    rows.mapTo(this, DayItem::Row)
}

/**
 * Makes sure that the current time is in view when it is there for the first time, and never again after that. If it is
 * not allowed that time, something above it matters more.
 */
@Composable
private fun ShowNowOnce(items: List<DayItem>, listState: LazyListState, isAllowed: Boolean) {
    var isDone by rememberSaveable { mutableStateOf(false) }
    val index = items.indexOfFirst { (it as? DayItem.Row)?.row is PlanRow.Now }
    if (isDone || index < 0) return
    LaunchedEffect(listState) {
        val layout = snapshotFlow { listState.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val isInView = layout.visibleItemsInfo.any { it.index == index && it.offset + it.size <= layout.viewportEndOffset }
        // With the entry before it still in view.
        if (!isInView && isAllowed) listState.scrollToItem(maxOf(index - 1, 0))
        isDone = true
    }
}

@Composable
private fun EmptyDay(hasOpen: Boolean, onOpenShortlist: () -> Unit, onImport: () -> Unit) {
    EmptyState(TaktfahrplanIcons.Star, stringResource(if (hasOpen) R.string.plan_empty_day else R.string.plan_empty_past)) {
        if (hasOpen) {
            EmptyStateButton(stringResource(R.string.plan_shortlist), dropUnlessResumed(block = onOpenShortlist), isMain = true)
        }
        EmptyStateButton(stringResource(UiR.string.import_events), dropUnlessResumed(block = onImport))
    }
}

/** A session as in every other list. */
@Composable
internal fun EventRow(
    event: PlannedEvent,
    colorMode: ColorMode,
    timeText: String,
    onClick: () -> Unit,
    onSetPick: (PickState?) -> Unit,
    onTurnDown: () -> Unit,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
    outlinesPick: Boolean = true,
    isDone: Boolean = false,
    lead: @Composable (() -> Unit)? = null,
) {
    val session = event.session
    val share = rememberSessionSharing(colorMode)
    SessionRow(
        state = SessionRowState(
            title = session.title,
            speakers = session.speakerNames(),
            timeText = timeText,
            placeText = placeText(event.room, session.locationText),
            languages = session.languages,
            kind = session.kind,
            track = session.track,
            colorMode = colorMode,
            pick = event.pick,
            recordingPlanned = session.recordingPlanned,
            repeatHint = null,
            cancelled = session.cancelled,
            change = event.change,
            isDone = isDone,
        ),
        onClick = onClick,
        onPick = { onSetPick(PickState.Going) },
        onSetPick = onSetPick,
        modifier = modifier,
        // It is not turned down yet, else it would not be here.
        onSetTurnedDown = { onTurnDown() },
        onShare = { share(session.toShare(event.room)) },
        way = session.wayTo(event.room),
        onGestureKnown = onGestureKnown,
        outlinesPick = outlinesPick,
        lead = lead,
    )
}
