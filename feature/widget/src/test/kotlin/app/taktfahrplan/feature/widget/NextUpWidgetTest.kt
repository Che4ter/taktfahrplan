package app.taktfahrplan.feature.widget

import android.app.Activity
import android.content.Context
import android.widget.ListView
import androidx.compose.ui.unit.Dp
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
import org.xmlpull.v1.XmlPullParser

internal val Small = DpSize(170.dp, 110.dp)
internal val Medium = DpSize(320.dp, 230.dp)
internal val Large = DpSize(320.dp, 420.dp)

/** One row of a launcher is often this high. */
internal val OneRow = 102.dp

/** The smallest size that the launcher lets the visitor choose. */
internal fun Context.smallestWidget(): DpSize {
    val sizes = intArrayOf(android.R.attr.minResizeWidth, android.R.attr.minResizeHeight)
    val info = resources.getXml(R.xml.next_up_widget_info)
    while (info.eventType != XmlPullParser.START_TAG) info.next()
    val density = resources.displayMetrics.density
    return resources.obtainAttributes(info, sizes).use {
        DpSize((it.getDimension(0, 0f) / density).dp, (it.getDimension(1, 0f) / density).dp)
    }
}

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
    fun widget_oneRow_showsTheStage() = assertStageInOneRow(listOf(Small.width, NextUpWidget.SmallPreview.width, Large.width))

    @Test
    @Config(fontScale = 1.15f)
    fun widget_oneRowFontScale115_showsTheStage() = assertStageInOneRow()

    @Test
    @Config(fontScale = 1.3f)
    fun widget_oneRowFontScale130_showsTheStage() = assertStageInOneRow()

    private fun assertStageInOneRow(widths: List<Dp> = listOf(NextUpWidget.SmallPreview.width, Large.width)) {
        go(testTalk, from = access)

        widths.forEach { width ->
            val texts = activity.show(DpSize(width, OneRow)).texts()

            assertTrue("$width: $texts", "14:20 · fork · B7" in texts)
        }
    }

    @Test
    fun widget_flat_cutsNoStage() = assertNoStageIsCut(80.dp, 84.dp)

    @Test
    @Config(fontScale = 1.15f)
    fun widget_flatFontScale115_cutsNoStage() = assertNoStageIsCut(84.dp, 91.dp)

    @Test
    @Config(fontScale = 1.3f)
    fun widget_flatFontScale130_cutsNoStage() = assertNoStageIsCut(91.dp, 101.dp)

    private fun assertNoStageIsCut(lowest: Dp, highest: Dp) {
        // This title takes two lines beside the badge. Where they need the room of the stage, it is left out.
        go(testWorkshop, from = fork)
        listOf(lowest, highest, OneRow).forEach { height ->
            val view = activity.show(DpSize(Large.width, height))
            view.assertWhole("14:51")
            if (height == OneRow || view.texts().any { "15:00" in it }) view.assertWhole("15:00 · access")
        }

        // And this one takes only one.
        go(testTalk, from = access)
        listOf(lowest, highest).forEach { activity.show(DpSize(Large.width, it)).assertWhole("14:20 · fork") }
    }

    @Test
    fun widget_flatWithEstimate_showsTheWholeTime() = assertWholeEstimate()

    @Test
    @Config(fontScale = 1.3f)
    fun widget_flatWithEstimateFontScale130_showsTheWholeTime() = assertWholeEstimate()

    @Test
    @Config(qualifiers = "+de", fontScale = 1.15f)
    fun widget_flatWithEstimateGermanFontScale115_showsTheWholeTime() = assertWholeEstimate()

    private fun assertWholeEstimate() {
        go(testTalk, testWorkshop)
        app.clock.advanceBy(at("27T14:40") - app.clock.now())

        listOf(80.dp, 93.dp, OneRow, 110.dp).forEach { height ->
            listOf(NextUpWidget.SmallPreview.width, Large.width).forEach { width ->
                activity.show(DpSize(width, height)).assertWhole("14:51")
            }
        }
    }

    @Test
    @Config(fontScale = 1.3f)
    fun widget_flatFontScale130_showsTheWholeTime() {
        go(testTalk, from = access)

        activity.show(DpSize(Large.width, 80.dp)).assertWhole("14:11")
    }

    @Test
    @Config(fontScale = 2f)
    fun widget_smallestFontScale200_showsTheWholeTime() {
        go(testTalk, from = access)

        val smallest = app.smallestWidget()
        listOf(smallest, smallest.copy(height = 110.dp), smallest.copy(height = Large.height)).forEach { size ->
            activity.show(size).assertWhole("14:11")
        }
    }

    @Test
    fun widget_shortEstimate_isMarked() {
        go(testTalk, testWorkshop)
        app.clock.advanceBy(at("27T14:40") - app.clock.now())

        val narrow = activity.show(DpSize(130.dp, 110.dp))

        assertEquals("~14:51", narrow.texts().first())
        assertTrue(narrow.all().any { it.contentDescription == "Leave at about 14:51" })
    }

    @Test
    fun widget_place_isSpokenWithoutTheAbbreviation() {
        go(testTalk)

        val place = activity.show(Small).textView("14:20 · fork · B7")

        assertEquals("14:20, fork, B7", place.contentDescription.toString())
    }

    @Test
    fun widget_nothingLeftToday_showsWhatComesTomorrow() {
        val tomorrow = session("tomorrow", "28T11:00", "28T12:00", title = "Second day")
        app.schedule.serve(testSessions + tomorrow)
        runBlocking { app.schedule.sync() }
        go(tomorrow)

        activity.show(DpSize(Small.width, OneRow)).assertWhole("Mon 11:00: Second day")
    }

    @Test
    fun widget_onlyMaybes_countsThem() {
        runBlocking {
            app.plan.setPick(testTalk.id, PickState.Maybe)
            app.plan.setPick(testLate.id, PickState.Maybe)
        }

        assertEquals(listOf("Nothing else is firmly planned for today.", "2 × Maybe"), activity.show(Small).texts())
    }

    @Test
    fun widget_onlyMaybesLeft_showsWhatComesTomorrowToo() {
        val tomorrow = session("tomorrow", "28T11:00", "28T12:00", title = "Second day")
        app.schedule.serve(testSessions + tomorrow)
        runBlocking { app.schedule.sync() }
        go(tomorrow)
        runBlocking { app.plan.setPick(testLate.id, PickState.Maybe) }

        val texts = activity.show(Large).texts()
        assertTrue(texts.toString(), testLate.title in texts && "Mon 11:00: Second day" in texts)
    }

    @Test
    fun widget_maybes_areInTheList() {
        go(testTalk)
        runBlocking { app.plan.setPick(testLate.id, PickState.Maybe) }

        listOf(Medium, Large).forEach { size ->
            val texts = activity.show(size).texts()
            assertTrue(texts.toString(), testLate.title in texts && texts.any { it.startsWith("Maybe · ") })
        }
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
            activity.show(size).assertWhole("Schedule")
        }
    }

    @Test
    fun widget_emptyPlanInEveryLanguage_showsTheWholeButton() = assertWholeButtons()

    @Test
    @Config(fontScale = 1.3f)
    fun widget_emptyPlanInEveryLanguageFontScale130_showsTheWholeButton() = assertWholeButtons()

    private fun assertWholeButtons() {
        val buttons = mapOf(
            "en" to "Schedule", "de" to "Programm", "es" to "Programa", "fr" to "Programme",
            "it" to "Programma", "nl" to "Programma", "pl" to "Program",
        )
        buttons.forEach { (language, button) -> inLanguage(language).show(Small).assertWhole(button) }
    }

    /** The badge has a time of day below its words, not a duration. */
    @Test
    fun widget_justStartedInEveryLanguage_saysSinceWhen() {
        go(testTalk, from = access)
        app.clock.advanceBy(at("27T14:22") - app.clock.now())

        val labels = mapOf(
            "en" to "started at", "de" to "läuft seit", "es" to "en curso\ndesde las", "fr" to "depuis",
            "it" to "in corso\ndalle", "nl" to "bezig sinds", "pl" to "trwa od",
        )
        labels.forEach { (language, label) ->
            assertEquals(language, listOf(label, "14:20"), inLanguage(language).show(DpSize(Large.width, 110.dp)).texts().take(2))
        }
    }

    @Test
    fun widget_estimateInEveryLanguage_isOneSentence() {
        go(testTalk, testWorkshop)
        app.clock.advanceBy(at("27T14:40") - app.clock.now())

        val sentences = mapOf(
            "en" to "Leave at about 14:51", "de" to "Los etwa um 14:51", "es" to "Sal hacia las 14:51", "fr" to "Pars vers 14:51",
            "it" to "Parti verso le 14:51", "nl" to "Vertrek rond 14:51", "pl" to "Wyjdź około 14:51",
        )
        sentences.forEach { (language, sentence) ->
            val spoken = inLanguage(language).show(Small).all().mapNotNull { it.contentDescription?.toString() }
            assertTrue("$language: $spoken", sentence in spoken)
        }
    }

    private fun inLanguage(language: String): Activity {
        RuntimeEnvironment.setQualifiers("+$language")
        app.restart()
        return emptyActivity()
    }

    @Test
    @Config(fontScale = 1.15f)
    fun widget_largeFontScale115_showsTheTimesInOneLine() = assertWholeTimes()

    @Test
    @Config(fontScale = 1.3f)
    fun widget_largeFontScale130_showsTheTimesInOneLine() = assertWholeTimes()

    private fun assertWholeTimes() {
        go(testTalk, testWorkshop, testLate)

        val view = activity.show(Large)

        listOf("15:00", "16:00", "20:00", "21:00").forEach { view.assertWhole(it) }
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

    private fun go(vararg sessions: Session, from: Room? = null) = runBlocking {
        if (from != null) app.position.setRoom(from.id)
        sessions.forEach { app.plan.setPick(it.id, PickState.Going) }
    }
}
