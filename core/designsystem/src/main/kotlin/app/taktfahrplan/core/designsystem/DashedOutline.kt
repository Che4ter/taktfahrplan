package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private val OutlineWidth = 2.dp
private val Dash = 5.dp
private val DashGap = 3.dp

/** The outline of what is only to be watched later, inside the edge and with corners of [radius]. */
public fun DrawScope.drawDashedOutline(color: Color, radius: Float, alpha: Float = 1f) {
    val stroke = OutlineWidth.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius((radius - stroke / 2).coerceAtLeast(0f)),
        alpha = alpha,
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(Dash.toPx(), DashGap.toPx()))),
    )
}

/** The same around a button of this [shape]. */
public fun Modifier.dashedOutline(color: Color, shape: CornerBasedShape): Modifier = drawWithContent {
    drawContent()
    drawDashedOutline(color, shape.topStart.toPx(size, this))
}
