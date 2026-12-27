package app.taktfahrplan.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource

/** The icon of [destination], which fills while the visitor is there. It pops once when they go there. */
@Composable
internal fun TopLevelIcon(destination: TopLevelDestination, isSelected: Boolean, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1f) }
    val wasSelected = remember { booleanArrayOf(isSelected) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(isSelected) {
        val isNew = isSelected && !wasSelected[0]
        wasSelected[0] = isSelected
        scale.animateTo(1f, spring, initialVelocity = if (isNew) POP_VELOCITY else scale.velocity)
    }
    val fill = animateFloatAsState(if (isSelected) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "fill")
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(modifier),
    ) {
        Icon(painterResource(destination.icon), contentDescription = null, Modifier.graphicsLayer { alpha = 1f - fill.value })
        Icon(painterResource(destination.selectedIcon), contentDescription = null, Modifier.graphicsLayer { alpha = fill.value })
    }
}

/** In sizes of the icon per second. The spring stops it at about a sixth above its size. */
private const val POP_VELOCITY = 9f
