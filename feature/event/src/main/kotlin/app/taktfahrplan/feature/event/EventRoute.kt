package app.taktfahrplan.feature.event

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.model.SessionId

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
    val context = LocalContext.current
    EventScreen(
        uiState = uiState,
        onRetry = viewModel::retry,
        onPick = viewModel::togglePick,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        onOpenSession = onOpenSession,
        onShare = context::share,
        onBack = onBack,
        modifier = modifier,
        report = viewModel.report,
    )
}

private fun Context.share(title: String, text: String) {
    val message = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(message, null))
}
