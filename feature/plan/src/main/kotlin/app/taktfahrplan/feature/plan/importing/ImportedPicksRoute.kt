package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.data.ImportedPicks
import app.taktfahrplan.core.ui.isRestarting
import app.taktfahrplan.feature.plan.R

/** Says how many sessions were imported and offers to undo it. It lies at the bottom of the screen that it covers. */
@Composable
fun ImportedPicksRoute(viewModel: ImportedPicksViewModel, modifier: Modifier = Modifier) {
    val lastImport by viewModel.lastImport.collectAsStateWithLifecycle()
    ImportedPicksSnackbar(lastImport, viewModel::undo, viewModel::onShown, modifier)
}

@Composable
internal fun ImportedPicksSnackbar(
    lastImport: ImportedPicks?,
    onUndo: () -> Unit,
    onShown: (ImportedPicks) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostState = remember { SnackbarHostState() }
    if (lastImport != null) {
        val message = if (lastImport.undoFailed) {
            stringResource(R.string.import_not_saved)
        } else {
            pluralStringResource(R.plurals.import_done, lastImport.count, lastImport.count)
        }
        val undo = stringResource(R.string.import_undo)
        val currentOnUndo by rememberUpdatedState(onUndo)
        val currentOnShown by rememberUpdatedState(onShown)
        LaunchedEffect(lastImport) {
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
    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(hostState)
    }
}
