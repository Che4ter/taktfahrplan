package app.taktfahrplan.feature.now

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId

/** When to leave for the next event, and what to join until then. */
@Composable
fun NowRoute(
    viewModel: NowViewModel,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showsContent = rememberIsCurrent(uiState, viewModel::isCurrent)
    // The app opens here, and the system measures the start until there is something to read.
    ReportDrawnWhen { showsContent.value && uiState is NowUiState.Content }
    NowScreen(
        uiState = uiState,
        showsContent = showsContent::value,
        onOpenSession = onOpenSession,
        onOpenSettings = dropUnlessResumed(block = onOpenSettings),
        onOpenSchedule = onOpenSchedule,
        onOpenPlan = onOpenPlan,
        onOpenShortlist = onOpenShortlist,
        onRetry = viewModel::retry,
        onSetRoom = viewModel::setRoom,
        onRoomNotSavedShown = viewModel::onRoomNotSavedShown,
        onSetFreeTime = viewModel::setFreeTime,
        onToggleKind = viewModel::toggleKind,
        onResetKinds = viewModel::resetKinds,
        onSetPick = viewModel::setPick,
        onTurnDown = viewModel::turnDown,
        onGestureKnown = viewModel::endPickHint,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        modifier = modifier,
    )
}

/**
 * Whether [state] can be shown. After a break it is of an old minute until the next one arrives. This turns false when
 * the screen is hidden, not when it returns, so that already the first frame is right. The passing of a minute does not
 * hide anything.
 */
@Composable
private fun rememberIsCurrent(state: NowUiState, isCurrent: (NowUiState) -> Boolean): State<Boolean> {
    val result = remember { mutableStateOf(isCurrent(state)) }
    val lastState by rememberUpdatedState(state)
    LifecycleStartEffect(Unit) {
        result.value = isCurrent(lastState)
        onStopOrDispose { result.value = false }
    }
    LaunchedEffect(state) {
        if (isCurrent(state)) result.value = true
    }
    return result
}
