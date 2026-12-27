package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.taktfahrplan.core.designsystem.PAST_FADE
import app.taktfahrplan.core.designsystem.TaktfahrplanColors
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.feature.schedule.ScheduleRow
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How a block shows what the visitor decided about its session. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SessionPainterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var style: CalendarStyle
    private lateinit var colors: SessionColors
    private lateinit var row: ScheduleRow
    private val scheme: ColorScheme
        get() = style.scheme
    private val plan: TaktfahrplanColors
        get() = style.colors

    private fun prepare() {
        row = congressDay().items.filterIsInstance<SessionItem>().first { it.row.kind == SessionKind.MainStage && it.row.recordingPlanned }.row
        composeRule.setContent {
            TaktfahrplanTheme {
                style = rememberCalendarStyle()
                colors = sessionColors(row.kind, row.track, ColorMode.Kind)
            }
        }
        composeRule.waitForIdle()
    }

    private fun painterOf(pick: PickState?, isPast: Boolean = false, isNext: Boolean = false, change: (ScheduleRow) -> ScheduleRow = { it }): SessionPainter {
        lateinit var painter: SessionPainter
        composeRule.runOnIdle {
            val changed = change(row.copy(pick = pick))
            painter = SessionPainter(changed, isPast, colors, sessionIcon(row.kind, null, ColorMode.Kind), "time", "kind", place = null, style, isNext = isNext)
        }
        return painter
    }

    private fun SessionPainter.drawBar(widthDp: Float, heightDp: Float): PixelMap = draw(widthDp, heightDp, cardness = 0f)

    /** Draws a block on the background of the calendar. */
    private fun SessionPainter.draw(widthDp: Float, heightDp: Float, cardness: Float): PixelMap {
        val density: Density = style.density
        val size = with(density) { Size(widthDp * this.density, heightDp * this.density) }
        val bitmap = ImageBitmap(size.width.roundToInt(), size.height.roundToInt())
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), size) {
            drawRect(style.scheme.surface)
            draw(cardness, hiddenAbove = 0f, look, CardFade(CardFades()))
        }
        return bitmap.toPixelMap()
    }

    private val PixelMap.center: Color
        get() = this[width / 2, height / 2]

    private fun assertColor(expected: Color, actual: Color) {
        val difference = listOf(expected.red - actual.red, expected.green - actual.green, expected.blue - actual.blue).maxOf { abs(it) }
        assertTrue("$expected and not $actual", difference < 0.02f)
    }

    @Test
    fun maybe_inANarrowColumn_isOpen() {
        prepare()

        assertColor(scheme.surface, painterOf(PickState.Maybe).drawBar(4f, 40f).center)
        assertColor(plan.plan, painterOf(PickState.Going).drawBar(4f, 40f).center)
    }

    @Test
    fun maybe_atEveryZoom_isOpen() {
        prepare()

        val look = painterOf(PickState.Maybe).look
        assertEquals(listOf(scheme.surface, scheme.surface), listOf(look.bar, look.card))
    }

    @Test
    fun going_overInANarrowColumn_isPale() {
        prepare()

        val pale = lerp(plan.plan, scheme.surface, PAST_FADE)
        assertColor(pale, painterOf(PickState.Going, isPast = true).drawBar(4f, 40f).center)
    }

    @Test
    fun text_everyPickInTheLight_isReadable() = checkTexts()

    @Test
    @Config(qualifiers = "+night")
    fun text_everyPickInTheDark_isReadable() = checkTexts()

    private fun checkTexts() {
        prepare()

        val looks = (PickState.entries - PickState.WatchLater).flatMap { pick -> listOf(false, true).map { painterOf(pick, isPast = it).look } }
        val contrasts = looks.map { minOf(contrastOf(it.title, it.card), contrastOf(it.text, it.card)) }
        assertTrue("$contrasts", contrasts.all { it >= 4.5f })
    }

    @Test
    fun pick_inABarWithRoomForIt_hasItsStar() {
        prepare()

        fun colorsIn(pick: PickState, height: Float) = painterOf(pick).drawBar(25f, height).run {
            (width / 3..width * 2 / 3).flatMap { x -> (this.height / 3..this.height * 2 / 3).map { y -> this[x, y] } }.toSet()
        }
        assertTrue(colorsIn(PickState.Going, height = 20f).size > 1)
        assertTrue(colorsIn(PickState.Maybe, height = 20f).size > 1)
        assertEquals(1, colorsIn(PickState.Going, height = 9f).size)
    }

    @Test
    fun next_asACard_hasADarkRingInsideItsOutline() {
        prepare()

        fun edgeOf(isNext: Boolean, cardness: Float) = painterOf(PickState.Going, isNext = isNext).draw(100f, 80f, cardness).run {
            this[width / 2, (2 * style.density.density).roundToInt()]
        }
        assertColor(plan.onPlan, edgeOf(isNext = true, cardness = 1f))
        assertColor(plan.plan, edgeOf(isNext = false, cardness = 1f))
        assertColor(plan.plan, edgeOf(isNext = true, cardness = 0f))
    }

    /** What the title leaves free for the marks before it, in icons. */
    private fun SessionPainter.marksBesideTitle(widthInLines: Float, lines: Float = 4.3f): Int {
        lateinit var title: TextLayoutResult
        composeRule.runOnIdle {
            layOut(Size(style.steppedWidth(style.lineHeight * widthInLines + 20f) + 2 * style.padding.x + 1f, style.lineHeight * lines + 2 * style.padding.y))
            title = this.lines.first()
        }
        return ((titleLeft + title.getHorizontalPosition(0, usePrimaryDirection = true)) / style.iconSize).toInt()
    }

    @Test
    fun title_ofAPick_leavesRoomForItsStar() {
        prepare()

        assertEquals(0, painterOf(pick = null).marksBesideTitle(widthInLines = 6f))
        assertEquals(1, painterOf(PickState.Going).marksBesideTitle(widthInLines = 6f))
        assertEquals(1, painterOf(PickState.Maybe).marksBesideTitle(widthInLines = 6f))
    }

    @Test
    fun title_ofAPickThatIsNotRecorded_hasBothMarksIfTheyFit() {
        prepare()

        val painter = painterOf(PickState.Going) { it.copy(recordingPlanned = false) }
        assertEquals(2, painter.marksBesideTitle(widthInLines = 6f))
        assertEquals("the star is enough", 1, painter.marksBesideTitle(widthInLines = 3f))
    }
}
