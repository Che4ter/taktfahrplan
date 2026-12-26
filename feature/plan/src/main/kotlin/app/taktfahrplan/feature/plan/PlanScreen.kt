package app.taktfahrplan.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.SessionRowState
import app.taktfahrplan.core.ui.SettingsButton
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText

@Composable
internal fun PlanScreen(
    uiState: PlanUiState,
    onRemovePick: (SessionId) -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? PlanUiState.Content
    // Up here, so that the position outlives the moment without content after a restart.
    val listState = rememberLazyListState()
    Scaffold(
        modifier = modifier,
        topBar = {
            TaktfahrplanTopAppBar(
                title = stringResource(R.string.plan_title),
                actions = { SettingsButton(onClick = dropUnlessResumed(block = onOpenSettings)) },
            )
        },
        snackbarHost = { PickSnackbarHost(content?.lastChange, onUndo, onChangeShown) },
    ) { padding ->
        when {
            content == null -> Unit
            content.days.isEmpty() && content.watchLater.isEmpty() -> NothingPlanned(Modifier.padding(padding))
            else -> EventList(content, listState, padding, onRemovePick, onOpenSession)
        }
    }
}

@Composable
private fun NothingPlanned(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.plan_empty),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun EventList(
    content: PlanUiState.Content,
    listState: LazyListState,
    padding: PaddingValues,
    onRemovePick: (SessionId) -> Unit,
    onOpenSession: (SessionId) -> Unit,
) {
    var openPastDays by rememberSaveable { mutableStateOf(emptyList<Long>()) }

    fun LazyListScope.events(events: List<PlannedEvent>, isWithWeekday: Boolean) =
        items(events, key = { it.session.id.value }, contentType = { "event" }) { event ->
            EventRow(event, content.colorMode, isWithWeekday, onRemovePick, onOpenSession)
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        content.days.forEach { day ->
            val key = day.start.epochSeconds
            val isOpen = !day.isPast || key in openPastDays
            item(key = "day $key", contentType = "heading") {
                if (day.isPast) {
                    PastDayHeading(day, isOpen, onClick = { openPastDays = if (isOpen) openPastDays - key else openPastDays + key })
                } else {
                    Heading(dayText(day.start))
                }
            }
            if (isOpen) events(day.events, isWithWeekday = false)
        }
        if (content.watchLater.isNotEmpty()) {
            item(key = "watch later", contentType = "heading") { Heading(stringResource(R.string.plan_watch_later)) }
            events(content.watchLater, isWithWeekday = true)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun PastDayHeading(day: PlanDay, isOpen: Boolean, onClick: () -> Unit) {
    val state = stringResource(if (isOpen) R.string.plan_expanded else R.string.plan_collapsed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(if (isOpen) R.string.plan_collapse else R.string.plan_expand),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                heading()
                stateDescription = state
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dayText(day.start), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(
            text = pluralStringResource(R.plurals.plan_events, day.events.size, day.events.size),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Icon(
            painter = painterResource(TaktfahrplanIcons.ExpandMore),
            contentDescription = null,
            modifier = Modifier.rotate(if (isOpen) 180f else 0f),
        )
    }
}

@Composable
private fun EventRow(
    event: PlannedEvent,
    colorMode: ColorMode,
    isWithWeekday: Boolean,
    onRemovePick: (SessionId) -> Unit,
    onOpenSession: (SessionId) -> Unit,
) {
    val session = event.session
    val time = timeRangeText(session.start, session.end)
    SessionRow(
        state = SessionRowState(
            title = session.title,
            speakers = session.speakers.joinToString().ifEmpty { null },
            timeText = if (isWithWeekday) stringResource(R.string.plan_when, weekdayText(session.start), time) else time,
            placeText = placeText(event.room, session.locationText),
            languages = session.languages,
            kind = session.kind,
            track = session.track,
            colorMode = colorMode,
            pick = event.pick,
            notRecorded = !session.recordingPlanned,
            repeatHint = null,
            cancelled = session.cancelled,
        ),
        onClick = dropUnlessResumed { onOpenSession(session.id) },
        onPick = { onRemovePick(session.id) },
    )
}
