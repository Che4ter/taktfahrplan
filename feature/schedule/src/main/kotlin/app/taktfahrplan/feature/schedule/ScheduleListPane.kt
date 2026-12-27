package app.taktfahrplan.feature.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.activeCount
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.SessionRowState
import app.taktfahrplan.core.ui.dayOfMonth
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.share.SessionToShare
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.untilText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.weekdayTimeText
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

private enum class ItemType { Earlier, Header, Session, More, Empty }

@Composable
internal fun ScheduleListPane(
    state: ScheduleUiState.Content,
    listState: LazyListState,
    onOpenSession: (SessionId) -> Unit,
    onExpandGroup: (String) -> Unit,
    onToggleEarlier: () -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onResetFilter: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    nudges: Boolean,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nudged = if (nudges) rowToNudge(state, listState) else null
    val share = rememberSessionSharing(state.colorMode)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = ToolbarClearance),
    ) {
        // Changes here have to match itemCount and firstGroupIndex below.
        if (state.earlier != null) {
            item(key = "earlier", contentType = ItemType.Earlier) { EarlierButton(state.earlier, onToggleEarlier) }
        }
        state.listGroups.forEach { group ->
            group(group, state, onOpenSession, onExpandGroup, onSetPick, onSetTurnedDown, share, nudged, onGestureKnown)
        }
        if (state.counts.hits == 0) {
            item(key = "empty", contentType = ItemType.Empty) {
                EmptyResult(state, onResetFilter, onSelectDay, Modifier.fillParentMaxSize())
            }
        }
    }
}

private fun LazyListScope.group(
    group: SessionGroup,
    state: ScheduleUiState.Content,
    onOpenSession: (SessionId) -> Unit,
    onExpandGroup: (String) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onShare: (SessionToShare) -> Unit,
    nudged: SessionId?,
    onGestureKnown: () -> Unit,
) {
    stickyHeader(key = "header ${group.id}", contentType = ItemType.Header) {
        GroupHeader(group, showDay = state.searching)
    }
    items(group.rows, key = { it.id.value }, contentType = { ItemType.Session }) { row ->
        SessionRow(
            state = rowState(row, state.colorMode, isRunning = group.start == null),
            onClick = { onOpenSession(row.id) },
            onPick = { onSetPick(row.id, PickState.Going) },
            modifier = Modifier.animatedIn(this).padding(bottom = 3.dp),
            onSetPick = { onSetPick(row.id, it) },
            onSetTurnedDown = { onSetTurnedDown(row.id, it) },
            onShare = { onShare(row.toShare()) },
            nudge = row.id == nudged,
            onGestureKnown = onGestureKnown,
        )
    }
    if (group.hiddenCount > 0) {
        item(key = "more ${group.id}", contentType = ItemType.More) {
            MoreButton(group, onClick = { onExpandGroup(group.id) }, modifier = Modifier.animatedIn(this))
        }
    }
}

/** The first row in view that a swipe can plan. It stays the same until it is out of view. */
@Composable
private fun rowToNudge(state: ScheduleUiState.Content, listState: LazyListState): SessionId? {
    val currentGroups by rememberUpdatedState(state.listGroups)
    var nudged by remember(listState) { mutableStateOf<SessionId?>(null) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }.collect { items ->
            if (items.any { it.key == nudged?.value }) return@collect
            // The header lies on top of the rows.
            val top = items.firstOrNull { it.contentType == ItemType.Header }?.let { it.offset + it.size } ?: 0
            val keys = items.filter { it.contentType == ItemType.Session && it.offset >= top }.map { it.key }
            val swipeable = currentGroups.asSequence().flatMap { it.rows }.filter { !it.cancelled }.associateBy { it.id.value }
            nudged = keys.firstNotNullOfOrNull { swipeable[it] }?.id
        }
    }
    return nudged
}

private val SessionGroup.itemCount: Int
    get() = 1 + rows.size + if (hiddenCount > 0) 1 else 0

private val ScheduleUiState.Content.firstGroupIndex: Int
    get() = if (earlier == null) 0 else 1

private fun ScheduleUiState.Content.indexOf(groupIndex: Int): Int =
    firstGroupIndex + listGroups.take(groupIndex).sumOf { it.itemCount }

/** Where in the list the current time is, or `null` if it is not in it. */
internal fun ScheduleUiState.Content.indexOfNow(): Int? =
    listGroups.indexOfFirst { it.id == nowGroupId }.takeIf { it >= 0 }?.let(::indexOf)

/** Where in the results [day] starts, or the next day that has any. */
internal fun ScheduleUiState.Content.indexOfDay(day: CongressDay): Int =
    listGroups.indexOfFirst { it.day >= day }.takeIf { it >= 0 }?.let(::indexOf) ?: 0

/** Where the first group is that starts at [time] or later, or the last one. */
internal fun ScheduleUiState.Content.indexAt(time: Instant): Int {
    val group = listGroups.indexOfFirst { it.start != null && it.start >= time }
    return indexOf(if (group >= 0) group else listGroups.lastIndex.coerceAtLeast(0))
}

internal fun ScheduleUiState.Content.groupAt(itemIndex: Int): SessionGroup? {
    var end = firstGroupIndex
    return listGroups.firstOrNull { group ->
        end += group.itemCount
        itemIndex < end
    }
}

@Composable
private fun Modifier.animatedIn(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
}

@Composable
internal fun rowState(row: ScheduleRow, colorMode: ColorMode, isRunning: Boolean) = SessionRowState(
    title = row.title,
    speakers = row.speakers,
    timeText = if (isRunning) timeRangeText(row.start, row.end) else untilText(row.end),
    placeText = placeText(row.room, row.locationText),
    languages = row.languages,
    kind = row.kind,
    track = row.track,
    colorMode = colorMode,
    pick = row.pick,
    recordingPlanned = row.recordingPlanned,
    repeatHint = row.nextRepeat?.let { stringResource(R.string.repeats_at, weekdayTimeText(it)) },
    cancelled = row.cancelled,
    isNew = row.isNew,
    turnedDown = row.turnedDown,
    change = row.change,
)

@Composable
private fun GroupHeader(group: SessionGroup, showDay: Boolean) {
    val countDescription = pluralStringResource(R.plurals.group_count, group.count, group.count)
    // Sticks to the top, so the rows below must not show through.
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 6.dp)
                .semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showDay && group.start != null) {
                Text(
                    // Not the congress day, which goes on until the next morning.
                    text = weekdayText(group.start) + " " + dayOfMonth(group.start),
                    modifier = Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text(
                text = group.start?.let(::formatTime) ?: stringResource(R.string.running_now),
                modifier = Modifier.alignByBaseline(),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = group.count.toString(),
                modifier = Modifier.alignByBaseline().semantics { contentDescription = countDescription },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun EarlierButton(earlier: Earlier, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        FilledTonalButton(onClick, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
            Text(
                text = if (earlier.shown) {
                    stringResource(R.string.earlier_hide)
                } else {
                    pluralStringResource(R.plurals.earlier_show, earlier.count, earlier.count)
                },
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MoreButton(group: SessionGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
        Icon(painterResource(TaktfahrplanIcons.ExpandMore), contentDescription = null)
        Text(
            text = if (group.start == null) {
                pluralStringResource(R.plurals.more_running, group.hiddenCount, group.hiddenCount)
            } else {
                pluralStringResource(R.plurals.more_at, group.hiddenCount, group.hiddenCount, formatTime(group.start))
            },
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
internal fun EmptyResult(
    state: ScheduleUiState.Content,
    onResetFilter: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val filtered = state.filter.activeCount > 0
    val otherDays = CongressDay.entries.filter { it != state.day && (state.counts.hitsPerDay[it] ?: 0) > 0 }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(24.dp).padding(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when {
                state.searching -> stringResource(R.string.nothing_found, state.filter.query.trim())
                filtered -> stringResource(R.string.nothing_filtered)
                else -> stringResource(R.string.nothing_planned)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (filtered && otherDays.isNotEmpty()) {
            Text(
                text = stringResource(R.string.something_on_days),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                otherDays.forEach { day ->
                    val count = state.counts.hitsPerDay.getValue(day)
                    val hits = pluralStringResource(UiR.plurals.day_hits, count, count)
                    FilledTonalButton({ onSelectDay(day) }, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                        Text(stringResource(UiR.string.day_with_hits, "${weekdayText(day.start)} ${dayOfMonth(day.start)}", hits))
                    }
                }
            }
        }
        if (filtered) {
            FilledTonalButton(onResetFilter, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.reset_filters))
            }
        }
    }
}
