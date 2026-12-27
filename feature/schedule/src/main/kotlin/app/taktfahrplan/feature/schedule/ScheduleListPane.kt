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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.untilText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.weekdayTimeText

private enum class ItemType { Top, Header, Session, More, Empty }

@Composable
internal fun ScheduleListPane(
    state: ScheduleUiState.Content,
    listState: LazyListState,
    onOpenSession: (SessionId) -> Unit,
    onExpandGroup: (String) -> Unit,
    onToggleEarlier: () -> Unit,
    onTogglePick: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onResetFilter: () -> Unit,
    onSetOnlyNew: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = ToolbarClearance),
    ) {
        // Changes here have to match itemCount and firstGroupIndex below.
        if (state.hasTopRow) {
            item(key = "top", contentType = ItemType.Top) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.counts.new > 0) NewChip(state, onSetOnlyNew)
                    if (state.earlier != null) EarlierButton(state.earlier, onToggleEarlier)
                }
            }
        }
        state.listGroups.forEach { group ->
            group(group, state, onOpenSession, onExpandGroup, onTogglePick, onSetPick)
        }
        if (state.counts.hits == 0) {
            item(key = "empty", contentType = ItemType.Empty) {
                EmptyResult(state, onResetFilter, Modifier.fillParentMaxSize())
            }
        }
    }
}

private fun LazyListScope.group(
    group: SessionGroup,
    state: ScheduleUiState.Content,
    onOpenSession: (SessionId) -> Unit,
    onExpandGroup: (String) -> Unit,
    onTogglePick: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
) {
    stickyHeader(key = "header ${group.id}", contentType = ItemType.Header) {
        GroupHeader(group, showDay = state.searching)
    }
    items(group.rows, key = { it.id.value }, contentType = { ItemType.Session }) { row ->
        SessionRow(
            state = rowState(row, state.colorMode, isRunning = group.start == null),
            onClick = { onOpenSession(row.id) },
            onPick = { onTogglePick(row.id) },
            modifier = Modifier.animatedIn(this).padding(bottom = 3.dp),
            onSetPick = { onSetPick(row.id, it) },
        )
    }
    if (group.hiddenCount > 0) {
        item(key = "more ${group.id}", contentType = ItemType.More) {
            MoreButton(group, onClick = { onExpandGroup(group.id) }, modifier = Modifier.animatedIn(this))
        }
    }
}

private val SessionGroup.itemCount: Int
    get() = 1 + rows.size + if (hiddenCount > 0) 1 else 0

private val ScheduleUiState.Content.firstGroupIndex: Int
    get() = if (hasTopRow) 1 else 0

private val ScheduleUiState.Content.hasTopRow: Boolean
    get() = earlier != null || counts.new > 0

private fun ScheduleUiState.Content.indexOf(groupIndex: Int): Int =
    firstGroupIndex + listGroups.take(groupIndex).sumOf { it.itemCount }

/** Where in the list the current time is, or `null` if it is not in it. */
internal fun ScheduleUiState.Content.indexOfNow(): Int? =
    listGroups.indexOfFirst { it.id == nowGroupId }.takeIf { it >= 0 }?.let(::indexOf)

/** Where in the results [day] starts, or the next day that has any. */
internal fun ScheduleUiState.Content.indexOfDay(day: CongressDay): Int =
    listGroups.indexOfFirst { it.day >= day }.takeIf { it >= 0 }?.let(::indexOf) ?: 0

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
    notRecorded = row.notRecorded,
    repeatHint = row.nextRepeat?.let { stringResource(R.string.repeats_at, weekdayTimeText(it)) },
    cancelled = row.cancelled,
    isNew = row.isNew,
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

/** How many sessions are new. It leaves only those, or shows the others again. */
@Composable
internal fun NewChip(state: ScheduleUiState.Content, onSetOnlyNew: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    ChoiceChip(
        label = pluralStringResource(R.plurals.new_sessions, state.counts.new, state.counts.new),
        selected = state.filter.onlyNew,
        onClick = { onSetOnlyNew(!state.filter.onlyNew) },
        modifier = modifier,
    )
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
internal fun EmptyResult(state: ScheduleUiState.Content, onResetFilter: () -> Unit, modifier: Modifier = Modifier) {
    val filtered = state.filter.activeCount > 0
    Column(
        modifier = modifier.padding(24.dp),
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
        if (filtered) {
            FilledTonalButton(onResetFilter, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.reset_filters))
            }
        }
    }
}
