package app.taktfahrplan.feature.plan.shortlist

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.canOnlyBeSeenLive
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.titleText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.weekdayTimeText
import app.taktfahrplan.core.ui.withStrongPlace
import app.taktfahrplan.feature.plan.R
import app.taktfahrplan.feature.plan.quotedTitles
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.taktfahrplan.core.ui.R as UiR

/** The part of its width a card has to be moved to count as a vote. */
private const val THRESHOLD = 0.33f

private const val MAX_TILT = 6f

/** The card to decide about. Swiping it to the right is a yes, to the left a no. */
@Composable
internal fun CardStack(
    card: ShortlistCard,
    colorMode: ColorMode,
    turn: Int,
    onVote: (SessionId, Vote) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = card,
        modifier = modifier,
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.95f) togetherWith
                fadeOut(motion.fastEffectsSpec()) using SizeTransform(clip = false)
        },
        contentKey = { it.session.id.value },
        label = "card",
    ) { shown ->
        SwipeableCard(
            card = shown,
            colorMode = colorMode,
            // The card on its way out has nothing to say any more.
            isActive = shown.session.id == card.session.id,
            turn = turn,
            onVote = { onVote(shown.session.id, it) },
            onOpen = { onOpenSession(shown.session.id) },
        )
    }
}

@Composable
private fun SwipeableCard(
    card: ShortlistCard,
    colorMode: ColorMode,
    isActive: Boolean,
    turn: Int,
    onVote: (Vote) -> Unit,
    onOpen: () -> Unit,
) {
    val swipe = rememberSwipe(onVote)
    // Undo and a vote that could not be stored bring back a card that is leaving, even before another one was there.
    LaunchedEffect(isActive, turn) { if (isActive) swipe.settle() }

    val title = card.session.title
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            // Every new card is read out as soon as it is there.
            .semantics { if (isActive) paneTitle = title }
            .then(if (isActive) Modifier.swipeable(swipe) else Modifier)
            .graphicsLayer {
                translationX = swipe.offset
                rotationZ = swipe.progress * MAX_TILT
            },
    ) {
        CardContent(card, colorMode, onOpen)
        // On the side that leaves the screen last.
        VoteBadge(swipe, Modifier.align(if (swipe.offset > 0) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight))
    }
}

@Composable
private fun rememberSwipe(onVote: (Vote) -> Unit): Swipe {
    val scope = rememberCoroutineScope()
    val motion by rememberUpdatedState(MaterialTheme.motionScheme)
    val currentOnVote by rememberUpdatedState(onVote)
    val swipe = remember(scope) { Swipe(scope, animation = { motion.defaultSpatialSpec() }, onVote = { currentOnVote(it) }) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(swipe.vote) {
        if (swipe.vote != null) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }
    return swipe
}

/** How far a card is moved and what that means. */
private class Swipe(
    private val scope: CoroutineScope,
    private val animation: () -> FiniteAnimationSpec<Float>,
    private val onVote: (Vote) -> Unit,
) {
    private val position = Animatable(0f)

    var width by mutableIntStateOf(0)

    val offset: Float
        get() = position.value

    /** From -1 for a clear no to 1 for a clear yes. */
    val progress: Float
        get() = if (width == 0) 0f else (offset / (width * THRESHOLD)).coerceIn(-1f, 1f)

    /** What letting go now would mean. */
    val vote: Vote? by derivedStateOf { voteOf(progress.toInt()) }

    fun moveBy(distance: Float) {
        scope.launch { position.snapTo(position.value + distance) }
    }

    /** Decides if the card is far enough or was flicked, unless it was on its way back to the middle. */
    fun release(velocity: Float, flickVelocity: Float) {
        val isFlick = abs(velocity) >= flickVelocity
        val decision = when {
            isFlick && velocity * offset < 0 -> null
            isFlick -> voteOf(velocity.sign.toInt())
            else -> vote
        }
        if (decision == null) {
            settle(velocity)
        } else {
            scope.launch { position.animateTo(width * FAR_OUT * if (decision == Vote.Going) 1 else -1, animation(), velocity) }
            onVote(decision)
        }
    }

    fun settle(velocity: Float = 0f) {
        scope.launch { position.animateTo(0f, animation(), velocity) }
    }

    private fun voteOf(direction: Int): Vote? = when (direction) {
        1 -> Vote.Going
        -1 -> Vote.No
        else -> null
    }
}

/** Out of sight, also while it is tilted. */
private const val FAR_OUT = 1.5f

/** Moves the card with the finger. The edges of the window belong to the back gesture. */
@Composable
private fun Modifier.swipeable(swipe: Swipe): Modifier {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val edges = WindowInsets.systemGestures
    val windowWidth = LocalWindowInfo.current.containerSize.width
    var left by remember { mutableFloatStateOf(0f) }
    return this
        .onSizeChanged { swipe.width = it.width }
        .onGloballyPositioned { left = it.positionInWindow().x }
        .pointerInput(swipe, edges, density, direction, windowWidth) {
            val velocity = VelocityTracker()
            var isFollowing = false
            detectDragGestures(
                orientationLock = Orientation.Horizontal,
                onDragStart = { down, _, _ ->
                    val x = left + down.position.x
                    isFollowing = x >= edges.getLeft(density, direction) && x <= windowWidth - edges.getRight(density, direction)
                    velocity.resetTracking()
                },
                onDragEnd = { if (isFollowing) swipe.release(velocity.calculateVelocity().x, FlickVelocity.toPx()) },
                // The system took over, for example for its back gesture. That is no vote.
                onDragCancel = { swipe.settle() },
            ) { change, amount ->
                if (isFollowing) {
                    velocity.addPointerInputChange(change)
                    change.consume()
                    swipe.moveBy(amount.x)
                }
            }
        }
}

/** Per second. */
private val FlickVelocity = 600.dp

/** Names the vote while the card is moved, and stands out as soon as it would count. */
@Composable
private fun VoteBadge(swipe: Swipe, modifier: Modifier = Modifier) {
    val leaning by remember(swipe) {
        derivedStateOf {
            when {
                swipe.offset > 0 -> Vote.Going
                swipe.offset < 0 -> Vote.No
                else -> null
            }
        }
    }
    val vote = leaning ?: return
    val scheme = MaterialTheme.colorScheme
    val plan = TaktfahrplanTheme.colors
    val (container, content) = when {
        swipe.vote == null -> scheme.surfaceContainerHigh to scheme.onSurface
        vote == Vote.Going -> plan.plan to plan.onPlan
        else -> scheme.primary to scheme.onPrimary
    }
    Surface(
        // The buttons say the same to the screen reader.
        modifier = modifier.padding(12.dp).graphicsLayer { alpha = abs(swipe.progress) }.clearAndSetSemantics {},
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(vote.icon), contentDescription = null)
            Text(stringResource(vote.label), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun CardContent(card: ShortlistCard, colorMode: ColorMode, onOpen: () -> Unit) {
    val session = card.session
    val colors = sessionColors(session, colorMode)
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.medium,
        color = colors.container,
        contentColor = colors.onContainer,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val category = listOfNotNull(stringResource(kindName(session.kind)), session.track?.let { stringResource(trackName(it)) })
            Fact(category.joinToString(SEPARATOR), sessionIcon(session.kind, session.track, colorMode), colors.onContainerVariant)
            Text(
                text = titleText(session.title, session.languages),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(
                        onClickLabel = stringResource(UiR.string.session_open),
                        role = Role.Button,
                        onClick = dropUnlessResumed(block = onOpen),
                    )
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (session.speakers.isNotEmpty()) Text(session.speakers.joinToString(), style = MaterialTheme.typography.titleSmall)
            Fact(timeRangeText(session.start, session.end), TaktfahrplanIcons.Schedule, colors.onContainerVariant)
            val place = placeText(card.room, session.locationText)
            Fact(withStrongPlace(place, place), TaktfahrplanIcons.Place, colors.onContainerVariant, Modifier.speaksPlace(place))
            if (session.recordingPlanned) {
                Fact(stringResource(UiR.string.session_recorded), TaktfahrplanIcons.Recording, colors.onContainerVariant)
            } else if (session.canOnlyBeSeenLive) {
                Fact(stringResource(UiR.string.session_not_recorded), TaktfahrplanIcons.NotRecorded, colors.onContainerVariant)
            }
            val (certain, possible) = card.overlaps
            if (certain.isNotEmpty()) {
                val text = stringResource(R.string.shortlist_overlaps, quotedTitles(certain.map { it.title }))
                Fact(text, TaktfahrplanIcons.Conflict, colors.onContainer, FontWeight.SemiBold)
            }
            if (possible.isNotEmpty()) {
                val text = stringResource(R.string.shortlist_overlaps_maybe, quotedTitles(possible.map { it.title }))
                Fact(text, TaktfahrplanIcons.Conflict, colors.onContainerVariant)
            }
            if (card.repeats.isNotEmpty()) {
                val times = card.repeats.take(MAX_REPEATS).map { weekdayTimeText(it) }.joinToString()
                Fact(stringResource(R.string.shortlist_repeats, times), TaktfahrplanIcons.Repeat, colors.onContainerVariant)
            }
            val isGerman = LocalLocale.current.language == "de"
            val about = if (isGerman) card.germanText else card.englishText
            if (about != null) Text(about, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private const val SEPARATOR = " · "
private const val MAX_REPEATS = 4

@Composable
private fun Fact(text: String, @DrawableRes icon: Int, color: Color, weight: FontWeight? = null) =
    Fact(AnnotatedString(text), icon, color, weight = weight)

@Composable
private fun Fact(
    text: AnnotatedString,
    @DrawableRes icon: Int,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Grows with the text and sits on its first line.
        val size = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
        Icon(painterResource(icon), contentDescription = null, Modifier.size(size), tint = color)
        Text(text, color = color, fontWeight = weight, style = MaterialTheme.typography.bodyMedium)
    }
}
