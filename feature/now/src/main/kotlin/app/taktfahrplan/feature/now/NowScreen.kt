package app.taktfahrplan.feature.now

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.R as UiR
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.core.ui.rememberReportingUriHandler

@Composable
internal fun NowScreen(
    uiState: NowUiState,
    /** Whether the content is of the current minute. If not, its place stays empty. Read only while drawing. */
    showsContent: () -> Boolean,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    onRetry: () -> Unit,
    onSetRoom: (RoomId) -> Unit,
    onRoomNotSavedShown: () -> Unit,
    onSetFreeTime: (FreeTime) -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onResetKinds: () -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onTurnDown: (SessionId) -> Unit,
    onGestureKnown: () -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbars = remember { SnackbarHostState() }
    Scaffold(
        modifier = modifier,
        topBar = { TaktfahrplanTopAppBar(stringResource(R.string.now_title), actions = { SettingsButton(onOpenSettings) }) },
        snackbarHost = {
            PickSnackbarHost((uiState as? NowUiState.Content)?.lastChange, onUndo, onChangeShown, hostState = snackbars)
        },
    ) { padding ->
        when (uiState) {
            NowUiState.Loading -> Centered(Modifier.padding(padding)) {
                val description = stringResource(R.string.now_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = description })
            }

            is NowUiState.Offline -> Centered(Modifier.padding(padding)) { FirstStartFailed(uiState, onRetry) }

            is NowUiState.Content -> CompositionLocalProvider(LocalUriHandler provides rememberReportingUriHandler(snackbars)) {
                var choosesRoom by rememberSaveable { mutableStateOf(false) }
                NowPane(
                    state = uiState,
                    onOpenSession = onOpenSession,
                    onOpenSchedule = onOpenSchedule,
                    onOpenPlan = onOpenPlan,
                    onOpenShortlist = onOpenShortlist,
                    onChooseRoom = { choosesRoom = true },
                    onSetFreeTime = onSetFreeTime,
                    onToggleKind = onToggleKind,
                    onResetKinds = onResetKinds,
                    onSetPick = onSetPick,
                    onTurnDown = onTurnDown,
                    onGestureKnown = onGestureKnown,
                    modifier = Modifier.padding(padding).drawWithContent { if (showsContent()) drawContent() },
                )
                if (choosesRoom && uiState.spontaneous != null) {
                    RoomSheet(uiState.spontaneous.rooms, uiState.spontaneous.room, onSetRoom, onDismiss = { choosesRoom = false })
                }
                if (uiState.roomNotSaved) RoomNotSaved(snackbars, onRoomNotSavedShown)
            }
        }
    }
}

@Composable
private fun RoomNotSaved(snackbars: SnackbarHostState, onShown: () -> Unit) {
    val message = stringResource(UiR.string.pick_not_saved)
    val currentOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(snackbars) {
        snackbars.showSnackbar(message)
        currentOnShown()
    }
}

private enum class ItemType { Next, Stream, Where, Choices, Header, Session, More, Empty }

@Composable
private fun NowPane(
    state: NowUiState.Content,
    onOpenSession: (SessionId) -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    onChooseRoom: () -> Unit,
    onSetFreeTime: (FreeTime) -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    onResetKinds: () -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onTurnDown: (SessionId) -> Unit,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Every minute brings a new state. Only what says how much time is left reads the new time, and the rows stay.
    val currentNow by rememberUpdatedState(state.now)
    val now = remember { { currentNow } }
    val soon = sameWhileEqual(state.spontaneous?.startingSoon)
    val running = sameWhileEqual(state.spontaneous?.running)
    var showsAllSoon by rememberSaveable { mutableStateOf(false) }
    var showsAllRunning by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
    ) {
        val margin = Modifier.padding(horizontal = ScreenMargin)
        item(key = "next", contentType = ItemType.Next) {
            NextUpSection(state, onOpenSession, onOpenSchedule, onOpenPlan, onOpenShortlist, margin)
        }
        items(state.streams, key = { "stream ${it.id.value}" }, contentType = { ItemType.Stream }) {
            LiveStreamCard(it, onOpenSession, Modifier.animatedIn(this).then(margin).padding(top = 8.dp))
        }
        val spontaneous = state.spontaneous ?: return@LazyColumn
        item(key = "where", contentType = ItemType.Where) {
            WhereAmI(spontaneous.room, onChooseRoom, margin.padding(top = 8.dp))
        }
        item(key = "choices", contentType = ItemType.Choices) {
            Choices(spontaneous.freeTime, spontaneous.kinds, onSetFreeTime, onToggleKind)
        }

        val sharedReason = soon?.emptyBecause?.takeIf { it == running?.emptyBecause && it !is EmptyReason.NothingOn }
        if (sharedReason != null) {
            item(key = "empty", contentType = ItemType.Empty) {
                Empty(sharedReason, isRunning = false, now, onResetKinds, Modifier.animatedIn(this).then(margin).padding(top = 16.dp))
            }
            return@LazyColumn
        }

        fun section(name: String, @StringRes title: Int, list: NowList, isRunning: Boolean, showsAll: Boolean, onShowAll: () -> Unit) {
            item(key = name, contentType = ItemType.Header) { SectionTitle(title) }
            if (list.emptyBecause != null) {
                item(key = "$name empty", contentType = ItemType.Empty) {
                    Empty(list.emptyBecause, isRunning, now, onResetKinds, Modifier.animatedIn(this).then(margin))
                }
            }
            val rows = if (showsAll) list.rows else list.rows.take(SHOWN_AT_FIRST)
            items(rows, key = { "$name ${it.id.value}" }, contentType = { ItemType.Session }) { row ->
                NowSessionRow(
                    row, now, isRunning, state.colorMode, onOpenSession, onSetPick, onTurnDown, onGestureKnown,
                    modifier = Modifier.animatedIn(this).then(margin),
                )
            }
            if (rows.size < list.rows.size) {
                item(key = "$name more", contentType = ItemType.More) {
                    MoreButton(list.rows.size - rows.size, onShowAll, Modifier.animatedIn(this).then(margin))
                }
            }
        }
        if (soon != null) {
            section("soon", R.string.starting_soon, soon, isRunning = false, showsAllSoon) { showsAllSoon = true }
        }
        if (running != null) {
            section("running", R.string.running, running, isRunning = true, showsAllRunning) { showsAllRunning = true }
        }
    }
}

private const val SHOWN_AT_FIRST = 5

/** Keeps the first of equal instances, which lets Compose skip what shows it. */
@Composable
private fun <T> sameWhileEqual(value: T): T = remember(value) { value }

@Composable
private fun Modifier.animatedIn(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
}

@Composable
private fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun FirstStartFailed(state: NowUiState.Offline, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(state.error.text), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            text = stringResource(R.string.now_failed_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onRetry, enabled = !state.retrying, shape = MaterialTheme.shapes.medium) {
            Text(stringResource(if (state.retrying) R.string.now_loading else R.string.now_retry))
        }
    }
}
