package app.taktfahrplan.feature.schedule

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.activeCount
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.weekdayText
import kotlin.math.roundToInt

/** Title or search, days and filter chips. Only the days stay when [collapse] says that the list is scrolled. */
@Composable
internal fun ScheduleHeader(
    state: ScheduleUiState.Content,
    selectedDay: CongressDay,
    searchOpen: Boolean,
    collapse: TopAppBarState,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSetView: (ScheduleView) -> Unit,
    onRefresh: () -> Unit,
    onSelectDay: (CongressDay) -> Unit,
    onOpenFilter: () -> Unit,
    onShowNow: () -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
    onSetColorMode: (ColorMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var topHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    val updateLimit = { collapse.heightOffsetLimit = -(topHeight + bottomHeight).toFloat() }

    Surface(modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
            Column(
                Modifier.collapsing(collapse).onSizeChanged {
                    topHeight = it.height
                    updateLimit()
                },
            ) {
                if (searchOpen) {
                    SearchBar(state.filter.query, onSearch, onCloseSearch)
                } else {
                    TaktfahrplanTopAppBar(
                        title = stringResource(R.string.schedule),
                        actions = {
                            ViewButton(showsCalendar = state.calendar != null, onSetView)
                            IconButton(onOpenSearch, shape = MaterialTheme.shapes.medium) {
                                Icon(painterResource(TaktfahrplanIcons.Search), stringResource(R.string.search))
                            }
                            SettingsButton(onOpenSettings)
                        },
                    )
                }
            }
            DayTabs(state, selectedDay, onSelectDay)
            Column(
                Modifier.collapsing(collapse).onSizeChanged {
                    bottomHeight = it.height
                    updateLimit()
                },
            ) {
                ChipRow(state, onOpenFilter, onShowNow, onRefresh, onToggleKind, onToggleTrack, onSetColorMode)
                state.sync?.let { OldScheduleLine(it) }
            }
        }
    }
}

@Composable
private fun ViewButton(showsCalendar: Boolean, onSetView: (ScheduleView) -> Unit) {
    IconButton({ onSetView(if (showsCalendar) ScheduleView.List else ScheduleView.Calendar) }, shape = MaterialTheme.shapes.medium) {
        Icon(
            painter = painterResource(if (showsCalendar) TaktfahrplanIcons.List else TaktfahrplanIcons.CalendarColumns),
            contentDescription = stringResource(if (showsCalendar) R.string.show_list else R.string.show_calendar),
        )
    }
}

/** Slides the content behind its upper edge. */
private fun Modifier.collapsing(state: TopAppBarState): Modifier = clipToBounds().layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    // While its limit is not yet known, a restored state can be collapsed by more than there is.
    val height = (placeable.height * (1 - state.collapsedFraction).coerceAtLeast(0f)).roundToInt()
    layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
}

@Composable
private fun SearchBar(query: String, onSearch: (String) -> Unit, onClose: () -> Unit) {
    val field = rememberTextFieldState(query)
    val focus = remember { FocusRequester() }
    val currentOnSearch by rememberUpdatedState(onSearch)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { currentOnSearch(it) } }
    LaunchedEffect(focus) { focus.requestFocus() }

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = TopAppBarDefaults.TopAppBarExpandedHeight).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClose, shape = MaterialTheme.shapes.medium) {
            Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.search_close))
        }
        TextField(
            state = field,
            modifier = Modifier.weight(1f).focusRequester(focus),
            placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
            trailingIcon = {
                if (field.text.isNotEmpty()) {
                    IconButton({ field.clearText() }, shape = MaterialTheme.shapes.medium) {
                        Icon(painterResource(TaktfahrplanIcons.Close), stringResource(R.string.search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun DayTabs(state: ScheduleUiState.Content, selectedDay: CongressDay, onSelectDay: (CongressDay) -> Unit) {
    SecondaryTabRow(
        selectedTabIndex = selectedDay.ordinal,
        modifier = Modifier.padding(horizontal = 10.dp),
        containerColor = Color.Transparent,
        indicator = {},
        divider = {},
    ) {
        CongressDay.entries.forEach { day ->
            DayTab(
                day = day,
                hits = if (state.searching) state.counts.hitsPerDay[day] ?: 0 else null,
                selected = day == selectedDay,
                onClick = { onSelectDay(day) },
            )
        }
    }
}

/** The selected day is a filled tile, as rows and chips are. */
@Composable
private fun DayTab(day: CongressDay, hits: Int?, selected: Boolean, onClick: () -> Unit) {
    val date = dayText(day.start)
    val hitsText = hits?.let { pluralStringResource(R.plurals.day_hits, it, it) }
    val description = if (hitsText == null) date else stringResource(R.string.day_with_hits, date, hitsText)
    Tab(
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .padding(2.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
            .semantics { contentDescription = description },
        selectedContentColor = MaterialTheme.colorScheme.onPrimary,
        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.heightIn(min = 48.dp).padding(4.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val weekday = weekdayText(day.start)
            if (hitsText == null) {
                Text(weekday, style = MaterialTheme.typography.labelSmall)
                Text(day.start.dayOfMonth(), style = MaterialTheme.typography.titleMedium)
            } else {
                ShrinkingText("$weekday ${day.start.dayOfMonth()}")
                ShrinkingText(hitsText)
            }
        }
    }
}

/** A quarter of a narrow pane is little room for large text. */
@Composable
private fun ShrinkingText(text: String) {
    val style = MaterialTheme.typography.labelSmall
    Text(text, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize))
}

@Composable
private fun ChipRow(
    state: ScheduleUiState.Content,
    onOpenFilter: () -> Unit,
    onShowNow: () -> Unit,
    onRefresh: () -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onToggleTrack: (Track) -> Unit,
    onSetColorMode: (ColorMode) -> Unit,
) {
    // The list is pulled down for this. In the calendar that would be in the way of scrolling.
    val refresh = @Composable {
        AssistChip(
            onClick = onRefresh,
            label = { Text(stringResource(R.string.refresh)) },
            enabled = !state.refreshing,
            leadingIcon = { ChipIcon(TaktfahrplanIcons.Refresh) },
            colors = AssistChipDefaults.assistChipColors(MaterialTheme.colorScheme.surfaceContainer),
            border = null,
        )
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "filter") { FilterButton(state.filter.activeCount, onOpenFilter) }
        if (state.today != null) {
            item(key = "now") {
                val description = stringResource(R.string.now_description)
                AssistChip(
                    onClick = onShowNow,
                    label = { Text(stringResource(R.string.now)) },
                    modifier = Modifier.semantics { contentDescription = description },
                    leadingIcon = { ChipIcon(TaktfahrplanIcons.Schedule) },
                    colors = AssistChipDefaults.assistChipColors(MaterialTheme.colorScheme.surfaceContainer),
                    border = null,
                )
            }
        }
        if (state.calendar != null && state.sync != null) item(key = "refresh") { refresh() }
        item(key = "colors") { ColorModeButton(state.colorMode, onSetColorMode) }
        when (state.colorMode) {
            ColorMode.Kind -> items(SessionKind.entries, key = { it.name }) { kind ->
                KindChip(kind, kind in state.filter.kinds, { onToggleKind(kind) }, count = state.counts.kinds[kind] ?: 0)
            }
            ColorMode.Track -> items(Track.entries, key = { it.name }) { track ->
                TrackChip(track, track in state.filter.tracks, { onToggleTrack(track) }, count = state.counts.tracks[track] ?: 0)
            }
        }
        if (state.calendar != null && state.sync == null) item(key = "refresh") { refresh() }
    }
}

@Composable
private fun FilterButton(activeCount: Int, onClick: () -> Unit) {
    val active = activeCount > 0
    val description =
        if (active) pluralStringResource(R.plurals.filter_active, activeCount, activeCount) else stringResource(R.string.filter)
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(R.string.filter), Modifier.clearAndSetSemantics {}) },
        modifier = Modifier.semantics { contentDescription = description },
        leadingIcon = { ChipIcon(TaktfahrplanIcons.Filter) },
        trailingIcon = if (active) {
            { Text(activeCount.toString(), Modifier.clearAndSetSemantics {}) }
        } else {
            null
        },
        colors = if (active) {
            with(MaterialTheme.colorScheme) { AssistChipDefaults.assistChipColors(primary, onPrimary, onPrimary, onPrimary) }
        } else {
            AssistChipDefaults.assistChipColors(MaterialTheme.colorScheme.surfaceContainer)
        },
        border = null,
    )
}

@Composable
private fun ColorModeButton(mode: ColorMode, onChange: (ColorMode) -> Unit) {
    val description = stringResource(R.string.color_by)
    val current = stringResource(if (mode == ColorMode.Kind) R.string.color_by_kind else R.string.color_by_track)
    AssistChip(
        onClick = { onChange(if (mode == ColorMode.Kind) ColorMode.Track else ColorMode.Kind) },
        label = { Text(current, Modifier.clearAndSetSemantics {}) },
        modifier = Modifier.semantics {
            contentDescription = description
            stateDescription = current
        },
        leadingIcon = { ChipIcon(TaktfahrplanIcons.Palette) },
        colors = AssistChipDefaults.assistChipColors(MaterialTheme.colorScheme.surfaceContainer),
        border = null,
    )
}

@Composable
internal fun KindChip(kind: SessionKind, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    TopicChip(
        name = stringResource(kindName(kind)),
        icon = sessionIcon(kind, track = null, ColorMode.Kind),
        accent = sessionColors(kind, track = null, ColorMode.Kind).accent,
        selected = selected,
        count = count,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
internal fun TrackChip(track: Track, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    TopicChip(
        name = stringResource(trackName(track)),
        icon = sessionIcon(SessionKind.MainStage, track, ColorMode.Track),
        accent = sessionColors(SessionKind.MainStage, track, ColorMode.Track).accent,
        selected = selected,
        count = count,
        onClick = onClick,
        modifier = modifier,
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
    modifier: Modifier = Modifier,
) {
    val description = if (count == null) name else pluralStringResource(R.plurals.topic_count, count, name, count)
    ChoiceChip(
        label = name,
        selected = selected,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        leadingIcon = { ChipIcon(icon, tint = if (selected) MaterialTheme.colorScheme.onPrimary else accent) },
        trailingIcon = count?.let { { Text(it.toString(), Modifier.clearAndSetSemantics {}) } },
    )
}

/** A chip that is on or off. */
@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        colors = with(MaterialTheme.colorScheme) {
            FilterChipDefaults.filterChipColors(
                containerColor = surfaceContainer,
                labelColor = onSurface,
                iconColor = onSurfaceVariant,
                selectedContainerColor = primary,
                selectedLabelColor = onPrimary,
                selectedLeadingIconColor = onPrimary,
                selectedTrailingIconColor = onPrimary,
            )
        },
        border = null,
    )
}

@Composable
private fun ChipIcon(@DrawableRes icon: Int, tint: Color = LocalContentColor.current) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize), tint)
}

@Composable
private fun OldScheduleLine(schedule: OldSchedule) {
    val time = if (schedule.isToday) formatTime(schedule.lastSuccess) else weekdayTimeText(schedule.lastSuccess)
    val text = if (schedule.error == SyncError.Offline) R.string.old_schedule_offline else R.string.old_schedule_failed
    Text(
        text = stringResource(text, time),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}
