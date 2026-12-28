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
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.feature.schedule.Schedule
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.contentOf
import app.taktfahrplan.feature.schedule.session
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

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
    fun lastColumn_atEveryLevel_doesNotTouchTheEdge() {
        for (level in ZoomLevel.entries) {
            val state = stateFor(zoom = level.zoom)
            state.scrollBy(Offset(100_000f, 0f))

            val end = congressDay().items.maxOf { state.boundsOf(it).right } - state.scrollX
            val margin = phone.width - metrics().railWidth - end
            assertTrue("$level: $margin", margin in 6f..8f)
        }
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
        assertTrue(checkNotNull(congressContent().closestToNow) in state.minutesInView)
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
        val states = CalendarZoomStates(before, CongressDay.Day2, today = CongressDay.Day2)

        interruptZoomIn(before, zoom = 0.4f) { states.show(CongressDay.Day3, today = CongressDay.Day2).show(congressDay()) }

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
            assertTrue("from $zoom", checkNotNull(congressContent().closestToNow) in state.minutesInView)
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

    /** Fingers go from [from] over each of [stops] and leave the calendar at the last one. Returns where it comes to rest. */
    private fun restAfterFingers(from: ZoomLevel, vararg stops: Float): ZoomLevel {
        val state = stateFor(zoom = from.zoom)
        val focus = Offset(200f, 300f)
        state.startZoom()
        for (stop in stops) {
            while (state.zoom > stop + 0.01f) state.zoomBy(0.99f, focus)
            while (state.zoom < stop - 0.01f) state.zoomBy(1.01f, focus)
        }
        assertTrue("${state.cardness}", state.cardness in 0.01f..0.99f)
        run { state.settle() }
        assertEquals(state.level.zoom, state.zoom, 0.01f)
        return state.level
    }

    @Test
    fun settle_halfFadedFromTitles_goesToShortTitles() {
        assertEquals(ZoomLevel.ShortTitles, restAfterFingers(ZoomLevel.Titles, 0.55f))
        assertEquals(ZoomLevel.ShortTitles, restAfterFingers(ZoomLevel.Titles, 0.4f))
        assertEquals(ZoomLevel.ShortTitles, restAfterFingers(ZoomLevel.Details, 0.4f))
    }

    @Test
    fun settle_halfFadedFromShortTitles_goesOnToTheOverview() =
        assertEquals(ZoomLevel.Overview, restAfterFingers(ZoomLevel.ShortTitles, 0.4f))

    @Test
    fun settle_halfFadedFromTheOverview_goesOnToShortTitles() {
        assertEquals(ZoomLevel.ShortTitles, restAfterFingers(ZoomLevel.Overview, 0.4f))
        assertEquals(ZoomLevel.ShortTitles, restAfterFingers(ZoomLevel.Overview, 0.55f))
    }

    /** Whatever the pane, fingers that zoom never see the calendar jump back to where they began. */
    @Test
    fun settle_anyPaneAndPinch_neverGoesBack() = run {
        val days = listOf(
            congressDay(),
            congressDay(hallB1),
            checkNotNull(congressContent(ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.MainStage)))).calendar),
        )
        val panes = listOf(Size(360f, 600f), phone, Size(411f, 700f), Size(480f, 700f), Size(891f, 300f), Size(1200f, 800f))
        val problems = mutableListOf<String>()
        for (day in days) for (pane in panes) for (fontScale in listOf(1f, 1.3f, 2f)) {
            for (from in listOf(0f, 0.2f, 0.7f, 0.72f, 0.76f, 0.85f, 1f, 2f)) for (percent in (20..96 step 4) + (104..300 step 14)) {
                val state = CalendarZoomState(from).apply {
                    measured(pane, metrics(fontScale))
                    show(day)
                }
                if (state.cardness in 0.001f..0.999f) continue
                state.startZoom()
                repeat(10) { state.zoomBy((percent / 100f).pow(0.1f), Offset(200f, 250f)) }
                val lifted = state.zoom
                if (lifted < 0.12f || abs(lifted - from) <= 0.05f) continue
                state.settle()
                val isBack = if (percent < 100) state.zoom > from - 0.04f else state.zoom < from + 0.04f
                if (isBack) problems += "$pane at $fontScale, ${day.layout.columns} columns: $from, $percent%, $lifted, ${state.zoom}"
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun shortTitles_otherColumnsOrPane_stayThere() = run {
        val state = stateFor()
        state.animateTo(ZoomLevel.ShortTitles, Offset(200f, 300f))
        val width = state.scale.columnWidth

        val unfolded = congressDay(hallB1)
        state.show(unfolded)
        state.settleFold()

        assertEquals(1f, state.cardness, 0f)
        assertEquals(ZoomLevel.ShortTitles, state.level)
        assertEquals(width, state.scale.columnWidth, 0.01f)
        assertEquals(unfolded.groupOf(hallB1).firstColumn.toFloat(), state.scrollX / state.scale.columnWidth, 0.01f)

        for (pane in listOf(Size(891f, 300f), phone)) {
            state.measured(pane, metrics())
            assertEquals(1f, state.cardness, 0f)
            assertEquals(ZoomLevel.ShortTitles, state.level)
        }
        assertEquals(width, state.scale.columnWidth, 0.01f)
    }

    /** Fingers can catch the calendar on its way, and slip a little. */
    @Test
    fun settle_zoomCaughtByFingers_goesOnUnlessTheyTurnItRound() {
        fun rest(factor: Float): Float {
            val state = stateFor(zoom = 0f)
            interruptZoomIn(state, zoom = 0.5f) {
                state.startZoom()
                state.zoomBy(factor, Offset(200f, 300f))
                assertTrue("${state.cardness}", state.cardness in 0.01f..0.99f)
                state.settle()
            }
            return state.zoom
        }

        assertEquals(1f, rest(1f), 0.001f)
        assertEquals(1f, rest(0.98f), 0.001f)
        assertEquals(1f, rest(1.08f), 0.001f)
        assertEquals(0f, rest(0.88f), 0.001f)
    }

    /** One finger moves the calendar while it zooms, and then a second one comes. */
    @Test
    fun settle_zoomCaughtByADragAndASecondFinger_goesOnToTitles() {
        val state = stateFor(zoom = 0f)

        interruptZoomIn(state, zoom = 0.5f) {
            state.touch()
            state.stop()
            state.scrollBy(Offset(0f, 30f))
            state.startZoom()
            state.zoomBy(1.01f, Offset(200f, 300f))
            assertTrue("${state.cardness}", state.cardness in 0.01f..0.99f)
            state.settle()
        }

        assertEquals(1f, state.zoom, 0.001f)
    }

    @Test
    fun saver_whileItZooms_goesOnToTitles() {
        val states = CalendarZoomStates(stateFor(zoom = 0f), shown = congressDay().day)
        val state = states[congressDay().day]
        var saved: Any? = null

        interruptZoomIn(state, zoom = 0.5f) { saved = with(CalendarZoomStates.Saver) { SaverScope { true }.save(states) } }
        val restored = checkNotNull(CalendarZoomStates.Saver.restore(checkNotNull(saved)))[congressDay().day].apply {
            measured(phone, metrics())
            show(congressDay())
        }
        assertTrue("${restored.cardness}", restored.cardness in 0.01f..0.99f)
        run { restored.settle() }

        assertEquals(1f, restored.zoom, 0.001f)
    }

    /** Android can bring back what the app saved before an update. */
    @Test
    fun saver_savedByAnOlderVersion_startsAnew() {
        val withoutToday = listOf<Number>(0, 1f, 300f, 2f)

        assertEquals(null, CalendarZoomStates.Saver.restore(withoutToday))
        assertEquals(null, CalendarZoomStates.Saver.restore(withoutToday + 1))
    }

    @Test
    fun filter_atShortTitlesOrOnTheWayThere_endsThere() = run {
        val fewer = checkNotNull(
            congressContent(ScheduleInput(filter = ScheduleFilter(halls = setOf(Hall.B1)), unfolded = setOf(hallB1))).calendar,
        )
        val resting = stateFor(zoom = 0.7f)
        resting.show(fewer)

        val zooming = stateFor(zoom = 1f)
        zooming.motionSpec = tween(300)
        var frames = 0
        withContext(ImmediateFrames { if (++frames == 5) zooming.show(fewer) }) { zooming.animateTo(ZoomLevel.ShortTitles, Offset(200f, 300f)) }

        for (state in listOf(resting, zooming)) {
            assertEquals(0.7f, state.zoom, 0f)
            assertEquals(1f, state.cardness, 0f)
        }
        assertTrue(frames > 5)
        assertEquals(resting.scale, zooming.scale)
    }

    @Test
    fun buttons_secondTapOnZoomOut_goesToTheOverview() = run {
        val state = stateFor(zoom = 1f)
        state.motionSpec = tween(300)
        var second: ZoomLevel? = null

        withContext(ImmediateFrames { second = second ?: state.previousLevel() }) { state.animateTo(state.previousLevel(), Offset(200f, 300f)) }

        assertEquals(ZoomLevel.Overview, second)
    }

    @Test
    fun buttons_secondTapWhileItZooms_goesOneFurther() {
        val state = stateFor(zoom = 0f)

        interruptZoomIn(state, zoom = 0.3f) { assertEquals(ZoomLevel.Details, state.nextLevel()) }

        assertEquals(ZoomLevel.ShortTitles, state.previousLevel())
    }

    @Test
    fun settle_zoomToTitlesInterrupted_goesOnToTitles() {
        val state = stateFor(zoom = 0f)

        interruptZoomIn(state, zoom = 0.45f) {
            state.stop()
            assertTrue("${state.cardness}", state.cardness in 0.01f..0.99f)
            state.settle()
        }

        assertEquals(1f, state.zoom, 0.001f)
    }

    /** Five columns on a narrow phone are almost wide enough for titles in the overview. */
    @Test
    fun levels_titlesCloseToTheOverview_doWithoutShortTitles() = run {
        val stages = checkNotNull(congressContent(ScheduleInput(filter = ScheduleFilter(kinds = setOf(SessionKind.MainStage)))).calendar)
        val state = stateFor(stages, size = Size(360f, 600f))
        val focus = Offset(200f, 300f)
        assertEquals(ZoomLevel.Overview, state.previousLevel())

        state.startZoom()
        while (state.cardness > 0.4f) state.zoomBy(0.99f, focus)
        state.settle()
        assertEquals(0f, state.zoom, 0f)

        state.startZoom()
        while (state.cardness < 0.3f) state.zoomBy(1.01f, focus)
        state.settle()
        assertEquals(1f, state.zoom, 0f)
    }

    @Test
    fun levels_withTheButtons_comeOneAfterTheOther() = run {
        val state = stateFor(zoom = 0f)
        val focus = Offset(200f, 300f)

        val zoomingIn = List(4) { state.nextLevel().also { state.animateTo(it, focus) } }
        val zoomingOut = List(4) { state.previousLevel().also { state.animateTo(it, focus) } }

        assertEquals(listOf(ZoomLevel.ShortTitles, ZoomLevel.Titles, ZoomLevel.Details, ZoomLevel.Details), zoomingIn)
        assertEquals(listOf(ZoomLevel.Titles, ZoomLevel.ShortTitles, ZoomLevel.Overview, ZoomLevel.Overview), zoomingOut)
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
    fun showNearestIfEmpty_notAnimated_isThereWithoutAFrame() = run {
        val state = stateFor(dayWith("28T20:00" to 6))
        state.motionSpec = tween(300)
        var frames = 0

        withContext(ImmediateFrames { frames++ }) { state.showNearestIfEmpty(animated = false) }

        assertEquals(0, frames)
        assertTrue(state.showsWhole("28T20:00 in 6"))
    }

    @Test
    fun showNearestIfEmpty_duringAZoom_letsItEndFirst() = run {
        val state = stateFor(dayWith("28T20:00" to 6))
        state.motionSpec = tween(300)

        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { state.animateTo(ZoomLevel.Details, Offset(200f, 300f)) }
            state.showNearestIfEmpty()
        }

        assertEquals(ZoomLevel.Details, state.level)
        assertTrue(state.showsWhole("28T20:00 in 6"))
    }

    @Test
    fun showNearestIfEmpty_notWantedAnyMore_staysThere() = run {
        val state = stateFor(dayWith("28T20:00" to 6))
        val before = state.position()

        state.showNearestIfEmpty { false }

        assertEquals(before, state.position())
    }

    @Test
    fun showNearestIfEmpty_emptyDay_doesNothing() = run {
        val state = stateFor(dayWith())
        val before = state.position()

        state.showNearestIfEmpty()

        assertEquals(before, state.position())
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

        state.show(congressDay(now = "28T14:35"), now = "28T14:35")
        val before = checkNotNull(state.now)
        withContext(ImmediateFrames { seen += checkNotNull(state.now) }) { state.glideToNow() }

        assertEquals(30f, checkNotNull(state.now) - before, 0.001f)
        assertTrue("$seen", seen.count { it > before && it < before + 30 } > 5)
    }

    private fun CalendarDay.groupOf(group: CalendarGroup): HallGroup = layout.groups.first { it.group == group }
}
