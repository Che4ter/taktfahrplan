package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class RepeatKeyTest {
    @Test
    fun repeatKey_dayMarkerAndNumber_areIgnored() {
        assertEquals("glory nails", keyOf("Glory Nails (Day 1)"))
        assertEquals("glory nails", keyOf("Glory Nails #2"))
    }

    @Test
    fun repeatKey_germanDayMarkerAndTrailingNumber_areIgnored() {
        assertEquals("löten für alle", keyOf("Löten für alle - Tag-3"))
        assertEquals("löten für alle", keyOf("Löten für alle 2"))
        assertEquals("löten für alle", keyOf("Löten für alle 2 (day2)"))
    }

    @Test
    fun repeatKey_punctuationAndSpacing_areCollapsed() {
        assertEquals("freifunk meet greet", keyOf("  Freifunk:  Meet & Greet! "))
    }

    @Test
    fun repeatKey_numberInsideTitle_isKept() {
        assertEquals("3d printing", keyOf("3D Printing"))
    }

    @Test
    fun repeatKey_wordEndingInTag_isNotADayMarker() {
        assertEquals("vortag 1 rückblick", keyOf("Vortag 1 Rückblick"))
        assertEquals("spaßtag", keyOf("Spaßtag 1"))
    }

    @Test
    fun repeatKey_digitsPartOfAName_areKept() {
        assertNotEquals(keyOf("Web2"), keyOf("Web3"))
        assertEquals("intro to 39c3", keyOf("Intro to 39C3"))
    }

    @Test
    fun repeatKey_trailingNumberAfterSpace_isIgnored() {
        assertEquals(keyOf("CCChoir Rehearsal 1"), keyOf("CCChoir Rehearsal 2"))
    }

    @Test
    fun repeatKey_mainStageDays_differ() {
        val second = repeatKeyOf(SessionId("a"), SessionKind.MainStage, "Lightning Talks – Tag 2")
        val third = repeatKeyOf(SessionId("b"), SessionKind.MainStage, "Lightning Talks – Tag 3")

        assertEquals("a", second)
        assertNotEquals(second, third)
    }

    /** Hosts add them and take them away again. */
    @Test
    fun repeatKey_noteAboutTheState_isIgnored() {
        val notes = listOf(
            "(FULL)", "[full]", "(Fully booked)", "(sold out!)", "(AUSGEBUCHT)", "(leider voll)", "(schon ausgebucht)", "(moved event)",
            "(moved)", "(verschoben)", "(Moved to Day 2)", "(NOW ON DAY 1)", "(jetzt um 14 Uhr)", "(cancelled)", "(abgesagt)",
        )
        for (note in notes) {
            assertEquals("halsbänder basteln", keyOf("Halsbänder basteln $note"), note)
            assertEquals("halsbänder basteln", keyOf("$note Halsbänder basteln"), note)
        }
        assertEquals(keyOf("How Megacorps Work (101)"), keyOf("How Megacorps Work (101) (FULL)"))
    }

    @Test
    fun repeatKey_otherWordsInBrackets_areKept() {
        assertEquals("full disclosure", keyOf("Full Disclosure"))
        assertEquals("yoga read full description", keyOf("Yoga (read full description)"))
        assertEquals("meetup lockpicking", keyOf("Meetup (Lockpicking)"))
        assertEquals("talk full version", keyOf("Talk (full version)"))
        assertEquals("nachts nowhere", keyOf("Nachts (nowhere)"))
    }

    @Test
    fun repeatKey_nothingLeftOfTitle_isSessionId() {
        for (title in listOf("", "  ", "Day 1", "#3", "!?", "(moved event)")) {
            assertEquals("a", repeatKeyOf(SessionId("a"), SessionKind.Workshop, title), title)
        }
    }

    private fun keyOf(title: String) = repeatKeyOf(SessionId("id"), SessionKind.SelfOrganized, title)
}
