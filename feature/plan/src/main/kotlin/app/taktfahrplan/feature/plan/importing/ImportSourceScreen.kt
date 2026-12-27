package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
    problem: ImportProblem?,
    onChooseFile: () -> Unit,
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
                .verticalScroll(rememberScrollState())
                // Without this the column keeps the width of the window.
                .wrapContentWidth(Alignment.Start)
                .widthIn(max = 560.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.import_source_how), style = MaterialTheme.typography.bodyLarge)
            EmptyStateButton(stringResource(R.string.import_source_file), onChooseFile, isMain = true)
            EmptyStateButton(stringResource(R.string.import_source_paste), onPaste)
            if (problem != null) {
                Text(
                    text = stringResource(
                        when (problem) {
                            ImportProblem.TooLarge -> R.string.import_source_too_large
                            ImportProblem.Unreadable -> R.string.import_source_unreadable
                            ImportProblem.NoText -> R.string.import_source_no_text
                        },
                    ),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}
