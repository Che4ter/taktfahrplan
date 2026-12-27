package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.SessionId

/** The schedule as a calendar or a list, with search and filters. */
@Composable
fun ScheduleRoute(
    viewModel: ScheduleViewModel,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ScheduleScreen(
        uiState = uiState,
        onOpenSession = onOpenSession,
        onOpenSettings = dropUnlessResumed(block = onOpenSettings),
        onRefresh = viewModel::refresh,
        onSelectDay = viewModel::selectDay,
        onShowNow = viewModel::showNow,
        onSearch = viewModel::search,
        onToggleKind = viewModel::toggleKind,
        onToggleTrack = viewModel::toggleTrack,
        onSetColorMode = viewModel::setColorMode,
        onSetFilter = viewModel::setFilter,
        onResetFilter = viewModel::resetFilter,
        onExpandGroup = viewModel::expandGroup,
        onSetView = viewModel::setView,
        onToggleHall = viewModel::toggleHall,
        onToggleEarlier = viewModel::toggleEarlier,
        onTogglePick = viewModel::togglePick,
        onSetPick = viewModel::setPick,
        onTurnDown = viewModel::turnDown,
        onHintShown = viewModel::onHintShown,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        modifier = modifier,
    )
}
