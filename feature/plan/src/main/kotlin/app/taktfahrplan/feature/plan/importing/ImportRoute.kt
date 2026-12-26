package app.taktfahrplan.feature.plan.importing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed

/** Shows what another app shared and calls [onImported] once the selected sessions are in the plan. */
@Composable
fun ImportRoute(
    viewModel: ImportViewModel,
    onBack: () -> Unit,
    onImported: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDone = (uiState as? ImportUiState.Content)?.progress == ImportProgress.Done
    val currentOnImported by rememberUpdatedState(onImported)
    LaunchedEffect(isDone) {
        if (isDone) currentOnImported()
    }
    ImportScreen(
        uiState = uiState,
        onSelect = viewModel::setSelected,
        onSetState = viewModel::setState,
        onImport = viewModel::import,
        onFailureShown = viewModel::onFailureShown,
        onRetry = viewModel::retry,
        onBack = dropUnlessResumed(block = onBack),
        modifier = modifier,
    )
}
