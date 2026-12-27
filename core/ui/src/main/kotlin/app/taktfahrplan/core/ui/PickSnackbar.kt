package app.taktfahrplan.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.StringRes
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit

/**
 * Says what became of [change] and offers to undo it. It disappears by itself, as soon as [change] is `null`, or for
 * good when its screen is left. Other messages of the screen can go to the same [hostState].
 */
@Composable
public fun PickSnackbarHost(
    change: PickChange?,
    onUndo: () -> Unit,
    onShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
    hostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    if (change != null) {
        val message = stringResource(messageOf(change))
        val canUndo = change !is PickChange.Failed || change.canUndo
        val undo = if (canUndo) stringResource(R.string.undo) else null
        val currentOnUndo by rememberUpdatedState(onUndo)
        val currentOnShown by rememberUpdatedState(onShown)
        LaunchedEffect(change) {
            when (hostState.showSnackbar(message, undo, duration = SnackbarDuration.Short)) {
                SnackbarResult.ActionPerformed -> currentOnUndo()
                SnackbarResult.Dismissed -> currentOnShown(change)
            }
        }
        val context = LocalContext.current
        DisposableEffect(change) {
            // After the screen was only rotated, the message goes on.
            onDispose { if (!context.isRestarting()) currentOnShown(change) }
        }
    }
    SnackbarHost(hostState, modifier)
}

/** Whether the activity goes only to come back at once, for example after the phone was turned. */
public fun Context.isRestarting(): Boolean = generateSequence(this) { (it as? ContextWrapper)?.baseContext }
    .filterIsInstance<Activity>().firstOrNull()?.isChangingConfigurations == true

@StringRes
private fun messageOf(change: PickChange): Int = when (change) {
    is PickChange.Failed -> R.string.pick_not_saved
    is PickChange.Edited -> when (change.edit) {
        PlanEdit.Resolved -> R.string.plan_resolved
        PlanEdit.Dismissed -> R.string.plan_dismissed
        PlanEdit.ShownAgain -> R.string.plan_shown_again
        PlanEdit.OwnSaved -> R.string.plan_own_saved
        PlanEdit.OwnDeleted -> R.string.plan_own_deleted
    }
    is PickChange.Saved -> when (change.state) {
        PickState.Going -> R.string.pick_changed_going
        PickState.Maybe -> R.string.pick_changed_maybe
        PickState.WatchLater -> R.string.pick_changed_watch_later
        null -> R.string.pick_changed_none
    }
}
