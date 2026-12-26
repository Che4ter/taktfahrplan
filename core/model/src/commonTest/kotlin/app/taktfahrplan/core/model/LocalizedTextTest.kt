package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalizedTextTest {
    private val both = LocalizedText(de = "Hallo", en = "Hello")

    @Test
    fun localizedText_germanTag_prefersGerman() {
        assertEquals("Hallo", both.resolve("de"))
        assertEquals("Hallo", both.resolve("de-CH"))
    }

    @Test
    fun localizedText_otherLanguage_prefersEnglish() {
        assertEquals("Hello", both.resolve("en"))
        assertEquals("Hello", both.resolve("fr-FR"))
    }

    @Test
    fun localizedText_missingLanguage_fallsBack() {
        assertEquals("Hello", LocalizedText(de = null, en = "Hello").resolve("de"))
        assertEquals("Hallo", LocalizedText(de = "Hallo", en = null).resolve("en"))
    }

    @Test
    fun localizedText_blankText_countsAsMissing() {
        assertEquals("Hello", LocalizedText(de = " ", en = "Hello").resolve("de"))
        assertNull(LocalizedText(de = "", en = " ").resolve("en"))
    }
}
