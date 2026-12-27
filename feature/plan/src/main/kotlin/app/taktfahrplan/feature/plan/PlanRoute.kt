package app.taktfahrplan.feature.plan

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId

/**
 * The visitor's plan as the timeline of one day. [otherMessages] can send more messages to the snackbar host of the
 * screen, and is told while a sheet covers it.
 */
@Composable
fun PlanRoute(
    viewModel: PlanViewModel,
    onOpenSession: (SessionId) -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    onOpenSettings: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    otherMessages: @Composable (hostState: SnackbarHostState, isCovered: Boolean) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PlanScreen(
        uiState = uiState,
        onRetry = viewModel::retry,
        onSelectDay = viewModel::selectDay,
        onSetPick = viewModel::setPick,
        onTurnDown = viewModel::turnDown,
        onGestureKnown = viewModel::endPickHint,
        onRemovePick = viewModel::removePick,
        onApply = viewModel::applySuggestion,
        onSaveOwn = viewModel::saveOwn,
        onDeleteOwn = viewModel::deleteOwn,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        onChangesSeen = viewModel::onChangesSeen,
        onOpenSession = onOpenSession,
        onOpenShortlist = onOpenShortlist,
        onOpenSettings = onOpenSettings,
        onImport = onImport,
        modifier = modifier,
        otherMessages = otherMessages,
    )
}
