package app.taktfahrplan.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.navigationevent.NavigationEvent
import app.taktfahrplan.core.designsystem.hasMotion

private typealias ScreenChange = AnimatedContentTransitionScope<Scene<NavKey>>

@Composable
internal fun rememberScreenMotion(): ScreenMotion {
    val scheme = MaterialTheme.motionScheme
    val hasMotion = hasMotion()
    return remember(scheme, hasMotion) { ScreenMotion(scheme, hasMotion) }
}

/**
 * How one screen follows another. Destinations of the bar fade into each other and move a little, the way they lie in
 * the bar. Everything opened from a screen comes in over it from the side, and leaves the same way.
 */
internal class ScreenMotion(scheme: MotionScheme, hasMotion: Boolean) {
    private val animated = Specs(
        move = scheme.defaultSpatialSpec(),
        // The spatial springs of the scheme overshoot, which would show a gap at the edge.
        cover = scheme.slowEffectsSpec(),
        appear = scheme.defaultEffectsSpec(),
        vanish = scheme.fastEffectsSpec(),
    )

    /** Follows the finger evenly. A spring has nearly arrived after a quarter of its time, and so of the gesture. */
    private val dragged = Specs(move = linear(), cover = linear(), appear = linear(), vanish = linear())

    val open: ScreenChange.() -> ContentTransform = {
        if (staysInDestination) push(animated) else switch(animated)
    }

    val close: ScreenChange.() -> ContentTransform = {
        if (staysInDestination) pop(animated, SlideDirection.End, fadeIn(animated.appear)) else switch(animated)
    }

    /** The screen goes away from the edge that the finger came from. */
    val closeByGesture: ScreenChange.(edge: @NavigationEvent.SwipeEdge Int) -> ContentTransform = { edge ->
        val towards = when (edge) {
            NavigationEvent.EDGE_LEFT -> SlideDirection.Right
            NavigationEvent.EDGE_RIGHT -> SlideDirection.Left
            else -> SlideDirection.End
        }
        when {
            // Everything else has no duration then, but this would still follow the finger.
            !hasMotion -> EnterTransition.None togetherWith ExitTransition.None
            // The screen below is what the gesture shows, so it is there from the start.
            staysInDestination -> pop(dragged, towards, EnterTransition.None)
            else -> switch(dragged)
        }
    }

    private fun ScreenChange.push(specs: Specs): ContentTransform =
        slideIntoContainer(SlideDirection.Start, specs.cover) togetherWith
            slideOutOfContainer(SlideDirection.Start, specs.cover) { it / PARALLAX } + fadeOut(specs.vanish)

    private fun ScreenChange.pop(specs: Specs, towards: SlideDirection, appear: EnterTransition): ContentTransform =
        slideIntoContainer(towards, specs.cover) { it / PARALLAX } + appear togetherWith
            slideOutOfContainer(towards, specs.cover)

    private fun ScreenChange.switch(specs: Specs): ContentTransform {
        val towards = if (targetState.destination > initialState.destination) SlideDirection.Start else SlideDirection.End
        return slideIntoContainer(towards, specs.move) { it / SWITCH_FRACTION } + fadeIn(specs.appear) togetherWith
            slideOutOfContainer(towards, specs.move) { it / SWITCH_FRACTION } + fadeOut(specs.vanish)
    }

    private val ScreenChange.staysInDestination get() = initialState.destination == targetState.destination

    private class Specs(
        val move: FiniteAnimationSpec<IntOffset>,
        /** For a whole width. */
        val cover: FiniteAnimationSpec<IntOffset>,
        val appear: FiniteAnimationSpec<Float>,
        val vanish: FiniteAnimationSpec<Float>,
    )
}

private fun <T> linear(): FiniteAnimationSpec<T> = tween(DRAG_SETTLE_MILLIS, easing = LinearEasing)

/** The screen below moves by this part of the width, while the one above moves all the way. */
private const val PARALLAX = 4

/** Destinations of the bar move by this part of the width. */
private const val SWITCH_FRACTION = 12

/** For the whole way. After the finger has left, the rest of it takes the rest of this time. */
private const val DRAG_SETTLE_MILLIS = 300
