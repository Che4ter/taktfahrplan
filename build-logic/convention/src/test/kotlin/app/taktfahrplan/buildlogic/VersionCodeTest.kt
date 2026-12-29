package app.taktfahrplan.buildlogic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VersionCodeTest {
    @Test
    fun versionCodeOf_higherVersion_isAlwaysHigher() {
        val versions = listOf(
            "0.4.1-beta.1", "0.4.1", "0.4.2-beta.1", "0.4.2-beta.9", "0.4.2-beta.10", "0.4.2-beta.98", "0.4.2",
            "0.4.99", "0.5.0-beta.1", "0.5.0", "1.0.0-beta.1", "1.0.0", "99.99.99",
        )
        val codes = versions.map(::versionCodeOf)

        assertEquals(codes.sorted().distinct(), codes)
        assertEquals(40_199, versionCodeOf("0.4.1"))
    }

    @Test
    fun versionCodeOf_firstOfTheNewCodes_isHigherThanAllBefore() {
        val codeOf040 = 400

        assertEquals(true, versionCodeOf("0.4.1-beta.1") > codeOf040)
    }

    @Test
    fun versionCodeOf_anythingElse_isRefused() {
        listOf("", "1.2", "1.2.3.4", "1.2.100", "1.2.3-beta", "1.2.3-beta.0", "1.2.3-beta.99", "1.2.3-rc.1").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { versionCodeOf(it) }
        }
    }
}
