package app.taktfahrplan.feature.event

import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.ui.markdown
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScheduleTextsTest {
    private val address = Regex("""\]\([^)]*\)*""")
    private val word = Regex("""[\p{L}\p{N}]+""")

    @Test
    fun markdown_everyTextOfTheSchedule_keepsItsWords() {
        val texts = congressSessions()
            .flatMap { listOf(it.abstract.de, it.abstract.en, it.description.de, it.description.en) }
            .filterNotNull()
        assertTrue(texts.size > 2_000)

        texts.forEach { text ->
            val shown = word.findAll(markdown(text).text).map { it.value }.toSet()
            val missing = word.findAll(text.replace(address, " ")).map { it.value }.filter { it !in shown }.toList()
            assertTrue("$missing is missing in: $text", missing.isEmpty())
        }
    }
}
