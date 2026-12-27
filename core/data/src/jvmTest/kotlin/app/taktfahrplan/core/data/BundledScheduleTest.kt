package app.taktfahrplan.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class BundledScheduleTest {
    @Test
    fun bundledSchedule_isWholeAndFromThisCongress() {
        val bundle = readBundledSchedule()

        assertTrue(bundle.schedule.sessions.size > 1000, "${bundle.schedule.sessions.size} sessions")
        assertEquals(emptySet(), bundle.schedule.skipped)
        assertTrue(bundle.schedule.sessions.any { it.speakers.isNotEmpty() && it.description.en != null })
        assertTrue(bundle.from > Instant.parse("2026-12-26T00:00:00Z"))
    }
}
