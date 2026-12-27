package app.taktfahrplan.feature.plan.shortlist

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
    onShowSkipped: () -> Unit,
    onFailureShown: (PickChange.Failed) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onBack: () -> Unit,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? ShortlistUiState.Content
    Scaffold(
        modifier = modifier,
        topBar = {
            // A card that is swiped up goes behind it.
            Column(Modifier.background(MaterialTheme.colorScheme.background)) {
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
            // Only failures. What was stored shows in the next card, and undo is always below the answers.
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
            Done(content, onSelectTopic, onUndo, onShowSkipped, onOpenPlan, Modifier.padding(padding))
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
 * The answers as buttons, for everyone who does not swipe, below each other if the labels need the room. Undo and skip
 * are quieter and in reach of the same thumb.
 */
@Composable
private fun VoteBar(onVote: (Vote) -> Unit, canUndo: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val votes = Vote.entries - Vote.Skip
    val labels = votes.map { stringResource(it.label) }
    val undo = stringResource(UiR.string.undo)
    val skip = stringResource(Vote.Skip.label)
    BoxWithConstraints(modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        val spacing = Arrangement.spacedBy(6.dp)
        val isRow = widthOf(labels) + 16.dp <= (maxWidth - 12.dp) / votes.size
        val hasLabels = widthOf(listOf(undo, skip)) + QuietButtonExtra <= maxWidth / 2
        val buttons = @Composable { buttonModifier: Modifier ->
            votes.forEachIndexed { index, vote -> VoteButton(vote, labels[index], isIconAbove = isRow, { onVote(vote) }, buttonModifier) }
        }
        Column {
            if (isRow) {
                Row(horizontalArrangement = spacing) { buttons(Modifier.weight(1f)) }
            } else {
                Column(verticalArrangement = spacing) { buttons(Modifier.fillMaxWidth()) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                QuietButton(undo, TaktfahrplanIcons.Undo, onUndo, enabled = canUndo, hasLabel = hasLabels)
                QuietButton(skip, Vote.Skip.icon, { onVote(Vote.Skip) }, hasLabel = hasLabels)
            }
        }
    }
}

/** What a [QuietButton] needs beside its label. */
private val QuietButtonExtra = 56.dp

@Composable
private fun QuietButton(
    label: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    hasLabel: Boolean = true,
) {
    val shape = MaterialTheme.shapes.medium
    if (hasLabel) {
        TextButton(onClick, Modifier.heightIn(min = 48.dp), enabled, shape, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(painterResource(icon), contentDescription = null)
            Text(label, Modifier.padding(start = 8.dp))
        }
    } else {
        IconButton(onClick, Modifier.size(48.dp), enabled, shape = shape) { Icon(painterResource(icon), label) }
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
        Vote.Skip -> R.string.shortlist_skip
    }

internal val Vote.icon: Int
    get() = when (this) {
        Vote.No -> TaktfahrplanIcons.Close
        Vote.Maybe -> TaktfahrplanIcons.StarHalf
        Vote.Going -> TaktfahrplanIcons.StarFilled
        Vote.Skip -> TaktfahrplanIcons.Skip
    }

/** The end of a topic, with the way to the next one or back to the plan, and first to what was skipped. */
@Composable
private fun Done(
    content: ShortlistUiState.Content,
    onSelectTopic: (Topic) -> Unit,
    onUndo: () -> Unit,
    onShowSkipped: () -> Unit,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skippedCount = content.skipped.size
    val title = when {
        skippedCount > 0 -> pluralStringResource(R.plurals.shortlist_only_skipped, skippedCount, skippedCount)
        content.totalCount > 0 -> stringResource(R.string.shortlist_done)
        else -> stringResource(R.string.shortlist_nothing_open)
    }
    val icon = if (skippedCount > 0) Vote.Skip.icon else TaktfahrplanIcons.Done
    // Read out when it takes the place of the last card.
    Box(modifier.fillMaxSize().semantics { paneTitle = title }, contentAlignment = Alignment.Center) {
        EmptyState(icon, title, Modifier.verticalScroll(rememberScrollState())) {
            if (skippedCount > 0) EmptyStateButton(stringResource(R.string.shortlist_again), onShowSkipped, isMain = true)
            val next = content.nextTopic
            if (next != null) {
                val name = stringResource(R.string.shortlist_next, stringResource(topicName(next)))
                EmptyStateButton(name, { onSelectTopic(next) }, isMain = skippedCount == 0)
            }
            val isMain = next == null && skippedCount == 0
            EmptyStateButton(stringResource(R.string.shortlist_to_plan), dropUnlessResumed(block = onOpenPlan), isMain = isMain)
            if (content.canUndo) QuietButton(stringResource(UiR.string.undo), TaktfahrplanIcons.Undo, onUndo)
        }
    }
}
