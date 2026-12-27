package app.taktfahrplan.feature.plan.importing

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.ui.pickIcon
import app.taktfahrplan.core.ui.pickName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.withStrongPlace
import app.taktfahrplan.feature.plan.R
import app.taktfahrplan.core.ui.R as UiR

@Composable
internal fun ImportScreen(
    uiState: ImportUiState,
    onSelect: (SessionId, Boolean) -> Unit,
    onSetState: (PickState) -> Unit,
    onImport: () -> Unit,
    onFailureShown: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? ImportUiState.Content
    Scaffold(
        modifier = modifier,
        topBar = {
            TaktfahrplanTopAppBar(
                title = stringResource(R.string.import_title),
                navigationIcon = {
                    IconButton(onClick = onBack, shape = MaterialTheme.shapes.medium) {
                        Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.import_back))
                    }
                },
            )
        },
        bottomBar = {
            // With nothing left to choose there is nothing to confirm.
            if (content != null && content.rows.any { it.planned == null }) ConfirmBar(content, onImport)
        },
        snackbarHost = { FailureSnackbar(content?.progress == ImportProgress.Failed, onFailureShown) },
    ) { padding ->
        when (uiState) {
            ImportUiState.Loading -> Message(padding) {
                val description = stringResource(R.string.import_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = description })
            }
            is ImportUiState.Offline -> Message(padding) { ScheduleMissing(uiState, onRetry) }
            ImportUiState.NothingShared -> Message(padding) { NothingShared(onBack) }
            is ImportUiState.Content -> SharedList(uiState, padding, onSelect, onSetState)
        }
    }
}

@Composable
private fun Message(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun ScheduleMissing(state: ImportUiState.Offline, onRetry: () -> Unit) {
    Text(
        text = stringResource(errorText(state.error)),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        text = stringResource(R.string.import_needs_schedule),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Button(onClick = onRetry, enabled = !state.retrying, shape = MaterialTheme.shapes.medium) {
        Text(stringResource(if (state.retrying) R.string.import_loading else R.string.import_retry))
    }
}

@StringRes
private fun errorText(error: SyncError) = when (error) {
    SyncError.Offline -> R.string.import_offline
    SyncError.Server -> R.string.import_server
    SyncError.Format -> R.string.import_format
    SyncError.Storage -> R.string.import_storage
}

@Composable
private fun NothingShared(onBack: () -> Unit) {
    Text(
        text = stringResource(R.string.import_nothing_shared),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
    )
    Button(onClick = onBack, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.import_understood)) }
}

@Composable
private fun SharedList(
    content: ImportUiState.Content,
    padding: PaddingValues,
    onSelect: (SessionId, Boolean) -> Unit,
    onSetState: (PickState) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        state = rememberLazyListState(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = "found", contentType = "heading") {
            Heading(pluralStringResource(R.plurals.import_found, content.rows.size, content.rows.size))
        }
        if (content.rows.any { it.planned == null }) {
            item(key = "state", contentType = "state") { StateChoice(content.state, onSetState) }
        }
        val withoutRecording = content.withoutRecordingCount
        if (withoutRecording > 0) {
            item(key = "without recording", contentType = "note") {
                Note(pluralStringResource(R.plurals.import_without_recording, withoutRecording, withoutRecording))
            }
        }
        items(content.rows, key = { "session ${it.id.value}" }, contentType = { "session" }) { row ->
            SharedRow(row, onSelect)
        }
        if (content.omitted > 0) {
            item(key = "omitted", contentType = "note") {
                Note(pluralStringResource(R.plurals.import_omitted, content.omitted, content.omitted))
            }
        }
        if (content.missing.isNotEmpty()) {
            item(key = "missing", contentType = "heading") {
                Heading(pluralStringResource(R.plurals.import_missing, content.missing.size, content.missing.size))
            }
            item(key = "missing note", contentType = "note") { Note(stringResource(R.string.import_missing_note)) }
            // The same title can be there twice, and nothing here ever changes its place.
            itemsIndexed(content.missing, key = { index, _ -> "missing $index" }, contentType = { _, _ -> "missing" }) { _, name ->
                Text(name, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun StateChoice(state: PickState, onSetState: (PickState) -> Unit) {
    Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp)) {
        Text(
            text = stringResource(R.string.import_as),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickState.entries.forEach { option ->
                FilterChip(
                    selected = option == state,
                    onClick = { onSetState(option) },
                    label = { Text(stringResource(pickName(option))) },
                    // One of them is always chosen, unlike other chips, which can be switched off.
                    modifier = Modifier.semantics { role = Role.RadioButton },
                    leadingIcon = {
                        Icon(painterResource(pickIcon(option)), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize))
                    },
                    colors = with(MaterialTheme.colorScheme) {
                        FilterChipDefaults.filterChipColors(
                            containerColor = surfaceContainer,
                            labelColor = onSurface,
                            iconColor = onSurfaceVariant,
                            selectedContainerColor = primary,
                            selectedLabelColor = onPrimary,
                            selectedLeadingIconColor = onPrimary,
                        )
                    },
                    border = null,
                )
            }
        }
    }
}

@Composable
private fun SharedRow(row: ImportRow, onSelect: (SessionId, Boolean) -> Unit) {
    val interaction = if (row.planned == null) {
        Modifier.toggleable(value = row.isSelected, role = Role.Checkbox, onValueChange = { onSelect(row.id, it) })
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = interaction.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (row.planned == null) {
                    Checkbox(checked = row.isSelected, onCheckedChange = null)
                } else {
                    Icon(painterResource(pickIcon(row.planned)), contentDescription = null)
                }
            }
            SharedTexts(row, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SharedTexts(row: ImportRow, modifier: Modifier = Modifier) {
    val place = placeText(row.room, row.locationText)
    val timeAndPlace = stringResource(
        R.string.import_when_and_where,
        stringResource(UiR.string.weekday_time, weekdayText(row.start), timeRangeText(row.start, row.end)),
        place,
    )
    Column(modifier) {
        Text(row.title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = withStrongPlace(timeAndPlace, place),
            modifier = Modifier.speaksPlace(timeAndPlace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (row.planned != null) {
            Text(
                text = stringResource(R.string.import_already_planned, stringResource(pickName(row.planned))),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ConfirmBar(content: ImportUiState.Content, onImport: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Button(
            onClick = onImport,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .heightIn(min = 48.dp),
            enabled = content.selectedCount > 0 && !content.isBusy,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(pluralStringResource(R.plurals.import_confirm, content.selectedCount, content.selectedCount))
        }
    }
}

@Composable
private fun FailureSnackbar(hasFailed: Boolean, onShown: () -> Unit) {
    val hostState = remember { SnackbarHostState() }
    val message = stringResource(UiR.string.pick_not_saved)
    val currentOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(hasFailed) {
        if (hasFailed) {
            hostState.showSnackbar(message)
            currentOnShown()
        }
    }
    SnackbarHost(hostState)
}
