package app.taktfahrplan.core.ui

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Lets the visitor swipe [content] to the right for [PickState.Going] and to the left for [PickState.Maybe]. It always
 * springs back. Behind it stands what the swipe does. Unless [enabled] it stays where it is.
 *
 * With [nudge] it moves aside by itself once to show both, and calls [onNudged].
 */
@Composable
internal fun SwipeToPick(
    pick: PickState?,
    enabled: Boolean,
    onSetPick: (PickState) -> Unit,
    nudge: Boolean,
    onNudged: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val motion by rememberUpdatedState(MaterialTheme.motionScheme)
    val swipe = remember(scope) { RowSwipe(scope) { motion.defaultSpatialSpec() } }
    val currentPick by rememberUpdatedState(pick)
    val currentOnSetPick by rememberUpdatedState(onSetPick)
    val currentOnNudged by rememberUpdatedState(onNudged)
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(swipe.reached) {
        // Without a change there is nothing to feel.
        if (swipe.reached != null && swipe.reached != currentPick) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }
    LaunchedEffect(nudge, swipe.isGrabbed) {
        if (nudge) {
            // Whoever swipes needs no hint.
            if (!swipe.isGrabbed) swipe.nudge()
            currentOnNudged()
        }
    }
    val gesture = Modifier.swipeable(swipe, enabled) { if (it != currentPick) currentOnSetPick(it) }
    Box(modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).then(gesture)) {
        val side = swipe.side
        if (side != null) SwipeAction(side, isSet = side == pick, swipe)
        Box(Modifier.graphicsLayer { translationX = swipe.offset }) { content() }
    }
}

/** How far a row is moved and what that means. */
private class RowSwipe(private val scope: CoroutineScope, private val animation: () -> FiniteAnimationSpec<Float>) {
    private val position = Animatable(0f)

    /** Where the finger would have the row, which resists behind the threshold. */
    private var pulled = 0f

    /** How far the row has to go. As far as it takes to read what is behind it. */
    var threshold by mutableFloatStateOf(0f)

    /** What the side behind the row stands for, or `null` while the row is in its place. */
    var side by mutableStateOf<PickState?>(null)
        private set

    /** Whether the visitor has ever moved the row. */
    var isGrabbed by mutableStateOf(false)
        private set

    val offset: Float
        get() = position.value

    /** What letting go now would choose. */
    val reached: PickState? by derivedStateOf { side.takeIf { threshold > 0 && offset * it.direction >= threshold } }

    fun grab() {
        isGrabbed = true
        pulled = offset
    }

    fun moveBy(distance: Float) {
        pulled += distance
        side = if (pulled < 0) PickState.Maybe else PickState.Going
        val beyond = (abs(pulled) - threshold).coerceAtLeast(0f)
        val resisted = if (threshold > 0) pulled - pulled.sign * beyond * (1 - RESISTANCE) else pulled
        scope.launch { position.snapTo(resisted) }
    }

    fun settle() {
        scope.launch {
            position.animateTo(0f, animation())
            side = null
        }
    }

    /** Shows what is behind the row, first on one side, then on the other. */
    suspend fun nudge() {
        delay(NUDGE_PAUSE_MILLIS)
        for (shown in listOf(PickState.Going, PickState.Maybe)) {
            side = shown
            // The next frame knows the width of what is behind.
            repeat(2) { withFrameNanos {} }
            position.animateTo(threshold * NUDGE_REACH * shown.direction, animation())
            delay(NUDGE_PAUSE_MILLIS)
            position.animateTo(0f, animation())
        }
        side = null
    }

    private val PickState?.direction: Int
        get() = if (this == PickState.Maybe) -1 else 1

    private companion object {
        const val RESISTANCE = 0.25f
        const val NUDGE_REACH = 0.85f
        const val NUDGE_PAUSE_MILLIS = 700L
    }
}

/**
 * Moves the row with the finger. The edges of the window belong to the back gesture. Unless [enabled] the row does not
 * move, but the swipe is no tap either.
 */
@Composable
private fun Modifier.swipeable(swipe: RowSwipe, enabled: Boolean, onReach: (PickState) -> Unit): Modifier {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val edges = WindowInsets.systemGestures
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val currentOnReach by rememberUpdatedState(onReach)
    val currentEnabled by rememberUpdatedState(enabled)
    val row = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onPlaced { row[0] = it }
        .pointerInput(swipe, edges, density, direction, windowWidth) {
            var isFollowing = false
            detectDragGestures(
                orientationLock = Orientation.Horizontal,
                onDragStart = { down, _, _ ->
                    val left = row[0]?.takeIf { it.isAttached }?.positionInWindow()?.x ?: 0f
                    val x = left + down.position.x
                    isFollowing = currentEnabled && x >= edges.getLeft(density, direction) &&
                        x <= windowWidth - edges.getRight(density, direction)
                    if (isFollowing) swipe.grab()
                },
                onDragEnd = {
                    if (isFollowing) {
                        swipe.reached?.let(currentOnReach)
                        swipe.settle()
                    }
                },
                // The system took over, for example for its back gesture. That is no choice.
                onDragCancel = { swipe.settle() },
            ) { change, amount ->
                if (isFollowing) {
                    change.consume()
                    swipe.moveBy(amount.x)
                }
            }
        }
}

/** Names what the swipe does, and stands out as soon as letting go would do it. */
@Composable
private fun BoxScope.SwipeAction(side: PickState, isSet: Boolean, swipe: RowSwipe) {
    val scheme = MaterialTheme.colorScheme
    val colors = TaktfahrplanTheme.colors
    val counts = swipe.reached == side && !isSet
    val fillsUp = counts && side == PickState.Going
    val container by animateColorAsState(
        targetValue = if (fillsUp) colors.plan else if (counts) scheme.surface else scheme.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "action",
    )
    Surface(
        modifier = Modifier.matchParentSize(),
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = if (fillsUp) colors.onPlan else scheme.onSurface,
        border = BorderStroke(2.dp, colors.planOutline).takeIf { counts && !fillsUp },
    ) {
        Box {
            Column(
                modifier = Modifier
                    .align(if (side == PickState.Going) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                    .onSizeChanged { swipe.threshold = it.width.toFloat() }
                    .widthIn(min = 80.dp)
                    .padding(horizontal = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The empty star fills when the swipe counts.
                Icon(painterResource(pickIcon(side.takeIf { counts || isSet })), contentDescription = null)
                Text(
                    text = stringResource(actionName(side, isSet)),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@StringRes
private fun actionName(side: PickState, isSet: Boolean): Int = when {
    !isSet -> pickName(side)
    side == PickState.Going -> R.string.pick_already_going
    else -> R.string.pick_already_maybe
}
