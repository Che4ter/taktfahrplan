package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.at
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the bars, the header and the chips above the calendar take. */
private val Above = 170.dp

/** Whether the whole day says what is in it, on narrow and low screens and with large text. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h800dp-420dpi")
class OverviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Overview(
        val namelessHalls: List<CalendarGroup>,
        val hoursWithoutNumber: List<String>,
        val coveredCounts: List<Int>,
        val coveredNumbers: List<String>,
        val paleSessions: List<String>,
    )

    private fun overview(unfolded: Set<CalendarGroup> = emptySet()): Overview {
        val (first, second) = congressSessions().filter { it.roomId == null && it.start == at("28T15:00") }
        val inHall = congressSessions().filter { congressRooms()[it.roomId]?.hall == Hall.B3 && it.start == at("28T15:00") }.take(2)
        val picks = (listOf(first, second) + inHall).map { it to PickState.Going }
        val day = checkNotNull(congressContent(ScheduleInput(unfolded = unfolded), planOf(*picks.toTypedArray())).calendar)
        lateinit var overview: Overview
        composeRule.setContent {
            TaktfahrplanTheme {
                val style = rememberCalendarStyle()
                val window = LocalWindowInfo.current.containerSize
                val above = with(LocalDensity.current) { Above.toPx() }
                val state = CalendarZoomState(zoom = 0f)
                state.show(day)
                state.measured(Size(window.width.toFloat(), window.height - above), style.metrics)

                val painters = day.layout.groups.map { rememberHeaderPainter(it, day, style) }
                val nameSize = sharedNameSize(painters, state)
                val nameless = day.layout.groups.filterIndexed { index, group ->
                    val painter = painters[index]
                    val span = state.groupSpan(index)
                    val width = span.endInclusive - span.start
                    painter.shortName(width, nameSize) == null && !painter.showsSymbol(width)
                }
                val hours = day.items.filterIsInstance<HourItem>()
                val scheme = MaterialTheme.colorScheme
                fun painterOf(hour: HourItem) =
                    HourPainter(hour, emptyList(), CrowdColors(scheme.primary, hour.count, hour.isPast, scheme), style) { "" }
                val withoutNumber = hours.filter { hour ->
                    val painter = painterOf(hour)
                    val size = state.boundsOf(hour).size
                    val isCard = state.cardness > 0f && painter.fitsCard(size, state.cardness)
                    hour.count > 0 && !isCard && painter.totalOfBar(size, state.cardness) == null
                }
                val density = LocalDensity.current
                val sessions = day.items.filterIsInstance<SessionItem>()
                val coveredNumbers = hours.filter { it.pickLanes > 0 }.filter { hour ->
                    val bounds = state.boundsOf(hour)
                    val painter = painterOf(hour)
                    val number = painter.totalOfBar(bounds.size, state.cardness)?.size?.width ?: 0
                    val end = bounds.left + (painter.freeWidth(bounds.size, state.cardness) + number) / 2
                    val blankBesideDigit = with(density) { 0.5f.dp.toPx() }
                    val narrowest = with(density) { (narrowestPick(hour.pickLanes) / 2 + PickHalo).toPx() }
                    sessions.filter { it.overlay != null && it.column == hour.column && it.from < hour.until && it.until > hour.from }
                        .any { pick -> state.boundsOf(pick).let { minOf(it.left, it.center.x - narrowest) } < end - blankBesideDigit }
                }
                val pale = sessions.filter { !it.isPast && it.overlay == null }.filter { session ->
                    val row = session.row
                    val colors = sessionColors(row.kind, row.track, ColorMode.Kind)
                    val icon = sessionIcon(row.kind, row.track, ColorMode.Kind)
                    val painter = SessionPainter(row, isPast = false, colors, icon, "time", "kind", place = null, style)
                    val size = state.boundsOf(session).size
                    val isCard = state.cardness > 0f && painter.fitsCard(size)
                    val hasText = isCard && (painter.lines.isNotEmpty() || minOf(size.width, size.height) >= style.iconSize)
                    !hasText && contrastOf(painter.look.background(if (isCard) state.cardness else 0f), scheme.surface) < 3
                }
                overview = Overview(
                    namelessHalls = nameless.map { it.group },
                    hoursWithoutNumber = withoutNumber.map { "${it.count} in ${it.key}" },
                    coveredCounts = hours.filter { it.pickLanes > 1 }.map { it.count },
                    coveredNumbers = coveredNumbers.map { "${it.count} in ${it.key}" },
                    paleSessions = pale.map { it.row.title },
                )
            }
        }
        composeRule.waitForIdle()
        return overview
    }

    private fun assertComplete(overview: Overview) {
        assertEquals(emptyList<CalendarGroup>(), overview.namelessHalls)
        assertEquals(emptyList<String>(), overview.hoursWithoutNumber)
        assertEquals(emptyList<String>(), overview.coveredNumbers)
        assertEquals(emptyList<String>(), overview.paleSessions)
        assertTrue("a pick has to lie beside two digits, not ${overview.coveredCounts}", overview.coveredCounts.any { it >= 10 })
    }

    @Test
    fun overview_phone_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    @Config(qualifiers = "w360dp-h640dp-420dpi")
    fun overview_smallPhone_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun overview_smallPhoneAndLargeText_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun overview_landscape_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi", fontScale = 2f)
    fun overview_higherSmallPhoneAndLargeText_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    @Config(qualifiers = "w1000dp-h700dp-420dpi")
    fun overview_expandedWidth_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    fun overview_allHallsUnfolded_namesTheConferenceRooms() {
        val unfolded = Hall.entries.map { CalendarGroup.InHall(it) }.toSet() + CalendarGroup.NoRoom

        assertTrue(CalendarGroup.InHall(Hall.A4Upper) !in overview(unfolded).namelessHalls)
    }
}
