package app.taktfahrplan.feature.plan

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId

/** The visitor's plan as the timeline of one day. Other messages about the plan can go to the [snackbarHostState]. */
@Composable
fun PlanRoute(
    viewModel: PlanViewModel,
    onOpenSession: (SessionId) -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PlanScreen(
        uiState = uiState,
        onSelectDay = viewModel::selectDay,
        onSetPick = viewModel::setPick,
        onTurnDown = viewModel::turnDown,
        onRemovePick = viewModel::removePick,
        onApply = viewModel::applySuggestion,
        onSaveOwn = viewModel::saveOwn,
        onDeleteOwn = viewModel::deleteOwn,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        onOpenSession = onOpenSession,
        onOpenShortlist = onOpenShortlist,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}
