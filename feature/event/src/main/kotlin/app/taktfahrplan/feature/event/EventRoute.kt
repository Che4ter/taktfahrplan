package app.taktfahrplan.feature.event

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.core.ui.share.toShare

/**
 * One session in detail, as a whole screen or within a sheet. Without [onBack], beside a list, there is no arrow, and a
 * sheet has one only if it leads to an earlier session.
 */
@Composable
fun EventRoute(
    viewModel: EventViewModel,
    onOpenSession: (SessionId) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colorMode = (uiState as? EventUiState.Content)?.colorMode ?: ColorMode.Kind
    val share = rememberSessionSharing(colorMode)
    EventScreen(
        uiState = uiState,
        onRetry = viewModel::retry,
        onPick = viewModel::togglePick,
        onSetWatched = viewModel::setWatched,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        onOpenSession = onOpenSession,
        onShare = { share(it.session.toShare(it.room)) },
        onBack = onBack,
        modifier = modifier,
        report = viewModel.report,
    )
}
