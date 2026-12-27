package app.taktfahrplan.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.defaultPredictivePopTransitionSpec
import androidx.navigationevent.NavigationEvent

private typealias ScreenChange = AnimatedContentTransitionScope<Scene<NavKey>>

@Composable
internal fun rememberScreenMotion(): ScreenMotion {
    val scheme = MaterialTheme.motionScheme
    return remember(scheme) { ScreenMotion(scheme, gesture = defaultPredictivePopTransitionSpec()) }
}

/**
 * How one screen follows another. Destinations of the bar fade into each other and move a little, the way they lie in
 * the bar. Everything opened from a screen comes in over it from the side, and leaves the same way.
 */
internal class ScreenMotion(
    scheme: MotionScheme,
    private val gesture: ScreenChange.(edge: @NavigationEvent.SwipeEdge Int) -> ContentTransform,
) {
    private val move = scheme.defaultSpatialSpec<IntOffset>()

    /** For a whole width. The spatial springs of the scheme overshoot, which would show a gap at the edge. */
    private val cover = scheme.slowEffectsSpec<IntOffset>()
    private val appear = scheme.defaultEffectsSpec<Float>()
    private val vanish = scheme.fastEffectsSpec<Float>()

    val open: ScreenChange.() -> ContentTransform = {
        if (staysInDestination) push() else switch()
    }

    val close: ScreenChange.() -> ContentTransform = {
        if (staysInDestination) pop() else switch()
    }

    val closeByGesture: ScreenChange.(edge: @NavigationEvent.SwipeEdge Int) -> ContentTransform = { edge ->
        if (staysInDestination) gesture(edge) else switch()
    }

    private fun ScreenChange.push(): ContentTransform =
        slideIntoContainer(SlideDirection.Start, cover) togetherWith
            slideOutOfContainer(SlideDirection.Start, cover) { it / PARALLAX } + fadeOut(vanish)

    private fun ScreenChange.pop(): ContentTransform =
        slideIntoContainer(SlideDirection.End, cover) { it / PARALLAX } + fadeIn(appear) togetherWith
            slideOutOfContainer(SlideDirection.End, cover)

    private fun ScreenChange.switch(): ContentTransform {
        val towards = if (targetState.destination > initialState.destination) SlideDirection.Start else SlideDirection.End
        return slideIntoContainer(towards, move) { it / SWITCH_FRACTION } + fadeIn(appear) togetherWith
            slideOutOfContainer(towards, move) { it / SWITCH_FRACTION } + fadeOut(vanish)
    }

    private val ScreenChange.staysInDestination get() = initialState.destination == targetState.destination
}

/** The screen below moves by this part of the width, while the one above moves all the way. */
private const val PARALLAX = 4

/** Destinations of the bar move by this part of the width. */
private const val SWITCH_FRACTION = 12
