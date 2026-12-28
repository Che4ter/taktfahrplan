package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CalendarScaleTest {
    private fun path(columns: Float, width: Float = 355f, fontScale: Float = 1f) =
        ScalePath(metrics(fontScale), width, height = 600f, columns, minutes = 18 * 60)

    @Test
    fun levels_fewColumns_shareTheWidthUpToALimit() {
        val margin = metrics().endPadding
        assertEquals((355f - margin) / 2, path(columns = 2f).at(1f).columnWidth, 0.01f)
        assertEquals(280f, path(columns = 1f).at(1f).columnWidth, 0.01f)
    }

    @Test
    fun levels_anyNumberOfColumns_neverShrinkWhileZoomingIn() {
        for (columns in 1..90) {
            for (width in listOf(255f, 355f, 955f)) {
                val path = path(columns.toFloat(), width)
                val scales = (0..27).map { path.at(it / 10f) }
                scales.zipWithNext().forEach { (a, b) ->
                    assertTrue("$columns columns", b.columnWidth >= a.columnWidth - 0.001f && b.minuteHeight >= a.minuteHeight)
                }
            }
        }
    }

    @Test
    fun shortTitles_onAPhone_showAllFiveStages() {
        val path = path(columns = 14f, width = 366f)

        assertTrue(path.has(ZoomLevel.ShortTitles))
        assertEquals(5.1f, 366f / path.at(ZoomLevel.ShortTitles.zoom).columnWidth, 0.01f)
    }

    @Test
    fun shortTitles_anyPane_areCardsWithADistanceToTheOtherLevels() {
        for (columns in 1..90) {
            for (width in 200..1000 step 5) {
                for (fontScale in listOf(1f, 1.3f, 2f)) {
                    val path = path(columns.toFloat(), width.toFloat(), fontScale)
                    if (!path.has(ZoomLevel.ShortTitles)) continue
                    val pane = "$columns columns in $width at $fontScale"
                    val (overview, short, titles) = ZoomLevel.entries.map { path.at(it.zoom).columnWidth }
                    assertEquals(pane, 1f, path.cardness(short), 0f)
                    assertTrue(pane, short > overview * 1.2f && titles > short * 1.1f)
                }
            }
        }
    }

    /** The number of columns changes in small steps while a hall unfolds. */
    @Test
    fun shortTitles_hallUnfolds_columnsNeverJump() {
        val jumps = mutableListOf<String>()
        for (width in 255..955 step 10) {
            for (fontScale in listOf(1f, 1.3f, 2f)) {
                val widths = (100..3000 step 2).map { path(it / 100f, width.toFloat(), fontScale).at(ZoomLevel.ShortTitles.zoom).columnWidth }
                widths.zipWithNext().forEachIndexed { index, (a, b) ->
                    if (abs(a - b) > a * 0.03f) jumps += "$width at $fontScale, ${1 + index * 0.02f} columns: $a to $b"
                }
            }
        }
        assertEquals(emptyList<String>(), jumps)
    }

    @Test
    fun shortTitles_overviewWithBars_areOnlyMissingIfTitlesAreClose() {
        for (columns in 1..90) {
            for (width in 200..1000 step 5) {
                val path = path(columns.toFloat(), width.toFloat())
                val overview = path.at(ZoomLevel.Overview.zoom).columnWidth
                if (path.cardness(overview) == 0f && !path.has(ZoomLevel.ShortTitles)) {
                    assertTrue("$columns columns in $width", path.at(ZoomLevel.Titles.zoom).columnWidth < overview * 1.8f)
                }
            }
        }
    }

    @Test
    fun levels_doubleFontSize_getMoreSpace() {
        val large = path(columns = 80f, fontScale = 2f).at(1f)
        val normal = path(columns = 80f).at(1f)

        assertTrue(large.columnWidth > normal.columnWidth && large.minuteHeight > normal.minuteHeight)
    }

    @Test
    fun zoomed_acrossLevels_isTheSameInOneOrManySteps() {
        val path = path(columns = 80f)

        val many = (1..10).fold(0f) { zoom, _ -> path.zoomed(zoom, 1.2f) }
        val one = path.zoomed(0f, Math.pow(1.2, 10.0).toFloat())

        assertEquals(one, many, 0.001f)
        assertTrue(one > 1f)
    }

    @Test
    fun snappedColumn_betweenTwo_isTheCloserOne() {
        assertEquals(3f, snappedColumn(3.4f, end = 10.3f), 0f)
        assertEquals(4f, snappedColumn(3.6f, end = 10.3f), 0f)
    }

    @Test
    fun snappedColumn_atTheEnd_showsTheLastColumnWhole() {
        assertEquals(10.3f, snappedColumn(10.2f, end = 10.3f), 0f)
        assertEquals(10.3f, snappedColumn(25f, end = 10.3f), 0f)
        assertEquals(0f, snappedColumn(-3f, end = 10.3f), 0f)
        assertEquals(0f, snappedColumn(2f, end = 0f), 0f)
    }

    @Test
    fun velocityFor_distance_endsExactlyThere() {
        val decay = exponentialDecay<Float>()

        listOf(150f, -480f, 2_000f).forEach { distance ->
            assertEquals(distance, decay.calculateTargetValue(0f, decay.velocityFor(distance)), 0.5f)
        }
    }

    @Test
    fun directionOf_steepMovement_doesNotDriftSideways() {
        val direction = directionOf(x = 40f, y = -100f)

        assertEquals(Offset(0f, -100f), direction.only(Offset(40f, -100f)))
        assertEquals(Direction.Free, directionOf(x = 80f, y = -100f))
        assertEquals(Direction.Horizontal, directionOf(x = 80f, y = -10f))
    }

    @Test
    fun linesIn_almostOneMore_reachesALittleIntoThePadding() {
        assertEquals(listOf(0, 1, 2, 3), listOf(8f, 16f, 46f, 47f).map { linesIn(it, lineHeight = 16f) })
    }

    @Test
    fun blockText_titleFirst_leavesTheRestToSpeakerTimeAndKind() {
        fun text(lines: Int, isWide: Boolean = true, hasKind: Boolean = true) =
            blockText(lines, titleNeeds = 3, isWide, hasSpeakers = true, hasKind = hasKind)

        assertTrue(text(0).isEmpty)
        assertEquals(BlockText(titleLines = 2), text(2))
        assertEquals(BlockText(titleLines = 3), text(3))
        assertEquals(BlockText(titleLines = 3, speakers = true), text(4))
        assertEquals(BlockText(titleLines = 3, speakers = true, time = true), text(5))
        assertEquals(BlockText(titleLines = 3, speakers = true, time = true, kind = true), text(6))
        assertEquals(BlockText(titleLines = 3, speakers = true), text(6, isWide = false))
        assertEquals(BlockText(titleLines = 3, speakers = true, time = true), text(6, hasKind = false))
    }

    @Test
    fun blockText_titleAlone_saysIfALineIsLeft() {
        fun text(lines: Int) = blockText(lines, titleNeeds = 2, isWide = false, hasSpeakers = false)

        assertEquals(BlockText(titleLines = 2), text(2))
        assertEquals(BlockText(titleLines = 2, hasSpareLine = true), text(3))
        assertEquals(text(3), text(8))
    }

    @Test
    fun levels_anyNumberOfColumns_areNeverHalfFaded() {
        for (columns in 1..90) {
            for (width in listOf(180f, 255f, 355f, 555f, 955f)) {
                val path = path(width = width, columns = columns.toFloat())
                val overview = path.cardness(path.at(0f).columnWidth)
                assertTrue("$columns columns in $width dp: $overview", overview == 0f || overview == 1f)
                assertEquals("$columns columns in $width dp", 1f, path.cardness(path.at(1f).columnWidth), 0f)
            }
        }
    }

    @Test
    fun blockText_withPlace_showsItAfterTheTitle() {
        fun text(lines: Int) = blockText(lines, titleNeeds = 2, isWide = true, hasSpeakers = true, hasPlace = true)

        assertEquals(BlockText(titleLines = 2), text(2))
        assertEquals(BlockText(titleLines = 2, place = true), text(3))
        assertEquals(BlockText(titleLines = 2, place = true, speakers = true), text(4))
        assertEquals(BlockText(titleLines = 2, place = true, speakers = true, time = true, kind = true), text(7))
    }

    @Test
    fun markStep_lessSpace_leavesOutTheQuarters() {
        assertEquals(15, markStep(minuteHeight = 1f, distance = 10f))
        assertEquals(30, markStep(minuteHeight = 0.5f, distance = 10f))
        assertEquals(null, markStep(minuteHeight = 0.2f, distance = 10f))
    }

    @Test
    fun labelStep_lessSpace_keepsRoundHours() {
        assertEquals(1, labelStep(minuteHeight = 2f, lineHeight = 16f))
        assertEquals(3, labelStep(minuteHeight = 0.2f, lineHeight = 16f))
        assertEquals(6, labelStep(minuteHeight = 0.01f, lineHeight = 16f))
    }

    @Test
    fun scrub_insideTheWindow_movesItWithTheFinger() {
        val scrub = Scrub(first = 600, last = 1200, width = 300f, inView = 700f..900f, x = 60f)
        assertEquals(800f, scrub.minute, 0f)

        scrub.moveBy(30f)
        assertEquals(860f, scrub.minute, 0.01f)
        scrub.moveBy(1_000f)
        assertEquals(1200f, scrub.minute, 0f)
    }

    @Test
    fun scrub_outsideTheWindow_jumpsThere() {
        val scrub = Scrub(first = 600, last = 1200, width = 300f, inView = 700f..900f, x = 240f)

        assertTrue(scrub.jumps)
        assertEquals(1080f, scrub.minute, 0f)
    }
}
