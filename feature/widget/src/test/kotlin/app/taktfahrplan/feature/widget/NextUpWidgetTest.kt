package app.taktfahrplan.feature.widget

import android.widget.ListView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

internal val Small = DpSize(170.dp, 110.dp)
internal val Medium = DpSize(320.dp, 230.dp)
internal val Large = DpSize(320.dp, 420.dp)

/** What a launcher gets to show, and what happens at a tap. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class NextUpWidgetTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val activity = emptyActivity()

    @Test
    fun widget_small_showsTheNextEventAndTheTimeToLeave() {
        go(testTalk, testLate, from = access)

        assertEquals(listOf("Leave at 14:11", "Opening ceremony", "14:20 · fork · B7"), activity.show(Small).texts())
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun widget_german_hasGermanTexts() {
        go(testTalk, from = access)

        assertEquals("Los um 14:11", activity.show(Small).texts().first())
    }

    @Test
    fun widget_medium_showsTheNextThree() {
        go(testTalk, testWorkshop, testLate)

        val texts = activity.show(Medium).texts()

        assertTrue("$texts", texts.containsAll(listOf("Opening ceremony", "Lockpicking for beginners", "Hacker Jeopardy")))
        assertTrue("$texts", texts.none { "free" in it })
    }

    @Test
    fun widget_large_showsTheGaps() {
        go(testTalk, testWorkshop, testLate)

        val texts = activity.show(Large).texts()

        assertTrue("$texts", "4\u00A0h free" in texts)
    }

    @Test
    fun widget_longTitle_getsTwoLinesInEverySize() {
        val long = testTalk.copy(title = "What we learned from ".repeat(6).take(120))
        app.schedule.serve(listOf(long, testWorkshop, testLate))
        runBlocking { app.schedule.sync() }
        go(long, from = access)

        listOf(Small, Medium, Large).forEach { size ->
            val title = activity.show(size).textView(long.title)
            assertTrue("$size: ${title.maxLines} lines", title.maxLines >= 2)
            assertTrue("$size: only ${title.lineCount} lines", title.lineCount >= 2)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-420dpi", fontScale = 2f)
    fun widget_fontScale200_keepsTheTimeAndTheTitle() {
        go(testTalk, testWorkshop, testLate, from = access)

        val small = activity.show(Small)
        // The words before the time do not fit, so a picture stands for them.
        assertEquals(listOf("14:11", "Opening ceremony", "14:20 · fork · B7"), small.texts())
        assertEquals(0, small.textView("14:11").layout.getEllipsisCount(0))
        assertTrue(small.all().any { it.contentDescription == "Leave at 14:11" })
        listOf(Medium, Large).forEach { size ->
            val view = activity.show(size)
            val list = view.all().filterIsInstance<ListView>().single()
            assertTrue("$size: ${view.texts()}", view.texts().containsAll(listOf("Leave at 14:11", "Opening ceremony")))
            assertTrue("$size: only ${list.count} items", list.count >= 3)
        }
    }

    @Test
    fun widget_place_isSpokenWithoutTheAbbreviation() {
        go(testTalk)

        val place = activity.show(Small).textView("14:20 · fork · B7")

        assertEquals("14:20, fork, B7", place.contentDescription.toString())
    }

    @Test
    fun widget_onlyMaybes_countsThem() {
        runBlocking {
            app.plan.setPick(testTalk.id, PickState.Maybe)
            app.plan.setPick(testLate.id, PickState.Maybe)
        }

        assertEquals(listOf("Nothing else is planned for today.", "2 × Maybe"), activity.show(Small).texts())
    }

    @Test
    fun widget_tapOnEvent_opensEvent() {
        go(testTalk, testWorkshop, testLate)

        listOf(Small, Medium, Large).forEach { size ->
            val opened = activity.tap(activity.show(size), "Opening ceremony")

            assertEquals("$size", "event" to "talk", opened.action to opened.getStringExtra("id"))
        }
        assertEquals("workshop", activity.tap(activity.show(Large), "Lockpicking for beginners").getStringExtra("id"))
    }

    @Test
    fun widget_tapOnOwnEntry_opensThePlan() {
        runBlocking { app.plan.saveOwn(own("Dinner", "27T18:00", "27T19:00")) }

        assertEquals("plan", activity.tap(activity.show(Small), "Dinner").action)
    }

    @Test
    fun widget_tapOnGap_opensNow() {
        go(testWorkshop, testLate)

        assertEquals("now", activity.tap(activity.show(Large), "4\u00A0h free").action)
    }

    @Test
    fun widget_tapOnEmptyPlan_opensTheSchedule() {
        assertEquals("schedule", activity.tap(activity.show(Small), "Your plan is still empty.").action)
    }

    private fun go(vararg sessions: Session, from: Room? = null) = runBlocking {
        if (from != null) app.position.setRoom(from.id)
        sessions.forEach { app.plan.setPick(it.id, PickState.Going) }
    }
}
    /** Only a real touch shows who takes it. */
    @Test
    fun widget_touchBelowTheEvents_opensNow() {
        go(testTalk)

        listOf(Medium, Large).forEach { size ->
            assertEquals("$size", "now", activity.touch(activity.show(size), aboveBottom = 30.dp)?.action)
        }
    }

    private fun go(vararg sessions: Session, from: Room? = null) = runBlocking {
        if (from != null) app.position.setRoom(from.id)
        sessions.forEach { app.plan.setPick(it.id, PickState.Going) }
    }
}
    /** Only a real touch shows who takes it. */
    @Test
    fun widget_touchBelowTheEvents_opensNow() {
        go(testTalk)

        listOf(Medium, Large).forEach { size ->
            assertEquals("$size", "now", activity.touch(activity.show(size), aboveBottom = 30.dp)?.action)
        }
    }

    @Test
    fun widget_emptyPlanFlat_showsTheWholeButton() {
        listOf(DpSize(170.dp, OneRow), DpSize(Large.width, 80.dp)).forEach { size ->
            activity.show(size).assertWhole("Open the schedule")
        }
    }

    /** What does not fit can be scrolled to. */
    @Test
    @Config(fontScale = 2f)
    fun widget_longMessage_isNotShortened() {
        app.plan.unreadable = true

        val view = activity.show(Small)

        val list = view.all().filterIsInstance<ListView>().single()
        val message = list.textView("Your plan could not be read. Open the app to try again.")
        assertTrue("${message.lineCount} lines", message.lineCount > 3)
        assertEquals(0, message.layout.getEllipsisCount(message.lineCount - 1))
        assertEquals("now", activity.tap(view, message.text.toString()).action)
    }

