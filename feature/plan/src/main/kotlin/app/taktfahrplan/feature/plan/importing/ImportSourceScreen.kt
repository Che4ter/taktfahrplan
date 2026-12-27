package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.ui.EmptyStateButton
import app.taktfahrplan.feature.plan.R
import app.taktfahrplan.core.ui.R as UiR

@Composable
internal fun ImportSourceScreen(
    text: TextFieldState,
    problem: ImportProblem?,
    onContinue: () -> Unit,
    onPaste: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TaktfahrplanTopAppBar(
                title = stringResource(UiR.string.import_events),
                navigationIcon = {
                    IconButton(onClick = onBack, shape = MaterialTheme.shapes.medium) {
                        Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.import_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                // Without this the column keeps the width of the window.
                .wrapContentWidth(Alignment.Start)
                .widthIn(max = 560.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(stringResource(R.string.import_source_share))
            Text(stringResource(R.string.import_source_open), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.import_source_as_text), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.import_source_choose, stringResource(UiR.string.import_shared)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Heading(stringResource(R.string.import_source_or_paste), Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.import_source_what), style = MaterialTheme.typography.bodyLarge)
            TextToImport(text, problem)
            // One button at a time, so that there is no doubt about what comes next.
            if (text.text.isBlank()) {
                EmptyStateButton(stringResource(R.string.import_source_paste), onPaste, isMain = true)
            } else {
                EmptyStateButton(stringResource(R.string.import_source_continue), onContinue, isMain = true)
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun TextToImport(text: TextFieldState, problem: ImportProblem?) {
    OutlinedTextField(
        state = text,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.import_source_text)) },
        supportingText = problem?.let {
            {
                Text(
                    text = stringResource(
                        when (it) {
                            ImportProblem.EmptyClipboard -> R.string.import_source_empty_clipboard
                            ImportProblem.NothingFound -> R.string.import_source_nothing_found
                        },
                    ),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
        isError = problem != null,
        // Nothing in it is a word to correct.
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
        shape = MaterialTheme.shapes.medium,
    )
}
