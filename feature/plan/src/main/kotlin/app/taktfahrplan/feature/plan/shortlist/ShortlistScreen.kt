package app.taktfahrplan.feature.plan.shortlist

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.ChoiceChip
import app.taktfahrplan.core.ui.EmptyState
import app.taktfahrplan.core.ui.EmptyStateButton
import app.taktfahrplan.core.ui.FirstStartFailed
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.R as UiR
import app.taktfahrplan.core.ui.ScheduleLoading
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.feature.plan.R
import app.taktfahrplan.feature.plan.widthOf

@Composable
internal fun ShortlistScreen(
    uiState: ShortlistUiState,
    onRetry: () -> Unit,
    onSelectTopic: (Topic) -> Unit,
    onVote: (SessionId, Vote) -> Unit,
    onUndo: () -> Unit,
    onFailureShown: (PickChange.Failed) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? ShortlistUiState.Content
    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TaktfahrplanTopAppBar(
                    title = stringResource(R.string.shortlist_title),
                    navigationIcon = {
                        IconButton(dropUnlessResumed(block = onBack), shape = MaterialTheme.shapes.medium) {
                            Icon(painterResource(TaktfahrplanIcons.Close), stringResource(R.string.shortlist_close))
                        }
                    },
                )
                if (content != null) {
                    TopicChips(content.topic, onSelectTopic)
                    Progress(content)
                }
            }
        },
        snackbarHost = {
            // Only failures. What was stored shows in the next card, and undo is always beside the answers.
            PickSnackbarHost(content?.failure, onUndo, onShown = { if (it is PickChange.Failed) onFailureShown(it) })
        },
    ) { padding ->
        if (content == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (uiState is ShortlistUiState.Offline) {
                    FirstStartFailed(uiState.error, uiState.retrying, onRetry, Modifier.verticalScroll(rememberScrollState()))
                } else {
                    ScheduleLoading()
                }
            }
            return@Scaffold
        }
        val card = content.card
        if (card == null) {
            Done(content, onSelectTopic, onUndo, onBack, Modifier.padding(padding))
        } else {
            Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                CardStack(
                    card = card,
                    colorMode = content.colorMode,
                    turn = content.turn,
                    onVote = onVote,
                    onOpenSession = onOpenSession,
                    modifier = Modifier.weight(1f).widthIn(max = MaxCardWidth),
                )
                VoteBar(
                    onVote = { onVote(card.session.id, it) },
                    canUndo = content.canUndo,
                    onUndo = onUndo,
                    modifier = Modifier.widthIn(max = MaxCardWidth),
                )
            }
        }
    }
}

private val MaxCardWidth = 560.dp

@Composable
private fun TopicChips(selected: Topic, onSelect: (Topic) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected) {
        // Undo and the end of a topic can select a chip that is out of sight.
        val position = Topic.all.indexOf(selected)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == position }) listState.animateScrollToItem(position)
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(Topic.all, key = { it.id }) { topic -> TopicChip(topic, topic == selected, onClick = { onSelect(topic) }) }
    }
}

@Composable
private fun TopicChip(topic: Topic, isSelected: Boolean, onClick: () -> Unit) {
    val (icon, accent) = when (topic) {
        is Topic.OfKind -> sessionIcon(topic.kind, null, ColorMode.Kind) to sessionColors(topic.kind, null, ColorMode.Kind).accent
        is Topic.OfTrack -> sessionIcon(SessionKind.MainStage, topic.track, ColorMode.Track) to
            sessionColors(SessionKind.MainStage, topic.track, ColorMode.Track).accent
    }
    ChoiceChip(stringResource(topicName(topic)), isSelected, onClick, icon = icon, accent = accent)
}

@StringRes
private fun topicName(topic: Topic): Int = when (topic) {
    is Topic.OfKind -> kindName(topic.kind)
    is Topic.OfTrack -> trackName(topic.track)
}

@Composable
private fun Progress(content: ShortlistUiState.Content) {
    val left = pluralStringResource(R.plurals.shortlist_progress, content.totalCount, content.openCount, content.totalCount)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.shortlist_day_progress, dayText(content.day.start), left),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        LinearProgressIndicator(
            progress = { if (content.totalCount == 0) 1f else 1f - content.openCount.toFloat() / content.totalCount },
            // The text above says the same.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
}

/**
 * The answers as buttons, for everyone who does not swipe, and undo in reach of the same thumb. Below each other if the
 * labels need the room.
 */
@Composable
private fun VoteBar(onVote: (Vote) -> Unit, canUndo: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val votes = Vote.entries
    val labels = votes.map { stringResource(it.label) }
    BoxWithConstraints(modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        val spacing = Arrangement.spacedBy(6.dp)
        val isRow = widthOf(labels) + 16.dp <= (maxWidth - UndoSize - 18.dp) / votes.size
        val buttons = @Composable { buttonModifier: Modifier ->
            votes.forEachIndexed { index, vote -> VoteButton(vote, labels[index], isIconAbove = isRow, { onVote(vote) }, buttonModifier) }
        }
        if (isRow) {
            Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onUndo, Modifier.size(UndoSize), enabled = canUndo, shape = MaterialTheme.shapes.medium) {
                    Icon(painterResource(TaktfahrplanIcons.Undo), stringResource(UiR.string.undo))
                }
                buttons(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = spacing) {
                buttons(Modifier.fillMaxWidth())
                UndoButton(onUndo, Modifier.fillMaxWidth(), enabled = canUndo)
            }
        }
    }
}

private val UndoSize = 48.dp

@Composable
private fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick, modifier.heightIn(min = UndoSize), enabled, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.Undo), contentDescription = null)
        Text(stringResource(UiR.string.undo), Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun VoteButton(vote: Vote, label: String, isIconAbove: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        // Not in the colour of the plan, because nothing is in it yet.
        colors = if (vote == Vote.Going) {
            ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary)
        } else {
            ButtonDefaults.buttonColors(scheme.surfaceContainerHigh, scheme.onSurface)
        },
        contentPadding = PaddingValues(8.dp),
    ) {
        val icon = @Composable { Icon(painterResource(vote.icon), contentDescription = null) }
        if (isIconAbove) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                icon()
                Text(label)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(label)
            }
        }
    }
}

@get:StringRes
internal val Vote.label: Int
    get() = when (this) {
        Vote.No -> R.string.shortlist_no
        Vote.Maybe -> R.string.shortlist_maybe
        Vote.Going -> R.string.shortlist_going
    }

internal val Vote.icon: Int
    get() = when (this) {
        Vote.No -> TaktfahrplanIcons.Close
        Vote.Maybe -> TaktfahrplanIcons.StarHalf
        Vote.Going -> TaktfahrplanIcons.StarFilled
    }

/** The end of a topic, with the way to the next one or back to the plan. */
@Composable
private fun Done(
    content: ShortlistUiState.Content,
    onSelectTopic: (Topic) -> Unit,
    onUndo: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(if (content.totalCount > 0) R.string.shortlist_done else R.string.shortlist_nothing_open)
    // Read out when it takes the place of the last card.
    Box(modifier.fillMaxSize().semantics { paneTitle = title }, contentAlignment = Alignment.Center) {
        EmptyState(TaktfahrplanIcons.Done, title, Modifier.verticalScroll(rememberScrollState())) {
            val next = content.nextTopic
            if (next != null) {
                val name = stringResource(R.string.shortlist_next, stringResource(topicName(next)))
                EmptyStateButton(name, { onSelectTopic(next) }, isMain = true)
            }
            EmptyStateButton(stringResource(R.string.shortlist_to_plan), dropUnlessResumed(block = onBack), isMain = next == null)
            if (content.canUndo) UndoButton(onUndo)
        }
    }
}
