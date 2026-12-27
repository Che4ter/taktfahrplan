package app.taktfahrplan.navigation

import android.os.Bundle
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.AppContainer
import app.taktfahrplan.FakeDataContainer
import app.taktfahrplan.MainActivity
import app.taktfahrplan.TestApplication
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.isScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.TimeZone
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The start screen in the whole app, with the schedule of the congress. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class NowNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var clock = FakeClock(Instant.parse("2026-12-27T14:04:00+01:00"))
    private val container by lazy {
        AppContainer(FakeDataContainer(FakeScheduleRepository(congressSessions(), congressRooms(), clock), clock), clock)
    }

    private fun launch(savedState: Bundle? = null): ActivityController<MainActivity> {
        ApplicationProvider.getApplicationContext<TestApplication>().container = container
        val activity = Robolectric.buildActivity(MainActivity::class.java)
        return (if (savedState == null) activity.setup() else activity.setup(savedState))
            .also { waitFor(isScreen("Now")) }
    }

    @Test
    fun now_scrolledThenEventThenBackThenRotated_isWhereItWas() {
        val activity = launch()
        waitFor(hasText("Starting soon"))
        list().performScrollToNode(hasText("Running now"))
        val position = scrollPosition()
        val row = hasContentDescription("Plan “", substring = true)
        val title = composeRule.onAllNodes(row).fetchSemanticsNodes()[1]
            .config[SemanticsProperties.ContentDescription].single()
            .removeSurrounding("Plan “", "”")

        composeRule.onNode(hasText(title) and hasClickAction()).performClick()
        waitFor(isScreen(title))
        composeRule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        waitFor(hasText("Running now"))
        assertTrue(position > 0)
        assertEquals(position, scrollPosition())

        rotate(activity, "w891dp-h411dp-land-420dpi")
        assertTrue(scrollPosition() > 0)
        rotate(activity, "w411dp-h891dp-port-420dpi")
        composeRule.onNodeWithText("Running now").assertIsDisplayed()
    }

    private fun rotate(activity: ActivityController<MainActivity>, qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        activity.configurationChange().visible()
        composeRule.waitForIdle()
    }

    @Test
    fun now_processDeath_keepsRoomAndChoices() {
        val activity = launch()
        waitFor(hasText("1 h"))
        composeRule.onNodeWithText("1 h").performClick()
        composeRule.onNodeWithContentDescription("Choose your room").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("access")
        composeRule.onNode(hasText("access") and !hasSetTextAction()).performClick()
        waitFor(hasText("access · A4"))

        val saved = Bundle()
        activity.pause().stop().saveInstanceState(saved).destroy()
        launch(saved)

        waitFor(hasText("access · A4"))
        composeRule.onNodeWithText("1 h").assertIsSelected()
    }

    /** The timers of the phone stand still while it sleeps, so they are still in the minute in which the screen went off. */
    @Test
    fun now_phoneSlept_countsFromTheCurrentMinute() {
        val talk = congressSessions().filter { it.start > Instant.parse("2026-12-27T15:30:00+01:00") }.minBy { it.start }
        runBlocking { container.data.planRepository.setPick(talk.id, PickState.Going) }
        val zone = TimeZone.getDefault()
        val activity = launch()
        val startsIn = { duration: Duration -> hasContentDescription("Starts in", substring = true) and hasText(talk.title) and inMinutes(duration) }
        waitFor(startsIn(talk.start - clock.now()))

        try {
            activity.pause().stop()
            clock.advanceBy(50.minutes)
            // Also on arrival from far away the times are those of the congress.
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            activity.restart().start().resume()

            waitFor(startsIn(talk.start - clock.now()) and hasText(formatTime(talk.start), substring = true))
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    private fun inMinutes(duration: Duration) = hasContentDescription(
        duration.toComponents { hours, minutes, _, _ ->
            listOfNotNull(
                hours.takeIf { it > 0 }?.let { if (it == 1L) "1 hour" else "$it hours" },
                minutes.takeIf { it > 0 }?.let { if (it == 1) "1 minute" else "$it minutes" },
            ).joinToString()
        },
        substring = true,
    )

    @Test
    fun now_nothingPlanned_leadsToTheShortlistAndBack() {
        launch()
        waitFor(hasText("Shortlist"))

        composeRule.onNodeWithText("Shortlist").performClick()
        waitFor(isScreen("Shortlist"))
        composeRule.onNodeWithContentDescription("Close").performClick()

        waitFor(isScreen("Now"))
    }

    @Test
    fun now_beforeTheCongress_leadsToTheSchedule() {
        clock = FakeClock(Instant.parse("2026-12-26T14:00:00+01:00"))
        launch()
        waitFor(hasText("40C3 starts", substring = true))

        composeRule.onNode(hasText("Schedule") and hasClickAction() and !isSelectable()).performClick()

        waitFor(isScreen("Schedule"))
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun now_mediumWidth_opensEventsBesideTheList() {
        launch()
        waitFor(hasText("CDC Assemblies Intro"))

        composeRule.onNodeWithText("CDC Assemblies Intro").performScrollTo().performClick()

        waitFor(isScreen("CDC Assemblies Intro"))
        composeRule.onNode(isScreen("Now")).assertIsDisplayed()
    }

    private fun list() = composeRule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(VerticalScrollAxisRange))

    private fun scrollPosition() = list().fetchSemanticsNode().config[VerticalScrollAxisRange].value()

    /** Screens read their data in the background. */
    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}
