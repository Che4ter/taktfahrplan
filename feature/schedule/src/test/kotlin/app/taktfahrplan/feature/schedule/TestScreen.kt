package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.Composable

/** The screen without anything behind its buttons. */
@Composable
internal fun TestScreen(state: ScheduleUiState) {
    ScheduleScreen(
        uiState = state,
        onOpenSession = {},
        onOpenSettings = {},
        onRefresh = {},
        onSelectDay = {},
        onShowNow = {},
        onSearch = {},
        onToggleKind = {},
        onToggleTrack = {},
        onSetColorMode = {},
        onSetFilter = { _, _ -> },
        onResetFilter = {},
        onExpandGroup = {},
        onSetView = {},
        onToggleHall = {},
        onToggleEarlier = {},
        onSetPick = { _, _ -> },
        onSetTurnedDown = { _, _ -> },
        onGestureKnown = {},
        onUndo = {},
        onChangeShown = {},
    )
}
