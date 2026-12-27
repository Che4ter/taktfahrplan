package app.taktfahrplan.feature.schedule

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberRangeSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.ContentSheet
import app.taktfahrplan.core.ui.SheetTitle
import app.taktfahrplan.core.ui.ChoiceChip
import app.taktfahrplan.core.ui.buildingText
import app.taktfahrplan.core.ui.hallName
import app.taktfahrplan.core.ui.rememberClosableSheet
import java.util.Locale
import kotlin.math.roundToInt
import app.taktfahrplan.core.ui.R as UiR

/** All filters. Every change applies at once, so the button can tell how much is left. */
@Composable
internal fun FilterSheet(
    state: ScheduleUiState.Content,
    onSetFilter: (filter: ScheduleFilter, followsNow: Boolean) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberClosableSheet()
    ContentSheet(sheet, onDismiss) {
        FilterSheetContent(state, onSetFilter, onRefresh, onShow = { sheet.close(onDismiss) })
    }
}

@Composable
internal fun FilterSheetContent(
    state: ScheduleUiState.Content,
    onSetFilter: (filter: ScheduleFilter, followsNow: Boolean) -> Unit,
    onRefresh: () -> Unit,
    onShow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Nothing else changes the filter while the sheet is open, and the list follows a moment later.
    var filter by remember { mutableStateOf(state.filter) }
    var followsNow by remember { mutableStateOf(state.followsNow) }
    val change = { new: ScheduleFilter ->
        filter = new
        onSetFilter(new, followsNow)
    }

    Column(modifier) {
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            SheetTitle(stringResource(R.string.filter))
            StartWindowFilter(
                window = if (followsNow) state.nextTwoHours ?: StartWindow.Any else filter.startWindow,
                nextTwoHours = state.nextTwoHours,
                followsNow = followsNow,
                onChange = { window, isNextTwoHours ->
                    followsNow = isNextTwoHours
                    change(filter.with(window))
                },
            )
            SwitchRow(
                title = stringResource(R.string.fits_plan),
                hint = stringResource(R.string.fits_plan_hint),
                checked = filter.onlyFittingPlan,
                onChange = { change(filter.copy(onlyFittingPlan = it)) },
            )
            SwitchRow(
                title = stringResource(R.string.not_recorded),
                hint = stringResource(R.string.not_recorded_hint),
                checked = filter.onlyWithoutRecording,
                onChange = { change(filter.copy(onlyWithoutRecording = it)) },
            )
            if (state.counts.anySigned || filter.onlySigned) {
                SwitchRow(
                    title = stringResource(R.string.only_signed),
                    hint = stringResource(R.string.only_signed_hint),
                    checked = filter.onlySigned,
                    onChange = { change(filter.copy(onlySigned = it)) },
                )
            }
            if (state.counts.new > 0 || filter.onlyNew) {
                SwitchRow(
                    title = stringResource(R.string.only_new, state.counts.new),
                    hint = null,
                    checked = filter.onlyNew,
                    onChange = { change(filter.copy(onlyNew = it)) },
                )
            }
            if (state.counts.dismissed > 0 || filter.showDismissed) {
                SwitchRow(
                    title = stringResource(R.string.show_dismissed, state.counts.dismissed),
                    hint = null,
                    checked = filter.showDismissed,
                    onChange = { change(filter.copy(showDismissed = it)) },
                )
            }
            Section(R.string.kind) {
                SessionKind.entries.forEach { kind ->
                    KindChip(kind, kind in filter.kinds, { change(filter.copy(kinds = filter.kinds.toggled(kind))) })
                }
            }
            Section(R.string.track) {
                Track.entries.forEach { track ->
                    TrackChip(track, track in filter.tracks, { change(filter.copy(tracks = filter.tracks.toggled(track))) })
                }
            }
            Section(R.string.language) {
                languages.forEach { (code, name) ->
                    ChoiceChip(
                        label = stringResource(name),
                        selected = code in filter.languages,
                        onClick = { change(filter.copy(languages = filter.languages.toggled(code))) },
                    )
                }
            }
            Section(R.string.stage) {
                state.stages.forEach { stage ->
                    StageChip(
                        stage = stage,
                        selected = stage.name in filter.stages,
                        onClick = { change(filter.copy(stages = filter.stages.toggled(stage.name))) },
                    )
                }
            }
            if (state.otherRooms.isNotEmpty()) {
                OtherRooms(state.otherRooms, filter.otherRooms) { change(filter.copy(otherRooms = it)) }
            }
            Section(R.string.hall) {
                state.halls.forEach { hall ->
                    ChoiceChip(
                        label = hallName(hall)?.let { stringResource(it) } ?: hall.name,
                        selected = hall in filter.halls,
                        onClick = { change(filter.copy(halls = filter.halls.toggled(hall))) },
                    )
                }
            }
            state.lastUpdate?.let { LastUpdateLine(it, isRefreshing = state.refreshing, onRefresh, Modifier.padding(top = 16.dp)) }
        }
        // Two rows if the texts do not fit side by side. The intrinsic width tells the row what they need.
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilledTonalButton(
                onClick = {
                    followsNow = false
                    change(ScheduleFilter(query = filter.query))
                },
                modifier = Modifier.weight(1f).width(IntrinsicSize.Max).heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.reset), textAlign = TextAlign.Center) }
            val spoken = pluralStringResource(R.plurals.show_hits_spoken, state.counts.hits, state.counts.hits)
            Button(
                onClick = onShow,
                modifier = Modifier.weight(1f).width(IntrinsicSize.Max).heightIn(min = 52.dp).semantics {
                    contentDescription = spoken
                    // Every choice above changes it.
                    liveRegion = LiveRegionMode.Polite
                },
                shape = MaterialTheme.shapes.medium,
            ) { Text(pluralStringResource(R.plurals.show_hits, state.counts.hits, state.counts.hits), textAlign = TextAlign.Center) }
        }
    }
}

/** More would push everything below them out of sight. */
private const val ROOMS_AT_FIRST = 6

@Composable
private fun OtherRooms(rooms: List<Room>, chosen: Set<String>, onChange: (Set<String>) -> Unit) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    // What is chosen has to stay in sight to be taken back.
    val shown = if (showsAll) rooms else rooms.filterIndexed { index, room -> index < ROOMS_AT_FIRST || room.name in chosen }
    Section(UiR.string.other_rooms) {
        shown.forEach { room -> StageChip(room, room.name in chosen, onClick = { onChange(chosen.toggled(room.name)) }) }
        if (shown.size < rooms.size) {
            TextButton(onClick = { showsAll = true }) { Text(stringResource(R.string.all_rooms, rooms.size)) }
        }
    }
}

@Composable
private fun StageChip(stage: Room, selected: Boolean, onClick: () -> Unit) {
    val building = buildingText(stage)
    ChoiceChip(
        label = stage.name,
        selected = selected,
        onClick = onClick,
        trailingIcon = building?.let { { Text(it, fontWeight = FontWeight.Normal, style = MaterialTheme.typography.labelMedium) } },
    )
}

/** The languages nearly all sessions are held in, by their code in the schedule. */
private val languages = listOf("de" to R.string.language_de, "en" to R.string.language_en)

@Composable
private fun StartWindowFilter(
    window: StartWindow,
    nextTwoHours: StartWindow?,
    followsNow: Boolean,
    onChange: (window: StartWindow, isNextTwoHours: Boolean) -> Unit,
) {
    val hours = window.toHours()
    Text(
        text = if (window == StartWindow.Any) {
            stringResource(R.string.starts_any_time)
        } else {
            stringResource(R.string.starts_between, timeText(hours.start), timeText(hours.endInclusive))
        },
        modifier = Modifier.padding(top = 16.dp),
        style = MaterialTheme.typography.titleSmall,
    )
    StartWindowSlider(hours, onChange = { onChange(startWindowOf(it), false) })
    Chips {
        if (nextTwoHours != null) {
            ChoiceChip(
                label = stringResource(R.string.next_two_hours),
                selected = followsNow,
                onClick = { onChange(if (followsNow) StartWindow.Any else nextTwoHours, !followsNow) },
            )
        }
        listOf(
            R.string.afternoon to StartWindow.Afternoon,
            R.string.evening to StartWindow.Evening,
            R.string.night to StartWindow.Night,
        ).forEach { (name, preset) ->
            val selected = window == preset
            ChoiceChip(stringResource(name), selected, onClick = { onChange(if (selected) StartWindow.Any else preset, false) })
        }
    }
}

@Composable
private fun StartWindowSlider(
    hours: ClosedFloatingPointRange<Float>,
    onChange: (ClosedFloatingPointRange<Float>) -> Unit,
) {
    val slider = rememberRangeSliderState(
        startValue = hours.start,
        endValue = hours.endInclusive,
        steps = stepsIn(DayHours),
        trackRange = DayHours,
    )
    // For the presets, which can lie between two steps.
    LaunchedEffect(hours) { slider.show(hours) }
    val set = { range: ClosedFloatingPointRange<Float> ->
        val snapped = range.snapped()
        // An empty window would mean no window at all.
        if (snapped.endInclusive > snapped.start && snapped != hours.snapped()) {
            slider.show(snapped)
            onChange(snapped)
        }
    }
    Box {
        RangeSlider(
            state = slider,
            onValueChange = set,
            // Its handles would tell screen readers the time as a number such as 25.5.
            modifier = Modifier.clearAndSetSemantics {},
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        )
        HandleSemantics(
            name = stringResource(R.string.earliest_start),
            hours = hours.start,
            range = DayHours.start..hours.endInclusive - HOURS_PER_STEP,
            onChange = { set(it..hours.endInclusive) },
        )
        HandleSemantics(
            name = stringResource(R.string.latest_start),
            hours = hours.endInclusive,
            range = (hours.start + HOURS_PER_STEP).coerceIn(DayHours)..DayHours.endInclusive,
            onChange = { set(hours.start..it) },
        )
    }
    HourLabels()
}

/** What a screen reader finds at the place of a slider handle. It draws nothing and leaves touches to the slider. */
@Composable
private fun BoxScope.HandleSemantics(
    name: String,
    hours: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val place = (hours - DayHours.start) / (DayHours.endInclusive - DayHours.start)
    Box(
        Modifier
            .align(BiasAlignment(horizontalBias = 2 * place - 1, verticalBias = 0f))
            .size(48.dp)
            .semantics {
                contentDescription = name
                stateDescription = timeText(hours)
                progressBarRangeInfo = ProgressBarRangeInfo(hours.coerceIn(range), range, steps = stepsIn(range))
                setProgress { target ->
                    val new = target.coerceIn(range).snapped()
                    val changes = new != hours.snapped()
                    if (changes) onChange(new)
                    changes
                }
            },
    )
}

/** The stops between the two ends of [range]. */
private fun stepsIn(range: ClosedFloatingPointRange<Float>) =
    (((range.endInclusive - range.start) / HOURS_PER_STEP).roundToInt() - 1).coerceAtLeast(0)

/** Every sixth hour, below its place on the slider. The handles tell screen readers their time themselves. */
@Composable
private fun HourLabels() {
    Layout(
        content = {
            hourLabels.forEach { hour ->
                Text(
                    text = String.format(Locale.ROOT, "%02d", hour % HOURS_PER_DAY),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        },
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics {},
    ) { measurables, constraints ->
        val labels = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, labels.maxOf { it.height }) {
            labels.forEachIndexed { index, label ->
                val center = constraints.maxWidth * index / labels.lastIndex
                label.placeRelative((center - label.width / 2).coerceIn(0, constraints.maxWidth - label.width), 0)
            }
        }
    }
}

private val hourLabels = DayHours.start.toInt()..DayHours.endInclusive.toInt() step 6

private fun RangeSliderState.show(hours: ClosedFloatingPointRange<Float>) {
    // The state keeps the start before the end, so it opens up first.
    startValue = trackRange.start
    endValue = hours.endInclusive
    startValue = hours.start
}

private fun ClosedFloatingPointRange<Float>.snapped() = start.snapped()..endInclusive.snapped()

private fun Float.snapped() = (this / HOURS_PER_STEP).roundToInt() * HOURS_PER_STEP

private const val HOURS_PER_DAY = 24
private const val MINUTES_PER_HOUR = 60

/** The time of day, such as `02:00` for 26. */
private fun timeText(hours: Float): String {
    val minutes = (hours * MINUTES_PER_HOUR).roundToInt()
    return String.format(Locale.ROOT, "%02d:%02d", minutes / MINUTES_PER_HOUR % HOURS_PER_DAY, minutes % MINUTES_PER_HOUR)
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (hint != null) {
                Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun Section(@StringRes title: Int, chips: @Composable () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            text = stringResource(title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        Chips(chips)
    }
}

@Composable
private fun Chips(chips: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
}
