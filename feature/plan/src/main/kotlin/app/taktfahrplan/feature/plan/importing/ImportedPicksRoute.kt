package app.taktfahrplan.feature.plan.importing

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.data.ImportedPicks
import app.taktfahrplan.core.ui.isRestarting
import app.taktfahrplan.feature.plan.R
import app.taktfahrplan.core.ui.R as UiR

/**
 * Says how many sessions were imported and offers to undo it. It shows nothing itself but sends its message to the
 * [hostState] of the screen, where messages wait for each other. While the screen [isCovered] the message waits too.
 */
@Composable
fun ImportedPicksRoute(viewModel: ImportedPicksViewModel, hostState: SnackbarHostState, isCovered: Boolean) {
    val lastImport by viewModel.lastImport.collectAsStateWithLifecycle()
    ImportedPicksSnackbar(lastImport, viewModel::undo, viewModel::onShown, hostState, isCovered)
}

@Composable
internal fun ImportedPicksSnackbar(
    lastImport: ImportedPicks?,
    onUndo: () -> Unit,
    onShown: (ImportedPicks) -> Unit,
    hostState: SnackbarHostState,
    isCovered: Boolean,
) {
    if (lastImport != null) {
        val message = if (lastImport.undoFailed) {
            stringResource(UiR.string.pick_not_saved)
        } else {
            pluralStringResource(R.plurals.import_done, lastImport.count, lastImport.count)
        }
        val undo = stringResource(UiR.string.undo)
        val currentOnUndo by rememberUpdatedState(onUndo)
        val currentOnShown by rememberUpdatedState(onShown)
        LaunchedEffect(lastImport, isCovered) {
            if (isCovered) return@LaunchedEffect
            // Many sessions take longer to look at than one.
            when (hostState.showSnackbar(message, undo, duration = SnackbarDuration.Long)) {
                SnackbarResult.ActionPerformed -> currentOnUndo()
                SnackbarResult.Dismissed -> currentOnShown(lastImport)
            }
        }
        val context = LocalContext.current
        DisposableEffect(lastImport) {
            // After the screen was only rotated, the message goes on.
            onDispose { if (!context.isRestarting()) currentOnShown(lastImport) }
        }
    }
}
