package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSession
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.core.model.matchedWith
import app.taktfahrplan.core.testing.congressSessions
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedSessionsParserTest {
    private val hub = "https://events.ccc.de/congress/2026/hub"

    private fun lecture(id: String, title: String, url: String) =
        """{"lecture_id":"$id","title":"$title","subtitle":"","day":1,"room":"Saal 1","slug":"$id-x","url":"$url",""" +
            """"abstract":"See $hub/event/other/","description":"---","starts_at":"2026-12-27T10:00:00Z",""" +
            """"recorded":true,"location":{"name":"Hall","geolocation":{"type":"Point","coordinates":[10.0,53.5]}}}"""

    private fun export(vararg lectures: String) = """{"lectures":[${lectures.joinToString(",")}]}"""

    @Test
    fun parseSharedSessions_json_hasSlugIdAndTitle() {
        val json = export(
            lecture("g1", "Über \\\"Züge\\\"", "$hub/event/trains/"),
            lecture("g2", "Shift", ""),
            lecture("g1", "Über", "$hub/en/event/trains/"),
        )

        assertEquals(
            listOf(
                SharedSession("trains", SessionId("g1"), "Über \"Züge\""),
                SharedSession(slug = null, SessionId("g2"), "Shift"),
            ),
            parseSharedSessions("\n $json").sessions,
        )
    }

    @Test
    fun parseSharedSessions_brokenOrOtherJson_givesNothing() {
        val json = export(lecture("g1", "Trains", "$hub/event/trains/"))
        listOf(
            json.dropLast(5),
            json.take(200),
            "{",
            "{}",
            """{"lectures":null}""",
            """{"lectures":[1]}""",
            """{"lectures":[]}""",
            """{"url":"$hub/event/trains/"}""",
            "{".repeat(100_000),
        ).forEach { assertEquals(SharedSessions.None, parseSharedSessions(it), it.take(100)) }
    }

    @Test
    fun parseSharedSessions_textWithBraceInTitle_isText() {
        assertEquals(
            listOf(SharedSession("braces", id = null, "{} considered harmful")),
            parseSharedSessions("{} considered harmful\n27.12.2026\n\n$hub/event/braces/").sessions,
        )
    }

    @Test
    fun parseSharedSessions_tooLong_saysThatSomethingIsMissing() {
        val text = "Trains\n\n$hub/event/trains/\n"
        assertEquals(1, parseSharedSessions(text.padEnd(1_000_000)).sessions.size)
        assertEquals(SharedSessions.TooLong, parseSharedSessions(text.padEnd(1_000_001)))
    }

    @Test
    fun parseSharedSessions_realSchedule_findsEverySession() {
        val talks = congressSessions().take(400)
        val asText = talks.joinToString("\n\n---\n\n") { "${it.title}\n27.12.2026, 11:00\n\n${it.hubUrl}" }
        assertEquals(talks, parseSharedSessions(asText).matchedWith(congressSessions()).found)
    }
}
