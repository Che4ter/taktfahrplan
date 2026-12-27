package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SharedSessionsTest {
    private val hub = "https://events.ccc.de/congress/2026/hub"

    private fun block(title: String, slug: String) =
        "$title\nSonntag, 27. Dezember 2026, 11:00 MEZ (Europe/Berlin), Saal 1\n\n$hub/event/$slug/"

    private fun reference(slug: String?, title: String?) = SharedSession(slug, id = null, title)

    @Test
    fun parseSharedText_severalSessions_areInOrder() {
        val text = listOf(block("Eröffnung", "opening"), block("Wörter & Züge", "words"), block("Lego", "lego"))
            .joinToString("\n\n---\n\n")

        assertEquals(
            listOf(reference("opening", "Eröffnung"), reference("words", "Wörter & Züge"), reference("lego", "Lego")),
            parseSharedText(text).sessions,
        )
        assertEquals(parseSharedText(text), parseSharedText(text.replace("\n", "\r\n")))
    }

    @Test
    fun parseSharedText_oneSessionWithStreamLinks_ignoresThem() {
        val text = block("Eröffnung", "opening") +
            "\nLive https://streaming.media.ccc.de/40c3/\nhttps://media.ccc.de/c/40c3\n\n#40c3 #fahrplan"

        assertEquals(listOf(reference("opening", "Eröffnung")), parseSharedText(text).sessions)
    }

    @Test
    fun parseSharedText_duplicates_areFoundOnce() {
        val text = listOf(block("Lego", "lego"), block("Yoga", "yoga"), block("Lego", "lego")).joinToString("\n\n---\n\n")

        assertEquals(listOf("lego", "yoga"), parseSharedText(text).sessions.map { it.slug })
    }

    @Test
    fun parseSharedText_dividerOrAddressInTitle_belongsToTheTitle() {
        val titles = listOf("Was kommt --- danach?", "--- und jetzt", "$hub/event/other/ erklärt", "Über https://example.org")
        val text = titles.mapIndexed { index, title -> block(title, "talk-$index") }.joinToString("\n\n---\n\n")

        assertEquals(titles.mapIndexed { index, title -> reference("talk-$index", title) }, parseSharedText(text).sessions)
    }

    @Test
    fun parseSharedText_blockWithoutAddress_keepsItsTitle() {
        val text = block("Lego", "lego") + "\n\n---\n\nSchicht am Einlass\nSonntag, 27. Dezember 2026, 11:00 MEZ"

        assertEquals(listOf(reference("lego", "Lego"), reference(null, "Schicht am Einlass")), parseSharedText(text).sessions)
    }

    @Test
    fun parseSharedText_titleLikeAnAddressPart_isNoDuplicate() {
        val text = block("Legos", "lego") + "\n\n---\n\nlego\nSonntag, 27. Dezember 2026, 11:00 MEZ"

        assertEquals(listOf(reference("lego", "Legos"), reference(null, "lego")), parseSharedText(text).sessions)
    }

    @Test
    fun parseSharedText_onlyAddresses_haveNoTitle() {
        assertEquals(listOf(reference("lego", null)), parseSharedText("$hub/event/lego/").sessions)
        assertEquals(
            listOf(reference("lego", null), reference("yoga", null)),
            parseSharedText("$hub/event/lego/\n$hub/event/yoga/").sessions,
        )
    }

    @Test
    fun parseSharedText_foreignText_givesNothing() {
        listOf(
            "",
            " \n\n",
            "---",
            "Einkaufen\n---\nMilch\n\nhttps://example.org/event/milk/",
            "https://media.ccc.de/v/39c3-opening",
        ).forEach { assertEquals(SharedSessions.None, parseSharedText(it), it) }
    }

    @Test
    fun parseSharedText_moreThanTheLimit_countsTheRest() {
        val text = (1..MAX_SHARED_SESSIONS + 3).joinToString("\n\n---\n\n") { block("Talk $it", "talk-$it") }

        val shared = parseSharedText(text)
        assertEquals(MAX_SHARED_SESSIONS, shared.sessions.size)
        assertEquals(3, shared.omitted)
    }

    @Test
    fun parseSharedText_longValues_areLimited() {
        val shared = parseSharedText(block("T".repeat(5_000), "lego") + "\n\n---\n\n" + block("Yoga", "s".repeat(5_000)))

        assertEquals(listOf(reference("lego", "T".repeat(200)), reference(null, "Yoga")), shared.sessions)
    }

    @Test
    fun of_moreTextThanTheLimit_countsTheRest() {
        val sessions = (100..400).map { SharedSession("$it".padEnd(200, 's'), SessionId("i".repeat(200)), "t".repeat(200)) }

        // Each has 600 characters.
        assertEquals(SharedSessions(sessions.take(166), omitted = 135), SharedSessions.of(sessions))
    }

    @Test
    fun hubEventSlug_onlyEventsOfThisCongress() {
        listOf("event/a-b_c", "event/a-b_c/", "en/event/a-b_c/", "de/event/a-b_c", "event/a-b_c/?from=app", "event/a-b_c#top")
            .forEach { assertEquals("a-b_c", hubEventSlug("$hub/$it"), it) }
        listOf(
            "$hub/",
            "$hub/event/",
            "$hub/assembly/lego/",
            "$hub/event/lego/edit/",
            "https://events.ccc.de/congress/2025/hub/event/lego/",
            "https://events.ccc.de.example.org/congress/2026/hub/event/lego/",
            "https://example.org/?to=$hub/event/lego/",
            "$hub/event/lego/ hello",
        ).forEach { assertNull(hubEventSlug(it), it) }
    }

    @Test
    fun matchedWith_slugThenId_findsTheSessions() {
        val lego = PlanFixtures.session("1", "10:00", "11:00").copy(hubUrl = "$hub/event/lego/")
        val yoga = PlanFixtures.session("2", "10:00", "11:00").copy(hubUrl = "$hub/event/yoga/")
        val other = PlanFixtures.session("3", "10:00", "11:00").copy(hubUrl = "")
        val unknown = SharedSession("gone", SessionId("9"), "Gone")
        val shared = SharedSessions(
            listOf(
                SharedSession("yoga", lego.id, "The address counts"),
                unknown,
                SharedSession("renamed", other.id, title = null),
                SharedSession(slug = null, yoga.id, "Again"),
            ),
        )

        assertEquals(SharedMatches(listOf(yoga, other), listOf(unknown)), shared.matchedWith(listOf(lego, yoga, other)))
    }

    @Test
    fun matchedWith_onlyATitle_isMissing() {
        val shift = reference(null, "Shift")
        assertEquals(
            SharedMatches(emptyList(), listOf(shift)),
            SharedSessions(listOf(shift)).matchedWith(listOf(PlanFixtures.session("1", "10:00", "11:00").copy(title = "Shift"))),
        )
    }
}
