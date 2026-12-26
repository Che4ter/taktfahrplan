package app.taktfahrplan.core.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState

/** Says what [change] did and offers to undo it. It disappears by itself or as soon as [change] is `null`. */
@Composable
public fun PickSnackbarHost(
    change: PickChange?,
    onUndo: () -> Unit,
    onShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostState = remember { SnackbarHostState() }
    if (change != null) {
        val message = stringResource(changeText(change.state))
        val undo = stringResource(R.string.undo)
        val currentOnUndo by rememberUpdatedState(onUndo)
        val currentOnShown by rememberUpdatedState(onShown)
        LaunchedEffect(change) {
            when (hostState.showSnackbar(message, undo, duration = SnackbarDuration.Short)) {
                SnackbarResult.ActionPerformed -> currentOnUndo()
                SnackbarResult.Dismissed -> currentOnShown(change)
            }
        }
    }
    SnackbarHost(hostState, modifier)
}

private fun changeText(state: PickState?) = when (state) {
    PickState.Going -> R.string.pick_changed_going
    PickState.Maybe -> R.string.pick_changed_maybe
    PickState.WatchLater -> R.string.pick_changed_watch_later
    null -> R.string.pick_changed_none
}
