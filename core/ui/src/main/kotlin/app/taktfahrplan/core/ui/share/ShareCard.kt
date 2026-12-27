package app.taktfahrplan.core.ui.share

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.ui.R
import app.taktfahrplan.core.ui.SEPARATOR
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.spokenPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.whenText
import app.taktfahrplan.core.ui.withStrongPlace

private const val WIDTH = 1080
private const val HEIGHT = 1350

/** The picture is laid out as a phone 360 dp wide, and the text size of the phone does not matter for it. */
private val cardDensity = Density(density = 3f, fontScale = 1f)

private const val CONGRESS = "40C3"

private val Margin = 28.dp
private val IconSize = 24.dp

private val titleSizes = 44 downTo 20 step 2
private val timeSizes = 36 downTo 20 step 2
private val categorySizes = 15 downTo 11

/** A session as a picture in the colours that the app has right now. Texts are ready to display. */
internal class ShareCard(
    private val title: AnnotatedString,
    private val speakers: String?,
    private val category: String,
    private val icon: Painter,
    /** Set if the session is cancelled. */
    private val cancelled: String?,
    private val day: String,
    private val time: String,
    private val place: AnnotatedString,
    /** Says to a screen reader what is in the picture. */
    val description: String,
    private val look: CardLook,
    private val measurer: TextMeasurer,
) {
    /** Takes a moment, so do not call it on the main thread. */
    fun draw(): ImageBitmap {
        val image = ImageBitmap(WIDTH, HEIGHT, hasAlpha = false)
        val size = Size(WIDTH.toFloat(), HEIGHT.toFloat())
        CanvasDrawScope().draw(cardDensity, LayoutDirection.Ltr, Canvas(image), size) { drawCard() }
        return image
    }

    /** The colour of the category fills what the facts at the bottom leave. The title stands right above them. */
    private fun DrawScope.drawCard() {
        val margin = Margin.toPx()
        val width = size.width - 2 * margin
        val facts = listOfNotNull(
            cancelled?.let { text(it, look.fact.copy(color = look.warning, fontWeight = FontWeight.Bold), width) },
            text(day, look.fact.copy(color = look.textVariant), width),
            fitting(AnnotatedString(time), look.headline.copy(color = look.text), timeSizes, width, maxLines = 1),
            text(place, look.fact.copy(color = look.text, fontWeight = FontWeight.Normal), width, maxLines = 2),
        )
        val gap = 4.dp.toPx()
        val headHeight = size.height - facts.sumOf { it.size.height } - gap * (facts.size - 1) - 2 * 24.dp.toPx()

        drawRect(look.background)
        drawRect(look.colors.container, size = Size(size.width, headHeight))
        val top = margin + drawTopLine(Offset(margin, margin), width) + 20.dp.toPx()
        drawTitle(Offset(margin, top), width, bottom = headHeight - 24.dp.toPx())

        var y = headHeight + 24.dp.toPx()
        for (fact in facts) {
            drawText(fact, topLeft = Offset(margin, y))
            y += fact.size.height + gap
        }
    }

    /** The category at the start and the congress at the end. Returns the height. */
    private fun DrawScope.drawTopLine(at: Offset, width: Float): Float {
        val color = look.colors.onContainer
        val congress = text(CONGRESS, look.headline.copy(color = color, fontSize = 24.sp, lineHeight = 28.sp), width)
        val iconSize = IconSize.toPx()
        val gap = 10.dp.toPx()
        val labelWidth = width - iconSize - congress.size.width - 2 * gap
        val label = fitting(AnnotatedString(category), look.label.copy(color = color), categorySizes, labelWidth, maxLines = 1)
        val line = maxOf(iconSize, congress.size.height.toFloat())
        translate(at.x, at.y + (line - iconSize) / 2) {
            with(icon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(color)) }
        }
        drawText(label, topLeft = at + Offset(iconSize + gap, (line - label.size.height) / 2))
        drawText(congress, topLeft = at + Offset(width - congress.size.width, (line - congress.size.height) / 2))
        return line
    }

    /** As large as the space between [topLeft] and [bottom] allows, and at the lower end of it. */
    private fun DrawScope.drawTitle(topLeft: Offset, width: Float, bottom: Float) {
        val people = speakers?.let { text(it, look.fact.copy(color = look.colors.onContainerVariant), width, maxLines = 3) }
        val gap = 10.dp.toPx()
        val belowTitle = if (people == null) 0f else people.size.height + gap
        val decoration = if (cancelled == null) null else TextDecoration.LineThrough
        val headline = fitting(
            text = title,
            style = look.headline.copy(
                color = look.colors.onContainer,
                textDecoration = decoration,
                lineBreak = LineBreak.Heading,
            ),
            sizes = titleSizes,
            width = width,
            maxHeight = bottom - belowTitle - topLeft.y,
        )
        drawText(headline, topLeft = Offset(topLeft.x, bottom - belowTitle - headline.size.height))
        if (people != null) drawText(people, topLeft = Offset(topLeft.x, bottom - people.size.height))
    }

    private fun text(text: String, style: TextStyle, width: Float, maxLines: Int = 1) = text(AnnotatedString(text), style, width, maxLines)

    private fun text(text: AnnotatedString, style: TextStyle, width: Float, maxLines: Int): TextLayoutResult = measurer.measure(
        text = text,
        style = style,
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        constraints = Constraints(maxWidth = width.toInt()),
        layoutDirection = LayoutDirection.Ltr,
        density = cardDensity,
    )

    /** The [text] in the first of the [sizes] that needs no more than the space there is and breaks no word, else cut. */
    private fun fitting(
        text: AnnotatedString,
        style: TextStyle,
        sizes: IntProgression,
        width: Float,
        maxHeight: Float = Float.MAX_VALUE,
        maxLines: Int = Int.MAX_VALUE,
    ): TextLayoutResult {
        fun styleOf(size: Int) = style.copy(fontSize = size.sp, lineHeight = (size * LINE_HEIGHT).sp)
        for (size in sizes) {
            val layout = text(text, styleOf(size), width, maxLines)
            val keepsWords = layout.multiParagraph.minIntrinsicWidth <= width
            if (keepsWords && !layout.hasVisualOverflow && layout.size.height <= maxHeight) return layout
        }
        val lineHeight = with(cardDensity) { (sizes.last * LINE_HEIGHT).sp.toPx() }
        // A word can still be longer than a line.
        val smallest = styleOf(sizes.last).copy(hyphens = Hyphens.Auto)
        return text(text, smallest, width, minOf(maxLines, (maxHeight / lineHeight).toInt().coerceAtLeast(1)))
    }
}

private const val LINE_HEIGHT = 1.12f

/** The colours and text styles of a [ShareCard]. */
internal class CardLook(
    val colors: SessionColors,
    val background: Color,
    val text: Color,
    val textVariant: Color,
    val warning: Color,
    val headline: TextStyle,
    val fact: TextStyle,
    val label: TextStyle,
)

@Composable
internal fun shareCard(session: SessionToShare, colorMode: ColorMode): ShareCard {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val title = session.title.shortened()
    val place = placeText(session.room, session.locationText).shortened()
    return ShareCard(
        title = AnnotatedString(title).inLanguage(session.languages.firstOrNull()),
        speakers = session.speakers?.shortened(),
        category = listOfNotNull(
            stringResource(kindName(session.kind)),
            session.track?.let { stringResource(trackName(it)) },
        ).joinToString(SEPARATOR),
        icon = painterResource(sessionIcon(session.kind, session.track, colorMode)),
        cancelled = stringResource(R.string.session_cancelled).takeIf { session.cancelled },
        day = dayText(session.start),
        time = timeRangeText(session.start, session.end),
        place = withStrongPlace(place, place),
        description = stringResource(R.string.share_picture_description, title, whenText(session.start, session.end), spokenPlace(place)),
        look = CardLook(
            colors = sessionColors(session.kind, session.track, colorMode),
            background = scheme.surface,
            text = scheme.onSurface,
            textVariant = scheme.onSurfaceVariant,
            warning = scheme.error,
            headline = typography.headlineLarge,
            fact = typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            label = typography.titleSmall,
        ),
        measurer = rememberTextMeasurer(),
    )
}
