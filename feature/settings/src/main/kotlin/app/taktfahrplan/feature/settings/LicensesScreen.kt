package app.taktfahrplan.feature.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.ui.inLanguage

@Composable
fun LicensesRoute(viewModel: LicensesViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LicensesScreen(uiState, onBack, modifier)
}

@Composable
internal fun LicensesScreen(uiState: LicensesUiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = { TaktfahrplanTopAppBar(stringResource(R.string.settings_licenses), navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        if (uiState is LicensesUiState.Content) {
            val direction = LocalLayoutDirection.current
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = padding.calculateStartPadding(direction) + 16.dp,
                    end = padding.calculateEndPadding(direction) + 16.dp,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                uiState.licenses.forEach { license ->
                    item { Name(license.name) }
                    items(license.libraries) { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    items(license.text) { Paragraph(it) }
                }
            }
        }
    }
}

@Composable
private fun Name(name: String) = Text(
    text = AnnotatedString(name).inLanguage("en"),
    modifier = Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() },
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmall,
)

/** License texts apply in English only. */
@Composable
private fun Paragraph(text: String) = Text(
    text = AnnotatedString(text).inLanguage("en"),
    modifier = Modifier.padding(top = 12.dp).widthIn(max = MaxContentWidth),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)
