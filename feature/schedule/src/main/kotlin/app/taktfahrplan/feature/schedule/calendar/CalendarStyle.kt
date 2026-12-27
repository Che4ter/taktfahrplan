package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanColors
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.ui.pickIcon
import app.taktfahrplan.core.ui.sessionIcon
import kotlin.math.floor

/** A few more than there are blocks in view, so that scrolling back finds their texts. */
private const val REMEMBERED_TEXTS = 256

/** Of the font size. */
private val SmallestText = 10.dp

/** What the blocks, the header and the time rail draw with. It only changes with the theme and the font size. */
internal class CalendarStyle(
    val density: Density,
    val colors: TaktfahrplanColors,
    val scheme: ColorScheme,
    val title: TextStyle,
    val count: TextStyle,
    private val measurer: TextMeasurer,
    private val icons: Map<Int, Painter>,
) {
    val body: TextStyle = title.copy(fontWeight = FontWeight.Normal, hyphens = Hyphens.None)

    /** Measured, because large fonts do not scale evenly. */
    val lineHeight: Float = measure("0", title).size.height.toFloat()

    /** For what has to fit into a narrow column, the largest first. Large fonts have more steps. */
    val narrow: List<TextStyle> = run {
        val smallest = with(density) { SmallestText / title.fontSize.toDp() }.coerceAtMost(1f)
        (listOf(1f, 0.8f, 0.65f, 0.5f).filter { it > smallest } + smallest)
            .map { title.copy(fontSize = title.fontSize * it, lineHeight = title.lineHeight * it, letterSpacing = 0.sp) }
    }
    val metrics = CalendarMetrics(density, railWidth = measure("00:00", title).size.width + with(density) { 12.dp.toPx() }, lineHeight)

    /** Icons beside text grow with it. */
    val iconSize: Float = lineHeight
    val padding = with(density) { Offset(7.dp.toPx(), 4.dp.toPx()) }
    val radius = with(density) { 4.dp.toPx() }

    /** Texts are only laid out again when their block gets this much wider or narrower. */
    private val widthStep = with(density) { 8.dp.toPx() }

    fun steppedWidth(width: Float): Int = (floor(width / widthStep) * widthStep).toInt()

    fun measure(text: String, style: TextStyle, width: Int = Constraints.Infinity, lines: Int = 1): TextLayoutResult =
        measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = width))

    fun measure(text: AnnotatedString, style: TextStyle, width: Int, lines: Int): TextLayoutResult =
        measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = width))

    fun DrawScope.drawIcon(icon: Int, topLeft: Offset, color: Color, alpha: Float = 1f, size: Float = iconSize) {
        val painter = icons.getValue(icon)
        translate(topLeft.x, topLeft.y) {
            with(painter) { draw(Size(size, size), alpha, ColorFilter.tint(color)) }
        }
    }
}

@Composable
internal fun rememberCalendarStyle(): CalendarStyle {
    val density = LocalDensity.current
    val colors = TaktfahrplanTheme.colors
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val measurer = rememberTextMeasurer(REMEMBERED_TEXTS)
    val icons = calendarIcons.associateWith { painterResource(it) }
    return remember(density, colors, scheme, typography, measurer) {
        CalendarStyle(
            density = density,
            colors = colors,
            scheme = scheme,
            title = typography.labelSmall.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph),
            count = typography.titleMedium,
            measurer = measurer,
            icons = icons,
        )
    }
}

private val calendarIcons: List<Int> = (
    SessionKind.entries.map { sessionIcon(it, null, ColorMode.Kind) } +
        Track.entries.map { sessionIcon(SessionKind.MainStage, it, ColorMode.Track) } +
        PickState.entries.map { pickIcon(it) } +
        listOf(
            TaktfahrplanIcons.NotRecorded, TaktfahrplanIcons.Close,
            TaktfahrplanIcons.UnfoldMore, TaktfahrplanIcons.UnfoldLess,
        )
    ).distinct()
