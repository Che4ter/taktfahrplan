package app.taktfahrplan.feature.widget

import android.content.Context
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.color.ColorProvider
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.taktfahrplan.core.designsystem.TaktfahrplanPalette
import app.taktfahrplan.core.model.Appearance
import androidx.compose.ui.text.TextStyle as ComposeTextStyle

/**
 * The colours of the widget. The launcher draws it and knows only whether the system is dark, so an [appearance] that the
 * visitor chose for the app is fixed here. Otherwise both sets go along, and the launcher switches by itself.
 */
internal class WidgetColors(private val appearance: Appearance) {
    val plan = pick { it.colors.plan }
    val onPlan = pick { it.colors.onPlan }
    val onPlanVariant = pick { it.colors.onPlanVariant }
    val planOutline = pick { it.colors.planOutline }
    val background = pick { it.scheme.background }
    val card = pick { it.scheme.surfaceContainer }
    val text = pick { it.scheme.onBackground }
    val textVariant = pick { it.scheme.onSurfaceVariant }
    val button = pick { it.scheme.secondaryContainer }
    val onButton = pick { it.scheme.onSecondaryContainer }

    private fun pick(color: (TaktfahrplanPalette) -> Color): ColorProvider {
        val light = color(TaktfahrplanPalette.Light)
        val dark = color(TaktfahrplanPalette.Dark)
        return when (appearance) {
            Appearance.System -> ColorProvider(day = light, night = dark)
            Appearance.Light -> ColorProvider(light)
            Appearance.Dark -> ColorProvider(dark)
        }
    }
}

/** This style of the app as the widget can draw it. The launcher has only three weights. */
internal fun ComposeTextStyle.inWidget(color: ColorProvider, align: TextAlign? = null) = TextStyle(
    color = color,
    fontSize = fontSize,
    fontWeight = when {
        (fontWeight?.weight ?: 400) >= 700 -> FontWeight.Bold
        (fontWeight?.weight ?: 400) >= 500 -> FontWeight.Medium
        else -> FontWeight.Normal
    },
    textAlign = align,
)

/** The size of a text in the font size that the visitor has chosen. */
internal fun Context.inDp(size: TextUnit): Dp = toDp(inPixels(size))

/** How wide this [text] is in one line of a bold [size]. */
internal fun Context.widthOf(text: String, size: TextUnit): Dp = toDp(boldPaint(size).measureText(text))

/** How many lines this [text] takes in a bold [size] within this [width]. */
internal fun Context.linesOf(text: String, size: TextUnit, width: Dp): Int =
    layOut(text, size, (width.value * resources.displayMetrics.density).toInt()).lineCount

private fun Context.inPixels(size: TextUnit): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.value, resources.displayMetrics)

private fun Context.toDp(pixels: Float): Dp = (pixels / resources.displayMetrics.density).dp

private fun Context.boldPaint(size: TextUnit) = TextPaint().apply {
    typeface = Typeface.DEFAULT_BOLD
    textSize = inPixels(size)
}

/** The way a text view of the launcher does it. */
private fun Context.layOut(text: String, size: TextUnit, width: Int): StaticLayout =
    StaticLayout.Builder.obtain(text, 0, text.length, boldPaint(size), width.coerceAtLeast(1))
        .setUseLineSpacingFromFallbacks(true)
        .build()

/** Hands out the height of a widget that does not scroll, the most important lines first. */
internal class HeightLeft(private val context: Context, private var left: Dp) {
    /** Takes the height of up to [max] lines of this [size], and says how many of them there is room for. */
    fun takeLines(size: TextUnit, max: Int, padding: Dp = 0.dp): Int {
        val lines = (max downTo 1).firstOrNull { heightOf(size, it) + padding <= left } ?: return 0
        left -= heightOf(size, lines) + padding
        return lines
    }

    private fun heightOf(size: TextUnit, lines: Int): Dp = with(context) {
        toDp(layOut(List(lines) { "0" }.joinToString("\n"), size, Int.MAX_VALUE / 2).height.toFloat())
    }
}
