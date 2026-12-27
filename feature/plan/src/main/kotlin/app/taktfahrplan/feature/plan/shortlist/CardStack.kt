package app.taktfahrplan.feature.plan.shortlist

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.taktfahrplan.core.ui.R as UiR

/** The part of its width a card has to be moved to count as a vote. */
private const val THRESHOLD = 0.33f

private const val MAX_TILT = 6f

/** The card to decide about. Swiping it to the right is a yes, to the left a no, and up leaves it for later. */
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
    val scroll = rememberScrollState()
    // Undo and a vote that could not be stored bring back a card that is leaving, even before another one was there.
    LaunchedEffect(isActive, turn) { if (isActive) swipe.settle() }

    val title = card.session.title
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            // Every new card is read out as soon as it is there.
            .semantics { if (isActive) paneTitle = title }
            .then(if (isActive) Modifier.swipeable(swipe).liftable(swipe, isAtItsEnd = { !scroll.canScrollForward }) else Modifier)
            .graphicsLayer {
                translationX = swipe.offset.x
                translationY = swipe.offset.y
                rotationZ = swipe.tilt * MAX_TILT
            },
    ) {
        CardContent(card, colorMode, scroll, onVote, onOpen)
        // On the side that leaves the screen last.
        val side = when (swipe.leaning) {
            Vote.Going -> AbsoluteAlignment.TopLeft
            Vote.Skip -> Alignment.BottomCenter
            else -> AbsoluteAlignment.TopRight
        }
        VoteBadge(swipe, Modifier.align(side))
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
    private val animation: () -> FiniteAnimationSpec<Offset>,
    private val onVote: (Vote) -> Unit,
) {
    private val position = Animatable(Offset.Zero, Offset.VectorConverter)

    var size by mutableStateOf(IntSize.Zero)

    val offset: Offset
        get() = position.value

    /** From -1 for a clear no to 1 for a clear yes. */
    val tilt: Float
        get() = shareOf(offset.x)

    /** How much of the way to a vote the card is moved, from 0 to 1. */
    val progress: Float
        get() = maxOf(abs(tilt), -shareOf(offset.y))

    /** Where the card is moved to, however little. */
    val leaning: Vote? by derivedStateOf { voteTowards(offset) }

    /** What letting go now would mean. */
    val vote: Vote? by derivedStateOf { leaning.takeIf { progress == 1f } }

    /** The same distance counts in every direction. */
    private fun shareOf(distance: Float) = if (size.width == 0) 0f else (distance / (size.width * THRESHOLD)).coerceIn(-1f, 1f)

    /** Up, but not further down than its place. */
    fun moveBy(distance: Offset) {
        scope.launch {
            val (x, y) = position.value + distance
            position.snapTo(Offset(x, y.coerceAtMost(0f)))
        }
    }

    /**
     * Decides if the card is far enough or was flicked, unless it was on its way back to the middle. The [velocity] is the
     * one along the direction that the finger took.
     */
    fun release(velocity: Offset, flickVelocity: Float) {
        val isFlick = velocity.getDistance() >= flickVelocity
        val decision = when {
            isFlick && velocity.x * offset.x + velocity.y * offset.y < 0 -> null
            isFlick -> voteTowards(velocity)
            else -> vote
        }
        if (decision == null) {
            settle(velocity)
        } else {
            val target = when (decision) {
                Vote.Going -> Offset(size.width * FAR_OUT, 0f)
                Vote.Skip -> Offset(0f, -size.height * FAR_OUT)
                else -> Offset(-size.width * FAR_OUT, 0f)
            }
            scope.launch { position.animateTo(target, animation(), velocity) }
            onVote(decision)
        }
    }

    fun settle(velocity: Offset = Offset.Zero) {
        scope.launch { position.animateTo(Offset.Zero, animation(), velocity) }
    }

    private fun voteTowards(way: Offset): Vote? = when {
        -way.y > abs(way.x) -> Vote.Skip
        way.x > 0 -> Vote.Going
        way.x < 0 -> Vote.No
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
        .onSizeChanged { swipe.size = it }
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
                onDragEnd = { if (isFollowing) swipe.release(Offset(velocity.calculateVelocity().x, 0f), FlickVelocity.toPx()) },
                // The system took over, for example for its back gesture. That is no vote.
                onDragCancel = { swipe.settle() },
            ) { change, amount ->
                if (isFollowing) {
                    velocity.addPointerInputChange(change)
                    change.consume()
                    swipe.moveBy(amount.copy(y = 0f))
                }
            }
        }
}

/**
 * Lifts the card with a finger that goes up. The text of the card scrolls the same way, so this only takes a finger that
 * comes down when the text [is at its end][isAtItsEnd], and takes it before the text can.
 */
private fun Modifier.liftable(swipe: Swipe, isAtItsEnd: () -> Boolean): Modifier = pointerInput(swipe) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!isAtItsEnd()) return@awaitEachGesture
        val velocity = VelocityTracker()
        var isLifting = false
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id } ?: break
            if (!change.pressed) {
                when {
                    !isLifting -> Unit
                    // The system took over.
                    change.isConsumed -> swipe.settle()
                    else -> {
                        change.consume()
                        swipe.release(Offset(0f, velocity.calculateVelocity().y), FlickVelocity.toPx())
                    }
                }
                return@awaitEachGesture
            }
            velocity.addPointerInputChange(change)
            val (x, y) = change.position - down.position
            if (!isLifting) {
                if (maxOf(abs(x), abs(y)) <= viewConfiguration.touchSlop) continue
                if (-y <= abs(x)) return@awaitEachGesture
                isLifting = true
            }
            swipe.moveBy(Offset(0f, change.positionChange().y))
            change.consume()
        }
        if (isLifting) swipe.settle()
    }
}

/** Per second. */
private val FlickVelocity = 600.dp

/** Names the vote while the card is moved, and stands out as soon as it would count. */
@Composable
private fun VoteBadge(swipe: Swipe, modifier: Modifier = Modifier) {
    val vote = swipe.leaning ?: return
    val scheme = MaterialTheme.colorScheme
    val plan = TaktfahrplanTheme.colors
    val (container, content) = when {
        swipe.vote == null -> scheme.surfaceContainerHigh to scheme.onSurface
        vote == Vote.Going -> plan.plan to plan.onPlan
        else -> scheme.primary to scheme.onPrimary
    }
    Surface(
        // The buttons say the same to the screen reader.
        modifier = modifier.padding(12.dp).graphicsLayer { alpha = swipe.progress }.clearAndSetSemantics {},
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
private fun CardContent(card: ShortlistCard, colorMode: ColorMode, scroll: ScrollState, onVote: (Vote) -> Unit, onOpen: () -> Unit) {
    val session = card.session
    val votes = Vote.entries.map { vote ->
        CustomAccessibilityAction(stringResource(vote.label)) {
            onVote(vote)
            true
        }
    }
    val colors = sessionColors(session, colorMode)
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.medium,
        color = colors.container,
        contentColor = colors.onContainer,
    ) {
        Column(
            modifier = Modifier.verticalScroll(scroll).padding(16.dp),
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
                    .semantics { customActions = votes }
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
