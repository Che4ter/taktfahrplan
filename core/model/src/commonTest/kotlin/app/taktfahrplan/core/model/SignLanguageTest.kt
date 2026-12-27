package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignLanguageTest {
    private fun isSigned(en: String? = null, de: String? = null): Boolean =
        session("talk", "12:00", "13:00").copy(description = LocalizedText(de, en)).isSigned

    @Test
    fun isSigned_promise_counts() {
        assertTrue(isSigned(en = "This talk will be interpreted into German Sign Language (DGS)."))
        assertTrue(isSigned(en = "About QR codes.\n\nIt is live interpreted into DGS."))
        assertTrue(isSigned(de = "Der Vortrag wird in Deutsche Gebärdensprache übersetzt. Vielleicht kommt ein Gast."))
        assertTrue(isSigned(de = "Mit Verdolmetschung in DGS."))
    }

    @Test
    fun isSigned_promiseInOneLanguage_isEnough() {
        assertTrue(isSigned(en = "This will be interpreted into DGS.", de = "This talk will likely be interpreted into DGS, pending confirmation."))
    }

    @Test
    fun isSigned_onlyAGuess_doesNotCount() {
        assertFalse(isSigned(en = "This talk will likely be interpreted into German Sign Language (DGS), pending confirmation."))
        assertFalse(isSigned(en = "We hope that it will be interpreted into DGS."))
        assertFalse(isSigned(de = "Der Vortrag wird voraussichtlich in DGS gedolmetscht."))
        assertFalse(isSigned(de = "Der Vortrag wird nicht in DGS übersetzt."))
    }

    @Test
    fun isSigned_eventAboutSignLanguage_doesNotCount() {
        assertFalse(isSigned(en = "Learn your first words of German Sign Language (DGS)."))
        assertFalse(isSigned(de = "Deutsche Gebärdensprache kennenlernen. Der Workshop wird auf Englisch übersetzt."))
        assertFalse(isSigned())
    }

    @Test
    fun filter_onlySigned_keepsWhatIsSigned() {
        val signed = session("signed", "12:00", "13:00").copy(abstract = LocalizedText(de = null, en = "It will be interpreted into DGS."))
        val sessions = listOf(signed, session("other", "12:00", "13:00"))
        val filter = ScheduleFilter(onlySigned = true)

        assertEquals(listOf(signed), sessions.filteredBy(filter, Plan(emptyMap(), emptyList(), emptySet()), emptyMap()))
        assertEquals(1, filter.activeCount)
    }
}
