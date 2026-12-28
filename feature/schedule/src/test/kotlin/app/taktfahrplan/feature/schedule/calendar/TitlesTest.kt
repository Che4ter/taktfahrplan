package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.ui.sessionColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How many of the real titles one can read as a whole. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class TitlesTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** The share of the titles on the main stages that end in an ellipsis. */
    private fun cutOff(zoom: ZoomLevel): Float {
        var share = 0f
        composeRule.setContent {
            TaktfahrplanTheme {
                val style = rememberCalendarStyle()
                val day = congressDay()
                val state = CalendarZoomState(zoom.zoom)
                state.show(day)
                state.measured(with(LocalDensity.current) { Size(411.dp.toPx(), 720.dp.toPx()) }, style.metrics)
                val titles = day.items.filterIsInstance<SessionItem>().filter { it.row.room?.isMainStage == true }.map { item ->
                    val row = item.row
                    val colors = sessionColors(row.kind, row.track, ColorMode.Kind)
                    val painter = SessionPainter(row, isPast = false, colors, row.iconIn(ColorMode.Kind), "14:20 to 15:00", "Main stage", place = null, style)
                    painter.layOut(state.boundsOf(item).size)
                    painter.lines.first()
                }
                val cut = titles.count { it.isLineEllipsized(it.lineCount - 1) }
                println("$zoom: $cut of ${titles.size} titles are cut off")
                share = cut.toFloat() / titles.size
            }
        }
        composeRule.waitForIdle()
        return share
    }

    @Test
    fun titles_atTheMiddleZoom_areMostlyWhole() {
        val share = cutOff(ZoomLevel.Titles)
        assertTrue("$share", share < 0.33f)
    }

    @Test
    fun shortTitles_anyFontSize_areNeverLeftOut() {
        val without = mutableListOf<String>()
        val withLevel = mutableSetOf<Float>()
        composeRule.setContent {
            val density = LocalDensity.current.density
            for (fontScale in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    TaktfahrplanTheme {
                        val style = rememberCalendarStyle()
                        val day = congressDay()
                        for (width in listOf(360, 411, 480, 600)) {
                            val size = with(LocalDensity.current) { Size(width.dp.toPx(), 720.dp.toPx()) }
                            val path = ScalePath(style.metrics, size.width - style.metrics.railWidth, size.height, day.layout.columns.toFloat(), day.minutes)
                            if (!path.has(ZoomLevel.ShortTitles)) continue
                            withLevel += fontScale
                            val state = CalendarZoomState(ZoomLevel.ShortTitles.zoom)
                            state.show(day)
                            state.measured(size, style.metrics)
                            day.items.filterIsInstance<SessionItem>().filter { it.row.room?.isMainStage == true && it.until - it.from >= 40 }.forEach {
                                val colors = sessionColors(it.row.kind, it.row.track, ColorMode.Kind)
                                val painter = SessionPainter(it.row, false, colors, it.row.iconIn(ColorMode.Kind), "", "", place = null, style)
                                painter.layOut(state.boundsOf(it).size)
                                if (painter.lines.isEmpty()) without += "${it.row.title} at $fontScale in $width"
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), without)
        assertTrue("$withLevel", withLevel.containsAll(listOf(1f, 1.15f, 1.3f)))
    }

    /** The names of all events that only end in an ellipsis because of their icon. */
    private fun cutByTheIcon(zoom: ZoomLevel, colorMode: ColorMode, day: CalendarDay): List<String> {
        val cut = mutableListOf<String>()
        composeRule.setContent {
            TaktfahrplanTheme {
                val style = rememberCalendarStyle()
                val state = CalendarZoomState(zoom.zoom)
                state.show(day)
                state.measured(with(LocalDensity.current) { Size(411.dp.toPx(), 720.dp.toPx()) }, style.metrics)
                day.items.filterIsInstance<SessionItem>().forEach { item ->
                    val row = item.row
                    val colors = sessionColors(row.kind, row.track, colorMode)
                    fun isCut(icon: Int?): Boolean? {
                        val painter = SessionPainter(row, isPast = false, colors, icon, "14:20 to 15:00", "Workshop", place = null, style)
                        painter.layOut(state.boundsOf(item).size)
                        return painter.lines.firstOrNull()?.let { it.isLineEllipsized(it.lineCount - 1) }
                    }
                    if (isCut(row.iconIn(colorMode)) == true && isCut(icon = null) == false) cut += row.title
                }
            }
        }
        composeRule.waitForIdle()
        return cut
    }

    @Test
    fun title_thatFitsWithoutTheIcon_isNotCutInAHall() {
        val halls = Hall.entries.map { CalendarGroup.InHall(it) } + CalendarGroup.NoRoom
        assertEquals(emptyList<String>(), cutByTheIcon(ZoomLevel.Titles, ColorMode.Kind, congressDay(*halls.toTypedArray())))
    }

    @Test
    fun title_thatFitsWithoutTheIcon_isNotCutByTrack() =
        assertEquals(emptyList<String>(), cutByTheIcon(ZoomLevel.Titles, ColorMode.Track, congressDay()))

    @Test
    fun titles_atTheClosestZoom_areWhole() {
        val share = cutOff(ZoomLevel.Details)
        assertTrue("$share", share < 0.05f)
    }
}
