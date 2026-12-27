package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.rememberClosableSheet
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.withStrongPlace
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

/** The ID of an own entry that is not stored yet. */
internal const val NEW_ENTRY = 0L

private const val DEFAULT_MINUTES = 60L

/** Adds an own entry on [day], or changes or deletes [entry]. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
@Composable
internal fun OwnEntrySheet(
    entry: PlanItem.Own?,
    day: CongressDay,
    suggestedStart: Instant,
    rooms: List<Room>,
    onSave: (PlanItem.Own) -> Unit,
    onDelete: (Long) -> Unit,
    onClosed: () -> Unit,
) {
    val sheet = rememberClosableSheet()
    // Outside of the sheet, which is a window of its own and would not restore it.
    val input = rememberOwnEntryInput(entry, suggestedStart)
    // What the sheet was opened with. The next day can begin in the meantime, and the plan then shows that one.
    val openedDay = rememberSaveable { day }
    val openedEntry = rememberSaveable { entry?.id ?: NEW_ENTRY }
    ModalBottomSheet(onClosed, sheetState = sheet.state, containerColor = MaterialTheme.colorScheme.surface) {
        OwnEntryForm(
            input = input,
            entryId = openedEntry.takeIf { it != NEW_ENTRY },
            day = openedDay,
            rooms = rooms,
            onSave = { item ->
                sheet.close {
                    onClosed()
                    onSave(item)
                }
            },
            onDelete = { id ->
                sheet.close {
                    onClosed()
                    onDelete(id)
                }
            },
        )
    }
}

/** What the visitor has typed so far. */
@Stable
internal class OwnEntryInput(
    val title: TextFieldState,
    val minutes: TextFieldState,
    startSeconds: MutableLongState,
    roomId: MutableState<String?>,
    hasTried: MutableState<Boolean>,
) {
    var startSeconds by startSeconds
    var roomId by roomId

    /** What is missing shows only after the first try. */
    var hasTried by hasTried

    val draft: OwnEntryDraft
        get() = OwnEntryDraft(
            title = title.text.toString(),
            start = Instant.fromEpochSeconds(startSeconds),
            minutes = minutes.text.toString(),
            roomId = roomId?.let(::RoomId),
        )
}

/** Starts with the values of [entry], or for a new one with an hour from [suggestedStart]. */
@Composable
internal fun rememberOwnEntryInput(entry: PlanItem.Own?, suggestedStart: Instant): OwnEntryInput {
    val title = rememberTextFieldState(entry?.title.orEmpty())
    val minutes = rememberTextFieldState((entry?.let { it.end - it.start }?.inWholeMinutes ?: DEFAULT_MINUTES).toString())
    val startSeconds = rememberSaveable { mutableLongStateOf((entry?.start ?: suggestedStart).epochSeconds) }
    val roomId = rememberSaveable { mutableStateOf(entry?.roomId?.value) }
    val hasTried = rememberSaveable { mutableStateOf(false) }
    return remember(title, minutes, startSeconds, roomId, hasTried) {
        OwnEntryInput(title, minutes, startSeconds, roomId, hasTried)
    }
}

/** Without an [entryId] it is a new entry. */
@Composable
internal fun OwnEntryForm(
    input: OwnEntryInput,
    entryId: Long?,
    day: CongressDay,
    rooms: List<Room>,
    onSave: (PlanItem.Own) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = input.draft
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(if (entryId == null) UiR.string.own_entry else R.string.own_edit),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        val isTitleWrong = input.hasTried && !draft.isTitleValid
        OutlinedTextField(
            state = input.title,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.own_title)) },
            supportingText = if (isTitleWrong) {
                { Text(stringResource(R.string.own_title_missing)) }
            } else {
                null
            },
            isError = isTitleWrong,
            inputTransformation = InputTransformation.maxLengthTrim(MAX_TITLE_LENGTH),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
        )
        StartField(draft.start, onChange = { hour, minute -> input.startSeconds = day.at(hour, minute).epochSeconds })
        val areMinutesWrong = input.hasTried && !draft.areMinutesValid
        OutlinedTextField(
            state = input.minutes,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.own_minutes)) },
            supportingText = if (areMinutesWrong) {
                { Text(pluralStringResource(R.plurals.own_minutes_wrong, validMinutes.last, validMinutes.first, validMinutes.last)) }
            } else {
                null
            },
            isError = areMinutesWrong,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
        )
        PlaceField(rooms, selected = rooms.find { it.id == draft.roomId }, onSelect = { input.roomId = it?.id?.value })
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val item = draft.toItem(entryId ?: NEW_ENTRY, day)
                    if (item == null) input.hasTried = true else onSave(item)
                },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.own_save)) }
            if (entryId != null) {
                FilledTonalButton(
                    onClick = { onDelete(entryId) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                ) { Text(stringResource(R.string.own_delete)) }
            }
        }
    }
}

@Composable
private fun StartField(start: Instant, onChange: (hour: Int, minute: Int) -> Unit) {
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.own_start)
    val time = formatTime(start)
    FilledTonalButton(
        onClick = { isPicking = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics {
            contentDescription = label
            stateDescription = time
        },
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(label, Modifier.weight(1f))
        Text(time, style = MaterialTheme.typography.titleMedium)
    }
    if (isPicking) {
        val (hour, minute) = time.split(':').map(String::toInt)
        StartPicker(
            hour = hour,
            minute = minute,
            onPick = { newHour, newMinute ->
                isPicking = false
                onChange(newHour, newMinute)
            },
            onDismiss = { isPicking = false },
        )
    }
}

@Composable
private fun StartPicker(hour: Int, minute: Int, onPick: (hour: Int, minute: Int) -> Unit, onDismiss: () -> Unit) {
    // Always 24 hours, like every time in this app.
    val state = rememberTimePickerState(hour, minute, is24Hour = true)
    var isDial by rememberSaveable { mutableStateOf(true) }
    val mode = if (isDial) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input
    TimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onPick(state.hour, state.minute) }) { Text(stringResource(R.string.own_ok)) } },
        title = { TimePickerDialogDefaults.Title(mode) },
        modeToggleButton = { TimePickerDialogDefaults.DisplayModeToggle({ isDial = !isDial }, mode) },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.own_cancel)) } },
    ) {
        if (isDial) TimePicker(state) else TimeInput(state)
    }
}

@Composable
private fun PlaceField(rooms: List<Room>, selected: Room?, onSelect: (Room?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val noPlace = stringResource(R.string.own_no_place)
    val label = stringResource(R.string.own_place)
    val place = selected?.let { placeText(it, locationText = null) } ?: noPlace
    ExposedDropdownMenuBox(isOpen, onExpandedChange = { isOpen = it }) {
        OutlinedTextField(
            value = place,
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .speaksPlace("$label, $place"),
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(isOpen) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
        )
        ExposedDropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
            (listOf(null) + rooms).forEach { room ->
                DropdownMenuItem(
                    text = {
                        val name = room?.let { placeText(it, locationText = null) } ?: noPlace
                        Text(withStrongPlace(name, name), Modifier.speaksPlace(name))
                    },
                    onClick = {
                        isOpen = false
                        onSelect(room)
                    },
                )
            }
        }
    }
}
