package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.congressSessions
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

    private class Overview(val namelessHalls: List<CalendarGroup>, val hoursWithoutNumber: List<String>, val coveredCounts: List<Int>)

    private fun overview(unfolded: Set<CalendarGroup> = emptySet()): Overview {
        val pick = congressSessions().first { it.roomId == null && it.start == at("28T15:00") }
        val day = checkNotNull(congressContent(ScheduleInput(unfolded = unfolded), planOf(pick to PickState.Going)).calendar)
        lateinit var overview: Overview
        composeRule.setContent {
            TaktfahrplanTheme {
                val style = rememberCalendarStyle()
                val window = LocalWindowInfo.current.containerSize
                val above = with(LocalDensity.current) { Above.toPx() }
                val state = CalendarZoomState(zoom = 0f)
                state.show(day)
                state.measured(Size(window.width.toFloat(), window.height - above), style.metrics)

                val nameless = day.layout.groups.filterIndexed { index, group ->
                    val painter = rememberHeaderPainter(group, day, style)
                    val span = state.groupSpan(index)
                    val width = span.endInclusive - span.start
                    painter.shortName(width) == null && !painter.showsSymbol(width)
                }
                val hours = day.items.filterIsInstance<HourItem>()
                val withoutNumber = hours.filter { hour ->
                    val scheme = MaterialTheme.colorScheme
                    val painter = HourPainter(hour, emptyList(), CrowdColors(scheme.primary, hour.count, hour.isPast, scheme), style)
                    val size = state.boundsOf(hour).size
                    val isCard = state.cardness > 0f && painter.fitsCard(size, state.cardness)
                    hour.count > 0 && !isCard && painter.totalOfBar(size, state.cardness) == null
                }
                overview = Overview(
                    namelessHalls = nameless.map { it.group },
                    hoursWithoutNumber = withoutNumber.map { "${it.count} in ${it.key}" },
                    coveredCounts = hours.filter { it.isCovered }.map { it.count },
                )
            }
        }
        composeRule.waitForIdle()
        return overview
    }

    private fun assertComplete(overview: Overview) {
        assertEquals(emptyList<CalendarGroup>(), overview.namelessHalls)
        assertEquals(emptyList<String>(), overview.hoursWithoutNumber)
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
    @Config(qualifiers = "w1000dp-h700dp-420dpi")
    fun overview_expandedWidth_namesEveryHallAndHour() = assertComplete(overview())

    @Test
    fun overview_allHallsUnfolded_namesTheConferenceRooms() {
        val unfolded = Hall.entries.map { CalendarGroup.InHall(it) }.toSet() + CalendarGroup.NoRoom

        assertTrue(CalendarGroup.InHall(Hall.A4Upper) !in overview(unfolded).namelessHalls)
    }
}
