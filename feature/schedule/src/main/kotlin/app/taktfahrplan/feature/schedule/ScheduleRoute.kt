package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    /** What to search for as soon as there is a schedule, in the place of what the visitor searched for. */
    search: String? = null,
    onSearchShown: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    ScheduleScreen(
        uiState = uiState,
        // Like dropUnlessResumed, so that a tap while another screen comes in opens nothing on top of it.
        onOpenSession = { if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) onOpenSession(it) },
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
        onSetPick = viewModel::setPick,
        onSetTurnedDown = viewModel::setTurnedDown,
        onGestureKnown = viewModel::endPickHint,
        onUndo = viewModel::undo,
        onChangeShown = viewModel::onChangeShown,
        modifier = modifier,
        search = search,
        onSearchShown = onSearchShown,
    )
}
