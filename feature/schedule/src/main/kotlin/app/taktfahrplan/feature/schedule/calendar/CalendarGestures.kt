package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.taktfahrplan.feature.schedule.calendar.CalendarZoomState.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.exp
import kotlin.math.sign

/** Movements this much steeper than wide, or the other way round, only go in that direction. */
private const val LOCK_RATIO = 1.8f

/** Which way a finger moves the calendar. */
internal enum class Direction {
    Free,
    Horizontal,
    Vertical,
    ;

    fun only(offset: Offset): Offset =
        Offset(if (this == Vertical) 0f else offset.x, if (this == Horizontal) 0f else offset.y)

    fun only(velocity: Velocity): Velocity =
        Velocity(if (this == Vertical) 0f else velocity.x, if (this == Horizontal) 0f else velocity.y)
}

/** A finger never moves exactly straight. The calendar should. */
internal fun directionOf(x: Float, y: Float): Direction = when {
    abs(y) > abs(x) * LOCK_RATIO -> Direction.Vertical
    abs(x) > abs(y) * LOCK_RATIO -> Direction.Horizontal
    else -> Direction.Free
}

/**
 * Everything fingers do to the calendar, except tapping and holding a session. One finger moves it, two zoom it.
 * A double tap between the sessions zooms in, and so does a single one while the sessions are too small to be hit.
 * A tap on a session never waits for a second one.
 */
internal class CalendarGestures(
    private val state: CalendarZoomState,
    private val scope: CoroutineScope,
    private val decay: DecayAnimationSpec<Float>,
    private val overscroll: OverscrollEffect,
    /** Lets the header of the screen move along. */
    private val nestedScroll: NestedScrollDispatcher,
) {
    private class Tap(val time: Long, val position: Offset)

    private var lastTap: Tap? = null

    /** Whether the hours still run after a finger has left. */
    private var isFlingingHours = false

    suspend fun PointerInputScope.detect() = awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val stopsFling = state.motion == Motion.Scroll && (isFlingingHours || !state.isArriving)
        state.touch()
        if (stopsFling) state.stop()
        val isSecond = lastTap?.let { isDoubleTap(it, down) } == true
        lastTap = null
        // What lies below the finger must not take these for a tap.
        if (stopsFling || state.showsBars) down.consume()

        state.isHeld = true
        val end = try {
            follow(down, zooms = isSecond && state.canZoomIn)
        } finally {
            state.isHeld = false
        }
        when (end) {
            End.Taken -> Unit
            End.Zoomed -> scope.launch { state.settle() }
            is End.Moved -> scope.launch { fling(end.velocity) }
            is End.Tapped -> when {
                stopsFling -> Unit
                state.showsBars -> zoomTo(ZoomLevel.Titles, down.position)
                isSecond && state.canZoomIn -> zoomTo(state.nextLevel(), down.position)
                else -> lastTap = Tap(end.time, down.position)
            }
        }
    }

    private fun AwaitPointerEventScope.isDoubleTap(first: Tap, down: PointerInputChange): Boolean {
        val distance = (down.position - first.position).getDistance()
        return down.uptimeMillis - first.time <= viewConfiguration.doubleTapTimeoutMillis && distance <= viewConfiguration.minimumTouchTargetSize.width.toPx()
    }

    private fun zoomTo(level: ZoomLevel, focus: Offset) {
        scope.launch { state.animateTo(level, focus) }
    }

    private sealed interface End {
        class Tapped(val time: Long) : End

        class Moved(val velocity: Velocity) : End

        data object Zoomed : End

        /** Something in the calendar reacted, or the system took over. */
        data object Taken : End
    }

    /** Moves and zooms the calendar until the last finger is up. With [zooms] a single finger zooms as well. */
    private suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, zooms: Boolean): End {
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, Offset.Zero) }
        var travelled = Offset.Zero
        var direction: Direction? = null
        var zoomed = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.all { !it.pressed }) {
                val up = event.changes.first()
                // The system took the finger away, for example to go back.
                val isCancelled = event.changes.none { it.changedToUp() }
                // A session or a header that reacts to the tap comes first.
                awaitPointerEvent(PointerEventPass.Main)
                val isTaken = up.isConsumed
                return when {
                    zoomed -> End.Zoomed
                    isCancelled -> if (direction == null) End.Taken else End.Moved(Velocity.Zero)
                    direction != null -> End.Moved(direction.only(tracker.calculateVelocity()))
                    isTaken || up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis -> End.Taken
                    else -> End.Tapped(up.uptimeMillis)
                }
            }
            if (event.changes.count { it.pressed } > 1) {
                if (!zoomed) state.startZoom()
                zoomed = true
                direction = Direction.Free
                pinch(event)
                event.changes.forEach { it.consume() }
                continue
            }
            // Children come first now, for example with a long press.
            awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.first { it.pressed }
            if (change.isConsumed && direction == null) return takenByChild()
            val delta = change.positionChange()
            travelled += delta
            tracker.addPosition(change.uptimeMillis, travelled)
            if (direction == null) {
                val distance = travelled.getDistance()
                if (distance <= viewConfiguration.touchSlop) continue
                if (zooms) state.startZoom() else state.stop()
                direction = directionOf(travelled.x, travelled.y)
                move(travelled * (1 - viewConfiguration.touchSlop / distance), direction, zooms, down.position)
            } else {
                move(delta, direction, zooms, down.position)
            }
            if (zooms) zoomed = true
            change.consume()
        }
    }

    private suspend fun AwaitPointerEventScope.takenByChild(): End {
        do {
            val event = awaitPointerEvent()
        } while (event.changes.any { it.pressed })
        return End.Taken
    }

    private fun pinch(event: PointerEvent) {
        val centroid = event.calculateCentroid(useCurrent = false)
        if (!centroid.isSpecified) return
        val factor = event.calculateZoom()
        if (factor > 0f) state.zoomBy(factor, centroid)
        state.scrollBy(-event.calculatePan())
    }

    private fun AwaitPointerEventScope.move(delta: Offset, direction: Direction, zooms: Boolean, focus: Offset) {
        if (zooms) state.zoomBy(exp(delta.y / ONE_FINGER_ZOOM.toPx()), focus) else drag(direction.only(delta))
    }

    private fun drag(delta: Offset) {
        val available = delta - nestedScroll.dispatchPreScroll(Offset(0f, delta.y), NestedScrollSource.UserInput)
        overscroll.applyToScroll(scrollable(available), NestedScrollSource.UserInput) { distance ->
            val moved = -state.scrollBy(-distance)
            nestedScroll.dispatchPostScroll(moved, distance - moved, NestedScrollSource.UserInput)
            moved
        }
    }

    /** Without the directions in which everything is in view anyway. */
    private fun scrollable(offset: Offset) =
        Offset(if (state.maxScrollX > 0) offset.x else 0f, if (state.maxScrollY > 0) offset.y else 0f)

    /** Continues with the [velocity] of a finger. */
    suspend fun fling(velocity: Velocity) = state.move(Motion.Scroll) {
        withContext(Physics) {
            val available = velocity - nestedScroll.dispatchPreFling(Velocity(0f, velocity.y))
            var left = available
            val usable = scrollable(Offset(available.x, available.y))
            overscroll.applyToFling(Velocity(usable.x, usable.y)) { own ->
                coroutineScope {
                    val x = async { flingX(own.x) }
                    val y = async { flingHours(own.y) }
                    left = Velocity(x.await(), y.await())
                }
                own - left
            }
            nestedScroll.dispatchPostFling(available - left, left)
        }
    }

    private suspend fun flingHours(velocity: Float): Float {
        isFlingingHours = true
        try {
            return flingFreely(velocity) { state.scrollBy(Offset(0f, it)).y }
        } finally {
            isFlingingHours = false
        }
    }

    /** Returns the velocity that is left at the end of the calendar. */
    private suspend fun flingX(velocity: Float): Float {
        val start = state.scrollX
        val natural = start + decay.calculateTargetValue(0f, -velocity)
        val isPastEnd = natural <= 0f || natural >= state.maxScrollX
        if (!state.snaps || isPastEnd && velocity != 0f) {
            return flingFreely(velocity) { state.scrollBy(Offset(it, 0f)).x }
        }
        val width = state.scale.columnWidth
        val distance = snappedColumn(natural / width, state.lastLeft) * width - start
        val exact = decay.velocityFor(distance)
        // Arrives at the column with nearly the velocity of the finger. If that is too different, a spring looks better.
        val runsOut = exact.sign == -velocity.sign && exact.absoluteValue in velocity.absoluteValue * 0.6f..velocity.absoluteValue * 1.6f
        state.arriveAt(start + distance) {
            if (runsOut) flingFreely(-exact) { state.scrollBy(Offset(it, 0f)).x }
            state.snapToColumn(start + distance, if (state.scrollX == start) -velocity else 0f)
        }
        return 0f
    }

    /** Lets [velocity] fade out while [scrollBy] moves the calendar. Returns what is left where the calendar ends. */
    private suspend fun flingFreely(velocity: Float, scrollBy: (Float) -> Float): Float {
        if (velocity == 0f) return 0f
        var done = 0f
        var left = 0f
        AnimationState(initialValue = 0f, initialVelocity = -velocity).animateDecay(decay) {
            val step = value - done
            done = value
            if (abs(step - scrollBy(step)) > END_TOLERANCE) {
                left = -this.velocity
                cancelAnimation()
            }
        }
        return left
    }

    private companion object {
        val ONE_FINGER_ZOOM = 120.dp

        /** In pixels. */
        const val END_TOLERANCE = 0.5f
    }

    /** A fling belongs to the finger and is not an animation that people turn off, as in every other list. */
    private object Physics : MotionDurationScale {
        override val scaleFactor: Float
            get() = 1f
    }
}

/** The velocity with which a fling ends after [distance]. */
internal fun DecayAnimationSpec<Float>.velocityFor(distance: Float): Float {
    var low = 0f
    var high = HIGHEST_VELOCITY
    repeat(BISECTIONS) {
        val middle = (low + high) / 2
        if (calculateTargetValue(0f, middle) < distance.absoluteValue) low = middle else high = middle
    }
    return high * distance.sign
}

private const val HIGHEST_VELOCITY = 100_000f
private const val BISECTIONS = 24
