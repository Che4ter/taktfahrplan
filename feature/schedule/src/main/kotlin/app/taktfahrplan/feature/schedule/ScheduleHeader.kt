package app.taktfahrplan.feature.schedule

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.isLowWindow
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.activeCount
import app.taktfahrplan.core.ui.ChoiceChip
import app.taktfahrplan.core.ui.DayTabs
import app.taktfahrplan.core.ui.DayTabsDefaults
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.weekdayTimeText
import app.taktfahrplan.core.ui.widthOf
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import app.taktfahrplan.core.ui.R as UiR

/**
 * Days, views and search, with the search field above them and the chips below. Only the days and the views stay when
 * [collapse] says that the content is scrolled.
 */
@Composable
internal fun ScheduleHeader(
    state: ScheduleUiState.Content,
    selectedDay: CongressDay,
    /** `null` while the search is closed. */
    searchField: TextFieldState?,
    searchTakesFocus: Boolean,
    collapse: TopAppBarState,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenFilter: () -> Unit,
    onSetView: (ScheduleView) -> Unit,
    onRefresh: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onToggleNew: () -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    var topHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    // Its height belongs to the events. The sheet with the filters also says how old the schedule is.
    val isLow = isLowWindow()
    val filters = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            FilterButton(state.filter.activeCount, onOpenFilter, Modifier.padding(start = 8.dp))
            ChipRow(state, onToggleNew, onToggleKind, onToggleTrack, Modifier.weight(1f))
        }
    }
    val updateLimit = { collapse.heightOffsetLimit = -(topHeight + bottomHeight).toFloat() }

    Surface(modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
            Box(
                Modifier.collapsing(collapse).onSizeChanged {
                    topHeight = it.height
                    updateLimit()
                },
            ) {
                if (searchField != null) SearchBar(searchField, searchTakesFocus, resultText(state), onSearch, onCloseSearch)
            }
            DaysAndViews(
                state = state,
                selectedDay = selectedDay,
                onSelectDay = onSelectDay,
                onSetView = onSetView,
                onOpenSearch = onOpenSearch.takeIf { searchField == null },
                filters = filters.takeIf { isLow },
            )
            Column(
                Modifier.collapsing(collapse).onSizeChanged {
                    bottomHeight = it.height
                    updateLimit()
                },
            ) {
                if (isLow) return@Column
                filters(Modifier)
                state.lastUpdate?.takeIf { it.error != null }?.let { LastUpdateLine(it, isRefreshing = state.refreshing, onRefresh) }
            }
        }
    }
}

/** One row, or two in a pane that is narrower than any phone. In a low window the [filters] are in it as well. */
@Composable
private fun DaysAndViews(
    state: ScheduleUiState.Content,
    selectedDay: CongressDay,
    onSelectDay: (CongressDay) -> Unit,
    onSetView: (ScheduleView) -> Unit,
    onOpenSearch: (() -> Unit)?,
    filters: @Composable ((Modifier) -> Unit)?,
) {
    val days = @Composable { modifier: Modifier ->
        DayTabs(
            selected = selectedDay,
            onSelect = onSelectDay,
            modifier = modifier,
            hits = if (state.searching) state.counts.hitsPerDay else null,
            marked = state.plannedDays,
        )
    }
    val view = if (state.calendar == null) ScheduleView.List else ScheduleView.Calendar
    val namedSwitch = widthOf(listOf(stringResource(R.string.view_calendar))) + widthOf(listOf(stringResource(R.string.view_list))) + 120.dp
    val row = Modifier.fillMaxWidth().padding(DayTabsDefaults.SharedRowPadding)
    BoxWithConstraints {
        if (filters != null) {
            Row(row, verticalAlignment = Alignment.CenterVertically) {
                days(Modifier.width(DayTabsDefaults.NarrowestSharedRow - DayTabsDefaults.ButtonsWidth))
                filters(Modifier.weight(1f))
                if (onOpenSearch != null) SearchButton(onOpenSearch)
                ViewSwitch(view, hasNames = false, onSetView)
            }
        } else if (maxWidth >= DayTabsDefaults.NarrowestSharedRow) {
            Row(row, verticalAlignment = Alignment.CenterVertically) {
                days(Modifier.weight(1f))
                if (onOpenSearch != null) SearchButton(onOpenSearch)
                ViewSwitch(view, hasNames = this@BoxWithConstraints.maxWidth >= DayTabsDefaults.NarrowestSharedRow + namedSwitch, onSetView)
            }
        } else {
            Column {
                days(Modifier.padding(DayTabsDefaults.OwnRowPadding))
                Row(row, verticalAlignment = Alignment.CenterVertically) {
                    ViewSwitch(view, hasNames = this@BoxWithConstraints.maxWidth >= namedSwitch + 60.dp, onSetView)
                    Spacer(Modifier.weight(1f))
                    if (onOpenSearch != null) SearchButton(onOpenSearch)
                }
            }
        }
    }
}

@Composable
private fun SearchButton(onClick: () -> Unit) {
    IconButton(onClick, MorphingShapes.iconButton()) {
        Icon(painterResource(TaktfahrplanIcons.Search), stringResource(R.string.search))
    }
}

/** Two connected buttons, of which the one for the shown [view] is filled like the selected day. */
@Composable
private fun ViewSwitch(view: ScheduleView, hasNames: Boolean, onSetView: (ScheduleView) -> Unit) {
    val outer = MaterialTheme.shapes.medium
    val inner = MaterialTheme.shapes.extraSmall
    Row(
        modifier = Modifier.padding(horizontal = 2.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ViewButton(
            name = stringResource(R.string.view_calendar).takeIf { hasNames },
            description = stringResource(R.string.show_calendar),
            icon = TaktfahrplanIcons.CalendarColumns,
            isActive = view == ScheduleView.Calendar,
            shape = outer.copy(topEnd = inner.topEnd, bottomEnd = inner.bottomEnd),
            onClick = { onSetView(ScheduleView.Calendar) },
        )
        ViewButton(
            name = stringResource(R.string.view_list).takeIf { hasNames },
            description = stringResource(R.string.show_list),
            icon = TaktfahrplanIcons.List,
            isActive = view == ScheduleView.List,
            shape = outer.copy(topStart = inner.topStart, bottomStart = inner.bottomStart),
            onClick = { onSetView(ScheduleView.List) },
        )
    }
}

@Composable
private fun ViewButton(
    name: String?,
    description: String,
    @DrawableRes icon: Int,
    isActive: Boolean,
    shape: CornerBasedShape,
    onClick: () -> Unit,
) {
    ToggleButton(
        checked = isActive,
        onCheckedChange = { onClick() },
        modifier = Modifier
            .then(if (name == null) Modifier.size(48.dp) else Modifier.heightIn(min = 48.dp))
            .semantics {
                contentDescription = description
                role = Role.RadioButton
            },
        shapes = ToggleButtonShapes(shape, MorphingShapes.pressed, MorphingShapes.selected),
        colors = with(MaterialTheme.colorScheme) {
            ToggleButtonDefaults.colors(
                containerColor = surfaceContainer,
                contentColor = onSurface,
                checkedContainerColor = primary,
                checkedContentColor = onPrimary,
            )
        },
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null)
        if (name != null) Text(name, Modifier.padding(start = 8.dp).clearAndSetSemantics {}, maxLines = 1)
    }
}

/** Slides the content behind its upper edge. */
private fun Modifier.collapsing(state: TopAppBarState): Modifier = clipToBounds().layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    // While its limit is not yet known, a restored state can be collapsed by more than there is.
    val height = (placeable.height * (1 - state.collapsedFraction).coerceAtLeast(0f)).roundToInt()
    layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
}

/** How many events the search has found, or `null` before there is anything to search for. */
@Composable
private fun resultText(state: ScheduleUiState.Content): String? = when {
    !state.searching -> null
    state.counts.hits == 0 -> stringResource(R.string.nothing_found, state.filter.query.trim())
    else -> pluralStringResource(UiR.plurals.day_hits, state.counts.hits, state.counts.hits)
}

@Composable
private fun SearchBar(
    field: TextFieldState,
    takesFocus: Boolean,
    result: String?,
    onSearch: (String) -> Unit,
    onClose: () -> Unit,
) {
    val hint = stringResource(R.string.search_hint)
    val name = "${stringResource(R.string.search)}, $hint"
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val currentOnSearch by rememberUpdatedState(onSearch)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { currentOnSearch(it) } }
    LaunchedEffect(focus) { if (takesFocus) focus.requestFocus() }

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = TopAppBarDefaults.TopAppBarExpandedHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClose, MorphingShapes.iconButton()) {
            Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.search_close))
        }
        TextField(
            state = field,
            // The placeholder is gone once there is a text, and then only the description says what the field is for.
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name },
            placeholder = { Text(hint, maxLines = 1) },
            trailingIcon = {
                if (field.text.isNotEmpty()) {
                    IconButton({ field.clearText() }, MorphingShapes.iconButton()) {
                        Icon(painterResource(TaktfahrplanIcons.Close), stringResource(R.string.search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The results are there already, below the keyboard.
            onKeyboardAction = { keyboard?.hide() },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        SpokenResult(result ?: hint, Modifier.width(12.dp).height(48.dp))
    }
}

/** Says the [result] to a screen reader once the visitor stops typing. Everybody else sees it in the days and the list. */
@Composable
private fun SpokenResult(result: String, modifier: Modifier = Modifier) {
    var spoken by remember { mutableStateOf(result) }
    LaunchedEffect(result) {
        delay(TYPING_PAUSE_MILLIS)
        spoken = result
    }
    // There from the start, because only a change of what is already there is read out.
    Spacer(
        modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = spoken
        },
    )
}

private const val TYPING_PAUSE_MILLIS = 700L

@Composable
private fun ChipRow(
    state: ScheduleUiState.Content,
    onToggleNew: () -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Always there, because the row stays at its first item and would hide a chip that comes before it.
        item(key = "start") {
            // Also with 0, so that the way back is where the way in was.
            if (state.counts.new > 0 || state.filter.onlyNew) {
                NewChip(state.counts.new, state.filter.onlyNew, onToggleNew, Modifier.padding(start = 6.dp))
            }
        }
        when (state.colorMode) {
            ColorMode.Kind -> items(SessionKind.entries, key = { it.name }) { kind ->
                KindChip(kind, kind in state.filter.kinds, { onToggleKind(kind) }, count = state.counts.kinds[kind] ?: 0)
            }
            ColorMode.Track -> items(Track.entries, key = { it.name }) { track ->
                TrackChip(track, track in state.filter.tracks, { onToggleTrack(track) }, count = state.counts.tracks[track] ?: 0)
            }
        }
    }
}

/** Opens all filters. It stays in front of the chips, which are only some of them. */
@Composable
private fun FilterButton(active: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.filter)
    val description = if (active == 0) name else pluralStringResource(R.plurals.filter_active, active, active)
    val colors = with(MaterialTheme.colorScheme) {
        if (active == 0) ButtonDefaults.buttonColors(surfaceContainer, onSurface) else ButtonDefaults.buttonColors(primary, onPrimary)
    }
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(MorphingShapes.rest, MorphingShapes.pressed),
        modifier = modifier.heightIn(min = FilterChipDefaults.Height).semantics { contentDescription = description },
        colors = colors,
        contentPadding = PaddingValues(start = 8.dp, end = 12.dp),
    ) {
        Icon(painterResource(TaktfahrplanIcons.Filter), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize))
        Text(name, Modifier.padding(start = 8.dp).clearAndSetSemantics {}, maxLines = 1)
        if (active > 0) Text(active.toString(), Modifier.padding(start = 6.dp).clearAndSetSemantics {}, maxLines = 1)
    }
}

/** Leaves only what joined the schedule lately. */
@Composable
private fun NewChip(count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(UiR.string.session_new)
    val description = pluralStringResource(R.plurals.topic_count, count, name, count)
    ChoiceChip(
        label = name,
        selected = selected,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        trailingIcon = { Text(count.toString(), Modifier.clearAndSetSemantics {}) },
    )
}

@Composable
internal fun KindChip(kind: SessionKind, selected: Boolean, onClick: () -> Unit, count: Int? = null) {
    TopicChip(
        name = stringResource(kindName(kind)),
        icon = sessionIcon(kind, track = null, ColorMode.Kind),
        accent = sessionColors(kind, track = null, ColorMode.Kind).accent,
        selected = selected,
        count = count,
        onClick = onClick,
    )
}

@Composable
internal fun TrackChip(track: Track, selected: Boolean, onClick: () -> Unit, count: Int? = null) {
    TopicChip(
        name = stringResource(trackName(track)),
        icon = sessionIcon(SessionKind.MainStage, track, ColorMode.Track),
        accent = sessionColors(SessionKind.MainStage, track, ColorMode.Track).accent,
        selected = selected,
        count = count,
        onClick = onClick,
    )
}

@Composable
private fun TopicChip(
    name: String,
    @DrawableRes icon: Int,
    accent: Color,
    selected: Boolean,
    count: Int?,
    onClick: () -> Unit,
) {
    val description = if (count == null) name else pluralStringResource(R.plurals.topic_count, count, name, count)
    ChoiceChip(
        label = name,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
        icon = icon,
        accent = accent,
        trailingIcon = count?.let { { Text(it.toString(), Modifier.clearAndSetSemantics {}) } },
    )
}

/** With a button, because only the list can be pulled down for a new try. In the calendar that would be in the way. */
@Composable
internal fun LastUpdateLine(update: LastUpdate, isRefreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val time = if (update.isToday) formatTime(update.time) else weekdayTimeText(update.time)
    val text = when (update.error) {
        null -> R.string.schedule_as_of
        SyncError.Offline -> R.string.old_schedule_offline
        else -> R.string.old_schedule_failed
    }
    Row(modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(text, time),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onRefresh, MorphingShapes.button(), enabled = !isRefreshing) {
            Text(stringResource(R.string.refresh))
        }
    }
}
