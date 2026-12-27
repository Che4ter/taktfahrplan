package app.taktfahrplan.feature.plan.shortlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.SessionId

/** The quick pass through the open sessions of a day. */
@Composable
fun ShortlistRoute(
    viewModel: ShortlistViewModel,
    onOpenSession: (SessionId) -> Unit,
    onBack: () -> Unit,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ShortlistScreen(
        uiState = uiState,
        onRetry = viewModel::retry,
        onSelectTopic = viewModel::selectTopic,
        onVote = viewModel::vote,
        onUndo = viewModel::undo,
        onShowSkipped = viewModel::showSkipped,
        onFailureShown = viewModel::onFailureShown,
        onOpenSession = onOpenSession,
        onBack = onBack,
        onOpenPlan = onOpenPlan,
        modifier = modifier,
    )
}
