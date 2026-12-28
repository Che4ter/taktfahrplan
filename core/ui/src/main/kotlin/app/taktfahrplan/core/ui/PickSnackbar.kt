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
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** The changes of one screen, for whoever still reports the last one after the screen has closed. */
public class PickReport(
    internal val lastChange: Flow<PickChange?>,
    internal val undo: suspend () -> Unit,
    internal val onShown: (PickChange) -> Unit,
)

/**
 * Takes the message of a closed sheet over to the screen below it. It belongs where a rotation does not reach it.
 * A message that nobody could show in time is no news any more.
 */
public class PickMessages(private val time: TimeSource = TimeSource.Monotonic) {
    internal var left: PickReport? by mutableStateOf(null)
        private set

    private var leftAt = time.markNow()

    /** A message below a sheet would be out of reach. */
    internal var openSheets by mutableIntStateOf(0)

    internal val isLate: Boolean get() = leftAt.elapsedNow() > MESSAGE_LIFE

    internal fun leave(report: PickReport) {
        left = report
        leftAt = time.markNow()
    }

    internal fun clear() {
        left = null
    }
}

private val MESSAGE_LIFE = 10.seconds

/** Without any, a message ends with its screen. */
public val LocalPickMessages: ProvidableCompositionLocal<PickMessages?> = staticCompositionLocalOf { null }

/**
 * Says what became of [change] and offers to undo it. It disappears by itself, as soon as [change] is `null`, or for
 * good when its screen is left. With a [report] the screen below goes on with it instead. Other messages of the screen
 * can go to the same [hostState].
 */
@Composable
public fun PickSnackbarHost(
    change: PickChange?,
    onUndo: () -> Unit,
    onShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
    hostState: SnackbarHostState = remember { SnackbarHostState() },
    report: PickReport? = null,
) {
    val messages = LocalPickMessages.current
    if (change != null) {
        val message = stringResource(messageOf(change))
        val undo = if (change.canUndo) stringResource(R.string.undo) else null
        val currentOnUndo by rememberUpdatedState(onUndo)
        val currentOnShown by rememberUpdatedState(onShown)
        val currentReport by rememberUpdatedState(report)
        LaunchedEffect(change) {
            messages?.clear()
            when (hostState.showSnackbar(message, undo, duration = SnackbarDuration.Short)) {
                SnackbarResult.ActionPerformed -> currentOnUndo()
                SnackbarResult.Dismissed -> currentOnShown(change)
            }
        }
        val context = LocalContext.current
        DisposableEffect(change) {
            // After the screen was only rotated, the message goes on.
            onDispose {
                val left = currentReport
                when {
                    context.isRestarting() -> Unit
                    left != null && messages != null -> messages.leave(left)
                    else -> currentOnShown(change)
                }
            }
        }
    }
    if (messages != null) LeftMessage(messages, hostState)
    SnackbarHost(hostState, modifier)
}

/** Reports in [hostState] what a closed screen has left behind, once nothing covers this one any more. */
@Composable
private fun LeftMessage(messages: PickMessages, hostState: SnackbarHostState) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val left = messages.left
    if (left == null || messages.openSheets > 0 || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return
    val resources = LocalResources.current
    LaunchedEffect(left, resources) {
        left.lastChange.collectLatest { change ->
            if (change == null) {
                messages.clear()
                return@collectLatest
            }
            if (messages.isLate) {
                left.onShown(change)
                return@collectLatest
            }
            val undo = if (change.canUndo) resources.getString(R.string.undo) else null
            when (hostState.showSnackbar(resources.getString(messageOf(change)), undo, duration = SnackbarDuration.Short)) {
                SnackbarResult.ActionPerformed -> left.undo()
                SnackbarResult.Dismissed -> left.onShown(change)
            }
        }
    }
}

private val PickChange.canUndo: Boolean
    get() = this !is PickChange.Failed || canUndo

/** Whether the activity goes only to come back at once, for example after the phone was turned. */
public fun Context.isRestarting(): Boolean = generateSequence(this) { (it as? ContextWrapper)?.baseContext }
    .filterIsInstance<Activity>().firstOrNull()?.isChangingConfigurations == true

@StringRes
private fun messageOf(change: PickChange): Int = when (change) {
    is PickChange.Failed -> R.string.pick_not_saved
    is PickChange.Edited -> when (change.edit) {
        PlanEdit.Dismissed -> R.string.session_dismissed
        PlanEdit.ShownAgain -> R.string.plan_shown_again
        PlanEdit.OwnSaved -> R.string.plan_own_saved
        PlanEdit.OwnDeleted -> R.string.plan_own_deleted
        PlanEdit.Watched -> R.string.plan_watched
        PlanEdit.NotWatched -> R.string.plan_not_watched
    }
    is PickChange.Saved -> when (change.state) {
        PickState.Going -> R.string.pick_changed_going
        PickState.Maybe -> R.string.pick_changed_maybe
        PickState.WatchLater -> R.string.pick_changed_watch_later
        null -> R.string.pick_changed_none
    }
}
