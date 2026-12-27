package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.HallGroup
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.feature.schedule.Schedule
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.contentOf
import app.taktfahrplan.feature.schedule.session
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

    private val rooms = (1..8).map { Room(RoomId("b1-$it"), "Room $it", Hall.B1, point = null) }

    /** Two o'clock on the second day, with one session in the room [column] for each of [starts]. */
    private fun dayWith(vararg starts: Pair<String, Int>): CalendarDay {
        val now = at("28T14:05")
        val sessions = starts.map { (start, column) -> session("$start in $column", start, room = rooms[column]) }
        // The columns and hours stay when a filter leaves less.
        val all = rooms.map { session("first in ${it.name}", "28T10:00", room = it) } + session("last", "29T03:00", room = rooms[0])
        val schedule = Schedule(all + sessions, rooms.associateBy { it.id })
        val content = contentOf(schedule, planOf(), Settings(scheduleView = ScheduleView.Calendar), SyncState(now, false, null), now, ScheduleInput())
        val day = checkNotNull(content.calendar)
        return day.copy(items = day.items.filter { (it as SessionItem).row.id.value in sessions.map { session -> session.id.value } })
    }

    private fun CalendarZoomState.position() = Offset(scrollX, scrollY)

    private fun CalendarZoomState.showsWhole(id: String): Boolean {
        val bounds = boundsOf(checkNotNull(day).items.first { it.key == id }).translate(-scrollX, -scrollY)
        return bounds.left >= 0 && bounds.top >= 0 && bounds.right <= phone.width - metrics().railWidth && bounds.bottom <= phone.height - headerHeight
    }

    @Test
    fun showNearestIfEmpty_somethingInView_staysThere() = run {
        val state = stateFor(dayWith("28T14:30" to 1, "28T20:00" to 0))
        val before = state.position()

        state.showNearestIfEmpty()

        assertEquals(before, state.position())
    }

    @Test
    fun showNearestIfEmpty_somethingLater_movesToTheNextOfIt() = run {
        val state = stateFor(dayWith("28T12:00" to 0, "28T20:00" to 6, "28T23:00" to 0))

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T20:00 in 6"))
        assertEquals(ZoomLevel.Titles, state.level)
    }

    @Test
    fun showNearestIfEmpty_sameTimeInAnotherRoom_movesOnlySideways() = run {
        val state = stateFor(dayWith("28T14:30" to 5, "28T20:00" to 0))
        val before = state.scrollY

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T14:30 in 5"))
        assertEquals(before, state.scrollY, 0.5f)
    }

    /** The edge of a block says no more than an empty calendar. */
    @Test
    fun showNearestIfEmpty_onlyASliverInView_movesToIt() = run {
        val state = stateFor(dayWith("28T17:30" to 0, "28T14:30" to 3))
        assertFalse(state.showsWhole("28T14:30 in 3"))

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T14:30 in 3"))
    }

    @Test
    fun showNearestIfEmpty_onlyThePastIsLeft_movesBack() = run {
        val state = stateFor(dayWith("28T10:30" to 0, "28T11:30" to 4))

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T11:30 in 4"))
    }

    @Test
    fun showNearestIfEmpty_pastNearerThanTheRest_movesToWhatIsStillToCome() = run {
        val state = stateFor(dayWith("28T13:00" to 7, "28T22:00" to 0))

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T22:00 in 0"))
    }

    @Test
    fun showNearestIfEmpty_nothingLaterInTheEvening_movesBackToWhatIsStillToCome() = run {
        val state = stateFor(dayWith("28T13:00" to 0, "28T16:00" to 0))
        state.scrubTo(state.minuteAt(0f) + 8 * MINUTES_PER_HOUR)

        state.showNearestIfEmpty()

        assertTrue(state.showsWhole("28T16:00 in 0"))
    }

    @Test
    fun showNearestIfEmpty_emptyDay_doesNothing() = run {
        val state = stateFor(dayWith())
        val before = state.position()

        state.showNearestIfEmpty()

        assertEquals(before, state.position())
    }

    private fun CalendarDay.groupOf(group: CalendarGroup): HallGroup = layout.groups.first { it.group == group }
}
