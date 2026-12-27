package app.taktfahrplan.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.ImportKey
import app.taktfahrplan.core.navigation.ImportSourceKey
import app.taktfahrplan.core.navigation.LicensesKey
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.SettingsKey
import app.taktfahrplan.core.navigation.ShortlistKey
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigatorTest {
    private val eventA = EventKey(SessionId("a"))
    private val eventB = EventKey(SessionId("b"))
    private val shortlist = ShortlistKey(CongressDay.Day1)
    private val import = ImportKey(SharedSessions.None)

    private val navigator = Navigator(
        selected = mutableStateOf(TopLevelDestination.Schedule),
        backStacks = TopLevelDestination.entries.associateWith { NavBackStack<NavKey>(it.key) },
    )

    @Test
    fun navigate_fromListWithOpenEvent_replacesTheEvent() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.navigate(from = ScheduleKey, to = eventB)

        assertEquals(listOf(ScheduleKey, eventB), navigator.backStack)
    }

    @Test
    fun navigate_fromListToSettings_keepsTheOpenEvent() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.navigate(from = ScheduleKey, to = SettingsKey)
        // A second tap on the gear while the screen changes.
        navigator.navigate(from = ScheduleKey, to = SettingsKey)

        assertEquals(listOf(ScheduleKey, eventA, SettingsKey), navigator.backStack)
    }

    @Test
    fun navigate_fromEventToEvent_keepsBoth() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.navigate(from = eventA, to = eventB)

        assertEquals(listOf(ScheduleKey, eventA, eventB), navigator.backStack)
    }

    @Test
    fun navigate_backToAnOpenEvent_returnsToIt() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.navigate(from = eventA, to = eventB)
        navigator.navigate(from = eventB, to = eventA)

        assertEquals(listOf(ScheduleKey, eventA), navigator.backStack)
    }

    @Test
    fun navigate_fromShortlistToEventOpenBelow_opensItOnTop() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)
        navigator.navigate(from = PlanKey, to = eventA)
        navigator.navigate(from = PlanKey, to = shortlist)
        navigator.navigate(from = shortlist, to = eventA)
        assertEquals(listOf(PlanKey, shortlist, eventA), navigator.backStack)

        navigator.goBack()
        assertEquals(listOf(PlanKey, shortlist), navigator.backStack)
    }

    @Test
    fun navigate_fromShortlistToOtherEvent_replacesOnlyTheOneOnTop() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)
        navigator.navigate(from = PlanKey, to = eventA)
        navigator.navigate(from = PlanKey, to = shortlist)
        navigator.navigate(from = shortlist, to = eventB)
        navigator.navigate(from = shortlist, to = eventA)

        assertEquals(listOf(PlanKey, shortlist, eventA), navigator.backStack)
    }

    @Test
    fun navigate_fromScreenAlreadyLeft_isIgnored() {
        navigator.navigate(from = eventA, to = eventB)

        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    @Test
    fun navigate_toTopLevel_switches() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)

        assertEquals(TopLevelDestination.Plan, navigator.selected)
        assertEquals(listOf(PlanKey), navigator.backStack)
    }

    @Test
    fun openImport_shortlistOpen_goesBackToIt() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)
        navigator.navigate(from = PlanKey, to = shortlist)
        navigator.navigate(from = shortlist, to = eventA)

        navigator.openImport(import)
        navigator.openImport(import)
        assertEquals(TopLevelDestination.Plan, navigator.selected)
        assertEquals(listOf(PlanKey, shortlist, eventA, import), navigator.backStack)

        navigator.goBack()
        assertEquals(listOf(PlanKey, shortlist, eventA), navigator.backStack)
    }

    @Test
    fun openRoot_afterAnImportFromTheSettingsOfNow_goesBackToNowItself() {
        navigator.select(TopLevelDestination.Now)
        navigator.navigate(from = NowKey, to = SettingsKey)
        navigator.navigate(from = SettingsKey, to = ImportSourceKey)
        navigator.openImport(import)

        navigator.goBack()
        assertEquals(listOf(NowKey, SettingsKey, ImportSourceKey), navigator.backStack)

        navigator.openImport(import)
        navigator.openRoot(TopLevelDestination.Plan)
        assertEquals(TopLevelDestination.Plan, navigator.selected)
        assertEquals(listOf(PlanKey), navigator.backStack)
        navigator.goBack()
        assertEquals(listOf(NowKey), navigator.backStack)
    }

    @Test
    fun openRoot_eventOpenInAnotherDestination_closesIt() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.openRoot(TopLevelDestination.Plan)
        navigator.select(TopLevelDestination.Schedule)

        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    @Test
    fun openEvent_whateverIsOpen_goesBackToIt() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.openEvent(eventB)
        // A second reminder for the same event.
        navigator.openEvent(eventB)
        assertEquals(TopLevelDestination.Schedule, navigator.selected)
        assertEquals(listOf(ScheduleKey, eventA, eventB), navigator.backStack)

        navigator.openEvent(eventA)
        assertEquals(listOf(ScheduleKey, eventB, eventA), navigator.backStack)
        navigator.goBack()
        navigator.goBack()
        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    @Test
    fun select_settingsOpen_closesThem() {
        navigator.select(TopLevelDestination.Plan)
        navigator.navigate(from = PlanKey, to = SettingsKey)
        navigator.navigate(from = SettingsKey, to = LicensesKey)

        navigator.select(TopLevelDestination.Schedule)
        assertEquals(listOf(ScheduleKey), navigator.backStack)
        navigator.select(TopLevelDestination.Plan)
        assertEquals(listOf(PlanKey), navigator.backStack)
    }

    @Test
    fun goBack_settingsWereOpenInNow_showsNowItself() {
        navigator.select(TopLevelDestination.Now)
        navigator.navigate(from = NowKey, to = SettingsKey)
        navigator.select(TopLevelDestination.Plan)
        navigator.goBack()

        assertEquals(TopLevelDestination.Now, navigator.selected)
        assertEquals(listOf(NowKey), navigator.backStack)
    }

    @Test
    fun navigate_toTopLevel_closesThePagesThatAreLeft() {
        navigator.navigate(from = ScheduleKey, to = SettingsKey)
        navigator.navigate(from = SettingsKey, to = PlanKey)
        navigator.select(TopLevelDestination.Schedule)

        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    @Test
    fun closeEventsOutOfSight_eventsInTwoDestinations_leavesTheOneInView() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.select(TopLevelDestination.Plan)
        navigator.navigate(from = PlanKey, to = eventB)
        navigator.closeEventsOutOfSight()

        assertEquals(listOf(PlanKey, eventB), navigator.backStack)
        navigator.select(TopLevelDestination.Schedule)
        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    /** Beside the list on a large screen, where the bar stays in reach. */
    @Test
    fun select_eventOpen_keepsIt() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.select(TopLevelDestination.Plan)
        navigator.select(TopLevelDestination.Schedule)

        assertEquals(listOf(ScheduleKey, eventA), navigator.backStack)
    }

    @Test
    fun select_selectedDestination_returnsToItsRoot() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.navigate(from = eventA, to = SettingsKey)
        navigator.select(TopLevelDestination.Schedule)

        assertEquals(listOf(ScheduleKey), navigator.backStack)
    }

    @Test
    fun close_shortlistWithEventBesideIt_closesBoth() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)
        navigator.navigate(from = PlanKey, to = shortlist)
        navigator.navigate(from = shortlist, to = eventA)
        navigator.close(shortlist)
        assertEquals(listOf(PlanKey), navigator.backStack)

        // A second tap while the screen is leaving.
        navigator.close(shortlist)
        assertEquals(listOf(PlanKey), navigator.backStack)
        assertEquals(TopLevelDestination.Plan, navigator.selected)
    }

    @Test
    fun goBack_shortlistWithEventBesideIt_closesTheEvent() {
        navigator.navigate(from = ScheduleKey, to = PlanKey)
        navigator.navigate(from = PlanKey, to = shortlist)
        navigator.navigate(from = shortlist, to = eventA)
        navigator.goBack()

        assertEquals(listOf(PlanKey, shortlist), navigator.backStack)
    }

    @Test
    fun openSearch_eventOpenInTheSchedule_showsTheScheduleItself() {
        navigator.navigate(from = ScheduleKey, to = eventA)
        navigator.select(TopLevelDestination.Plan)
        navigator.openSearch("fork")

        assertEquals(TopLevelDestination.Schedule, navigator.selected)
        assertEquals(listOf(ScheduleKey), navigator.backStack)
        assertEquals("fork", navigator.search)
        navigator.onSearchShown()
        assertEquals(null, navigator.search)
    }

    @Test
    fun goBack_rootOfOtherDestination_returnsToStart() {
        navigator.select(TopLevelDestination.Plan)
        navigator.goBack()

        assertEquals(TopLevelDestination.Now, navigator.selected)
    }
}
