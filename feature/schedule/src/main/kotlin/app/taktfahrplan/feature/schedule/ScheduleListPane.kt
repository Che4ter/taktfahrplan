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
import androidx.compose.foundation.lazy.LazyListState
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
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.untilText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.weekdayTimeText
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

internal enum class ItemType { Earlier, Header, Session, More, Empty }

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
        state.listItems.forEach { entry ->
            when (entry) {
                is ListItem.EarlierButton -> item(entry.key, entry.type) { EarlierButton(entry.earlier, onToggleEarlier) }
                is ListItem.Header -> stickyHeader(entry.key, entry.type) { GroupHeader(entry.group, showDay = state.searching) }
                is ListItem.Row -> item(entry.key, entry.type) {
                    val row = entry.row
                    SessionRow(
                        state = rowState(row, state.colorMode, isRunning = entry.group.start == null),
                        onClick = { onOpenSession(row.id) },
                        onPick = { onSetPick(row.id, PickState.Going) },
                        modifier = Modifier.animatedIn(this).padding(bottom = 3.dp),
                        onSetPick = { onSetPick(row.id, it) },
                        onSetTurnedDown = { onSetTurnedDown(row.id, it) },
                        onShare = { share(row.toShare()) },
                        nudge = row.id == nudged,
                        onGestureKnown = onGestureKnown,
                    )
                }
                is ListItem.More -> item(entry.key, entry.type) {
                    MoreButton(entry.group, onClick = { onExpandGroup(entry.group.id) }, modifier = Modifier.animatedIn(this))
                }
                ListItem.Empty -> item(entry.key, entry.type) {
                    EmptyResult(state, onResetFilter, onSelectDay, Modifier.fillParentMaxSize())
                }
            }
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

/** What stands in the list. Whoever scrolls looks for the goal in [ScheduleUiState.Content.listItems]. */
internal sealed class ListItem(val key: String, val type: ItemType) {
    /** `null` for what stands above or instead of the groups. */
    open val group: SessionGroup? = null

    class EarlierButton(val earlier: Earlier) : ListItem("earlier", ItemType.Earlier)

    class Header(override val group: SessionGroup) : ListItem(headerKey(group.id), ItemType.Header)

    class Row(override val group: SessionGroup, val row: ScheduleRow) : ListItem(row.id.value, ItemType.Session)

    class More(override val group: SessionGroup) : ListItem("more ${group.id}", ItemType.More)

    data object Empty : ListItem("empty", ItemType.Empty)
}

private fun headerKey(groupId: String?) = "header $groupId"

internal fun listItemsOf(content: ScheduleUiState.Content): List<ListItem> = buildList {
    content.earlier?.let { add(ListItem.EarlierButton(it)) }
    content.listGroups.forEach { group ->
        add(ListItem.Header(group))
        group.rows.mapTo(this) { ListItem.Row(group, it) }
        if (group.hiddenCount > 0) add(ListItem.More(group))
    }
    if (content.counts.hits == 0) add(ListItem.Empty)
}

private fun ScheduleUiState.Content.indexOfGroup(id: String?): Int? =
    listItems.indexOfFirst { it.key == headerKey(id) }.takeIf { it >= 0 }

/** Where in the list the current time is, or `null` if it is not in it. */
internal fun ScheduleUiState.Content.indexOfNow(): Int? = indexOfGroup(nowGroupId)

/** Where the list starts to show the current time first. What is over stays out of view, or behind its button at the top. */
internal fun ScheduleUiState.Content.indexToStartAtNow(): Int = indexOfNow()?.takeIf { earlier?.shown == true } ?: 0

/** Where in the results [day] starts, or the next day that has any. */
internal fun ScheduleUiState.Content.indexOfDay(day: CongressDay): Int =
    indexOfGroup(listGroups.firstOrNull { it.day >= day }?.id) ?: 0

/** Where the first group is that starts at [time] or later, or the last one. */
internal fun ScheduleUiState.Content.indexAt(time: Instant): Int {
    val group = listGroups.firstOrNull { it.start != null && it.start >= time } ?: listGroups.lastOrNull()
    return indexOfGroup(group?.id) ?: 0
}

/** The group at [itemIndex], or the first one if that is above all groups. */
internal fun ScheduleUiState.Content.groupAt(itemIndex: Int): SessionGroup? =
    (itemIndex..listItems.lastIndex).firstNotNullOfOrNull { listItems[it].group }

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
