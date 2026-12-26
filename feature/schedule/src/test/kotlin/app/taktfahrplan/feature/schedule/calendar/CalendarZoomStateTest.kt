package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.feature.schedule.at
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarZoomStateTest {
    private val hallB1 = CalendarGroup.InHall(Hall.B1)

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
        val state = stateFor(congressDay(hallB1), zoom = 1.7f)
        state.scrollBy(Offset(300f, 200f))

        val saved = with(CalendarZoomState.Saver) { SaverScope { true }.save(state) }
        val restored = checkNotNull(CalendarZoomState.Saver.restore(checkNotNull(saved))).apply {
            measured(phone, metrics())
            show(congressDay(hallB1))
        }

        assertEquals(state.zoom, restored.zoom, 0f)
        assertEquals(state.scrollX, restored.scrollX, 0.01f)
        assertEquals(state.scrollY, restored.scrollY, 0.01f)
    }

    private fun CalendarDay.groupOf(group: CalendarGroup): HallGroup = layout.groups.first { it.group == group }
}
