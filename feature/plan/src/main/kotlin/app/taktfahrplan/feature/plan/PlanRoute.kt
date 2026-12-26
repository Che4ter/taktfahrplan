package app.taktfahrplan.feature.plan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.SessionId

/** The visitor's plan as a list. */
@Composable
fun PlanRoute(
    viewModel: PlanViewModel,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PlanScreen(
        uiState = uiState,
        onRemovePick = viewModel::removePick,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        onOpenSession = onOpenSession,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}
