package app.taktfahrplan.feature.now

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
    NowScreen(
        uiState = uiState,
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
        onTogglePick = viewModel::togglePick,
        onSetPick = viewModel::setPick,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        modifier = modifier,
    )
}
