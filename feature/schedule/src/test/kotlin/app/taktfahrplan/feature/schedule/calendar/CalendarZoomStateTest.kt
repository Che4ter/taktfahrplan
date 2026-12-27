package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.at
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarZoomStateTest {
    private val hallB1 = CalendarGroup.InHall(Hall.B1)
    private val hallB2 = CalendarGroup.InHall(Hall.B2)

    private fun stateFor(day: CalendarDay = congressDay(), zoom: Float = 1f, size: Size = phone) = CalendarZoomState(zoom).apply {
        measured(size, metrics())
        show(day)
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withContext(ImmediateFrames()) { block() } }

    @Test
    fun zoom_byFactor_keepsFocusTimeAndRoom() {
        val state = stateFor(congressDay(hallB1))
        state.scrollBy(Offset(300f, 100f))
        val focus = Offset(250f, 350f)
        val minute = state.minuteAt(focus.y)
        val column = state.columnAt(focus.x)

        listOf(1.1f, 1.2f, 0.9f, 0.8f, 1.05f).forEach { state.zoomBy(it, focus) }

        assertEquals(minute, state.minuteAt(focus.y), 0.01f)
        assertEquals(column, state.columnAt(focus.x), 0.01f)
    }

    @Test
    fun zoom_byFactor_scalesTheTimeByIt() {
        val state = stateFor()
        val before = state.scale.minuteHeight

        state.zoomBy(1.2f, Offset(200f, 300f))

        assertEquals(before * 1.2f, state.scale.minuteHeight, 0.01f)
    }

    @Test
    fun zoom_belowOverview_isClamped() {
        val state = stateFor()

        repeat(40) { state.zoomBy(0.7f, Offset(200f, 300f)) }

        assertEquals(0f, state.zoom, 0f)
        assertEquals(ZoomLevel.Overview, state.level)
    }

    @Test
    fun zoom_beyondDetails_isClamped() {
        val state = stateFor()

        repeat(40) { state.zoomBy(1.4f, Offset(200f, 300f)) }

        assertEquals(MAX_ZOOM, state.zoom, 0f)
    }

    @Test
    fun overview_wholeDay_fitsIntoThePane() {
        val state = stateFor(zoom = 0f)

        assertEquals(0f, state.maxScrollX, 0.5f)
        assertEquals(0f, state.maxScrollY, 0.5f)
        assertEquals(congressDay().items.size, state.visibleItems.size)
        assertTrue(state.showsBars)
    }

    @Test
    fun levels_onAPhone_showThreeAndTwoColumns() {
        val body = phone.width - metrics().railWidth

        assertEquals(3.25f, body / stateFor(zoom = 1f).scale.columnWidth, 0.01f)
        assertEquals(2.15f, body / stateFor(zoom = 2f).scale.columnWidth, 0.01f)
    }

    @Test
    fun levels_inANarrowPane_showTwoAndOneColumn() {
        val narrow = Size(300f, 600f)

        assertEquals(2.25f, 255f / stateFor(size = narrow, zoom = 1f).scale.columnWidth, 0.01f)
        assertEquals(1.15f, 255f / stateFor(size = narrow, zoom = 2f).scale.columnWidth, 0.01f)
    }

    @Test
    fun animateTo_details_endsAtAWholeColumn() = run {
        val state = stateFor(congressDay(hallB1))
        state.scrollBy(Offset(170f, 0f))

        state.animateTo(ZoomLevel.Details, Offset(200f, 300f))

        assertEquals(2f, state.zoom, 0.001f)
        val left = state.scrollX / state.scale.columnWidth
        assertEquals(left.toInt().toFloat(), left, 0.01f)
    }

    @Test
    fun animateTo_overviewAndBack_keepsTheTime() = run {
        val state = stateFor()
        val focus = Offset(200f, 300f)
        val minute = state.minuteAt(focus.y)

        state.animateTo(ZoomLevel.Overview, focus)
        val overview = Offset(200f, state.yOf(minute))
        state.animateTo(ZoomLevel.Titles, overview)

        assertEquals(minute, state.minuteAt(overview.y), 0.5f)
    }

    @Test
    fun show_firstDay_startsALittleBeforeNow() {
        val state = stateFor(congressDay(now = "28T14:05"))

        assertEquals(at("28T13:20"), congressDay().instantAt(state.minutesInView.start))
    }

    @Test
    fun show_anotherDay_keepsTheTimeOfDay() {
        val state = stateFor()
        val before = state.minutesInView.start

        val other = congressDay(now = "29T14:05")
        state.show(other)

        assertEquals(before, state.minutesInView.start, 0.01f)
    }

    @Test
    fun settleFold_unfoldedHall_comesToTheLeftEdge() = run {
        val state = stateFor()
        val unfolded = congressDay(hallB1)

        state.show(unfolded)
        val narrow = state.boundsOf(unfolded.items.first { it.column == unfolded.groupOf(hallB1).firstColumn + 1 }).width
        state.settleFold()

        assertEquals(unfolded.groupOf(hallB1).firstColumn.toFloat(), state.scrollX / state.scale.columnWidth, 0.01f)
        assertTrue(narrow < state.scale.columnWidth / 3)
    }

    @Test
    fun settleFold_hallFoldedAgain_isInViewAsOneColumn() = run {
        val unfolded = congressDay(hallB1)
        val state = stateFor(unfolded)
        val group = unfolded.groupOf(hallB1)
        state.scrollBy(Offset((group.firstColumn + 4) * state.scale.columnWidth, 0f))

        val folded = congressDay()
        state.show(folded)
        state.settleFold()

        assertEquals(folded.groupOf(hallB1).firstColumn.toFloat(), state.scrollX / state.scale.columnWidth, 0.01f)
    }

    @Test
    fun goToNow_fromTheOverview_showsTitlesAroundNow() = run {
        val state = stateFor(zoom = 0f)

        state.goToNow()

        assertEquals(ZoomLevel.Titles, state.level)
        assertTrue(checkNotNull(congressDay().now) in state.minutesInView)
    }

    /** Zooms from the whole day to titles and calls [interrupt] once the zoom is at [zoom]. */
    private fun interruptZoomIn(state: CalendarZoomState, zoom: Float, interrupt: suspend () -> Unit) {
        state.motionSpec = tween(1_000)
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            var time = 0L
            suspend fun nextFrame() {
                yield()
                time += 16_000_000
                clock.sendFrame(time)
                yield()
            }
            val zoomIn = launch { state.animateTo(ZoomLevel.Titles, Offset(200f, 300f)) }
            while (state.zoom < zoom) nextFrame()
            val interruption = launch { interrupt() }
            while (zoomIn.isActive || interruption.isActive) nextFrame()
        }
    }

    @Test
    fun day_changesWhileZoomingIn_getsWhereTheZoomGoes() {
        val before = stateFor(zoom = 0f)
        val states = CalendarZoomStates(before, CongressDay.Day2)

        interruptZoomIn(before, zoom = 0.4f) { states.show(CongressDay.Day3).show(congressDay()) }

        val after = states[CongressDay.Day3]
        assertEquals(1f, before.zoom, 0f)
        assertEquals(1f, after.zoom, 0f)
        assertEquals(before.scrollX, after.scrollX, 0.5f)
        assertEquals(before.scrollY, after.scrollY, 0.5f)
    }

    @Test
    fun goToNow_whileZoomingIn_reachesTitles() {
        for (zoom in listOf(0.2f, 0.55f, 0.7f, 0.95f)) {
            val state = stateFor(zoom = 0f)

            interruptZoomIn(state, zoom) { state.goToNow() }

            assertEquals("from $zoom", 1f, state.zoom, 0.001f)
            assertTrue("from $zoom", checkNotNull(congressDay().now) in state.minutesInView)
        }
    }

    @Test
    fun filter_whileZoomingIn_keepsTheHallAtTheLeftEdge() {
        val all = congressDay()
        val withoutStages = checkNotNull(
            congressContent(ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop)))).calendar,
        )
        val quiet = stateFor(all, zoom = 0f).also { interruptZoomIn(it, zoom = 0.5f) {} }
        val hall = checkNotNull(all.layout.groupAt(quiet.scrollX / quiet.scale.columnWidth + 0.01f)).group
        assertTrue("$hall", hall is CalendarGroup.InHall)

        val state = stateFor(all, zoom = 0f)
        interruptZoomIn(state, zoom = 0.5f) { state.show(withoutStages) }

        assertEquals(hall, checkNotNull(withoutStages.layout.groupAt(state.scrollX / state.scale.columnWidth + 0.01f)).group)
    }

    @Test
    fun scrubTo_minute_isInTheMiddle() {
        val state = stateFor()

        state.scrubTo(16 * 60f)

        val inView = state.minutesInView
        assertEquals(16 * 60f, (inView.start + inView.endInclusive) / 2, 0.5f)
    }

    @Test
    fun settle_halfFadedTexts_goesOnToTitles() = run {
        val state = stateFor(zoom = 0.5f)
        assertTrue(state.cardness in 0.01f..0.99f)

        state.settle()

        assertEquals(1f, state.zoom, 0.001f)
    }

    @Test
    fun settle_almostOverview_goesToIt() = run {
        val state = stateFor(zoom = 0.1f)

        state.settle()

        assertEquals(0f, state.zoom, 0.001f)
        assertFalse(state.canZoomOut)
    }

    @Test
    fun saver_roundTrip_keepsZoomAndPosition() {
        val day = congressDay(hallB1)
        val states = CalendarZoomStates(CalendarZoomState(zoom = 1.7f), shown = day.day)
        val state = states[day.day].apply {
            measured(phone, metrics())
            show(day)
        }
        state.scrollBy(Offset(300f, 200f))

        val saved = with(CalendarZoomStates.Saver) { SaverScope { true }.save(states) }
        val restored = checkNotNull(CalendarZoomStates.Saver.restore(checkNotNull(saved)))[day.day].apply {
            measured(phone, metrics())
            show(day)
        }

        assertEquals(state.zoom, restored.zoom, 0f)
        assertEquals(state.scrollX, restored.scrollX, 0.01f)
        assertEquals(state.scrollY, restored.scrollY, 0.01f)
    }

    @Test
    fun settleFold_springThatGoesTooFar_keepsTheColumnsApart() = run {
        val state = stateFor(congressDay(hallB1, hallB2))
        state.motionSpec = spring(dampingRatio = 0.3f, stiffness = 300f)
        val folded = congressDay(hallB1)
        val index = folded.layout.groups.indexOfFirst { it.group == hallB2 }
        val widths = mutableListOf<Float>()

        state.show(folded)
        withContext(ImmediateFrames { widths += state.groupSpan(index).let { it.endInclusive - it.start } / state.scale.columnWidth }) {
            state.settleFold()
        }

        assertEquals(1f, widths.last(), 0.001f)
        assertTrue("$widths", widths.min() < 0.99f)
        assertTrue("$widths", widths.min() >= 0.79f)
    }

    @Test
    fun glideToNow_laterTime_movesTheLineInSteps() = run {
        val state = stateFor(congressDay(now = "28T14:05"))
        state.motionSpec = tween(300)
        val seen = mutableListOf<Float>()

        state.show(congressDay(now = "28T14:35"))
        val before = checkNotNull(state.now)
        withContext(ImmediateFrames { seen += checkNotNull(state.now) }) { state.glideToNow() }

        assertEquals(30f, checkNotNull(state.now) - before, 0.001f)
        assertTrue("$seen", seen.count { it > before && it < before + 30 } > 5)
    }

    private fun CalendarDay.groupOf(group: CalendarGroup): HallGroup = layout.groups.first { it.group == group }
}
