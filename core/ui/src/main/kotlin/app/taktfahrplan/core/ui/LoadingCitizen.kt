package app.taktfahrplan.core.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.toPath
import kotlin.math.PI
import kotlin.math.sin

/** The size of a [LoadingCitizen], the same as that of the loading indicator of Material. */
public val LoadingCitizenSize: DpSize = DpSize(48.dp, 48.dp)

/**
 * One of the four friends in the style guide of the 40C3 (CC0), with the measures of the drawing there. The colours are
 * from the same place. Its yellow is left out, because here it stands for the visitor's own plan.
 */
private class Friend(
    val shape: RoundedPolygon,
    val color: Color,
    /** How far the eyes are above the middle. */
    val gaze: Float = 0f,
)

private val rounding = CornerRounding(3f)

private val friends = listOf(
    Friend(RoundedPolygon(floatArrayOf(43f, 0f, 0f, 43f, -43f, 0f, 0f, -43f), rounding), Color(0xFF75B54B)),
    Friend(RoundedPolygon.circle(radius = 44f), Color(0xFF13AEA3), gaze = 18f),
    Friend(RoundedPolygon(floatArrayOf(40f, 40f, -40f, 40f, -40f, -40f, 40f, -40f), rounding), Color(0xFFEB5D9D)),
    Friend(RoundedPolygon(floatArrayOf(28f, 38f, -38f, 0f, 28f, -38f), rounding), Color(0xFFF28931)),
)

private val Night = Color(0xFF031202)

private const val EYE_RADIUS = 7.5f
private const val EYE_DISTANCE = 11f

/** The width of the whole drawing in the measures of the friends. */
private const val DRAWING = 140f

/** The first part of each step, in which a friend stands still. Some of them blink then. */
private const val REST = 0.35f
private const val STEP_MILLIS = 900

/** The friends turn into each other for as long as something loads. It starts where [LoadingCitizen] is at `1`. */
@Composable
internal fun LoadingCitizens(modifier: Modifier = Modifier) {
    val progress by rememberInfiniteTransition().animateFloat(
        initialValue = 1f,
        targetValue = 1f + friends.size,
        animationSpec = infiniteRepeatable(tween(STEP_MILLIS * friends.size, easing = LinearEasing)),
    )
    LoadingCitizen({ progress }, modifier)
}

/** Draws the friend at this [progress]. The whole numbers are the friends, and between them one turns into the next. */
@Composable
public fun LoadingCitizen(progress: () -> Float, modifier: Modifier = Modifier) {
    val morphs = remember { friends.indices.map { Morph(friends[it].shape, friends[(it + 1) % friends.size].shape) } }
    val path = remember { android.graphics.Path() }
    Canvas(modifier.size(LoadingCitizenSize)) {
        val index = progress().toInt()
        val step = progress() - index
        val from = friends[index % friends.size]
        val to = friends[(index + 1) % friends.size]
        val turned = FastOutSlowInEasing.transform(((step - REST) / (1 - REST)).coerceIn(0f, 1f))
        val blinks = index % 2 == 1 && step < REST

        drawCircle(Night)
        withTransform({
            translate(size.width / 2, size.height / 2)
            scale(size.width / DRAWING, size.height / DRAWING, Offset.Zero)
        }) {
            // Half a turn changes only the triangle, which has to arrive the right way round.
            val angle = if (to == friends.last()) 180f * (turned - 1) else 180f * turned
            withTransform({ rotate(angle, Offset.Zero) }) {
                val body = morphs[index % friends.size].toPath(turned, path).asComposePath()
                drawPath(body, lerp(from.color, to.color, turned))
            }
            drawEyes(gaze = lerp(from.gaze, to.gaze, turned), openness = if (blinks) 1 - sin(PI.toFloat() * step / REST) else 1f)
        }
    }
}

private fun DrawScope.drawEyes(gaze: Float, openness: Float) {
    val height = EYE_RADIUS * openness.coerceAtLeast(0.12f)
    listOf(-EYE_DISTANCE, EYE_DISTANCE).forEach { x ->
        drawOval(Night, Offset(x - EYE_RADIUS, -gaze - height), Size(EYE_RADIUS * 2, height * 2))
    }
}
