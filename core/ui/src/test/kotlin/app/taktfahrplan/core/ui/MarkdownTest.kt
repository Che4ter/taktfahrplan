package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val LONG = 100_000

@RunWith(RobolectricTestRunner::class)
class MarkdownTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun markdown_plainText_staysAsItIs() {
        assertEquals("Snacks & drinks, 5 * 3 * 2 = 30, snake_case_name", markdown("Snacks & drinks, 5 * 3 * 2 = 30, snake_case_name").text)
    }

    @Test
    fun markdown_paragraphs_areSeparated() {
        assertEquals("One\nstill one\nTwo", markdown("One  \r\nstill one\r\n\r\n\r\nTwo\n").text)
    }

    @Test
    fun markdown_emphasis_isStyled() {
        val result = markdown("A **bold** and *slanted* and _also_ and ***both*** and **bold with _slanted_**.")

        assertEquals("A bold and slanted and also and both and bold with slanted.", result.text)
        assertEquals(listOf("bold", "both", "bold with slanted"), result.bold())
        assertEquals(listOf("slanted", "also", "both", "slanted"), result.slanted())
    }

    @Test
    fun markdown_heading_isBold() {
        val result = markdown("# About C#\nText\n### Next ###")

        assertEquals("About C#\nText\nNext", result.text)
        assertEquals(listOf("About C#", "Next"), result.bold())
    }

    @Test
    fun markdown_lists_indentTheirItems() {
        val result = markdown("Bring:\n* a laptop\n  with power\n  - a cable\n* time\n\n1. First\n2) Second")

        assertEquals("Bring:\na laptop\nwith power\na cable\ntime\n1. First\n2) Second", result.text)
        val indents = result.paragraphStyles.filter { it.item.textIndent != null }
            .associate { result.text.substring(it.start, it.end) to it.item.textIndent!!.restLine.value }
        assertEquals(
            setOf("a laptop\nwith power", "a cable", "time", "1. First", "2) Second"),
            indents.keys,
        )
        assertTrue(indents.getValue("a cable") > indents.getValue("time"))
    }

    @Test
    fun markdown_deeplyNestedList_stopsIndenting() {
        val result = markdown((0..50).joinToString("\n") { "  ".repeat(it) + "- item$it" })

        assertEquals((0..50).joinToString("\n") { "item$it" }, result.text)
        val indents = result.paragraphStyles.mapNotNull { it.item.textIndent?.restLine?.value }.distinct()
        assertTrue("$indents", indents.size in 2..5)
    }

    @Test
    fun markdown_link_opensItsAddress() {
        val result = markdown("See [the **wiki**](https://example.org/a_(b)?c=1).")

        assertEquals("See the wiki.", result.text)
        assertEquals(listOf("the wiki" to "https://example.org/a_(b)?c=1"), result.links())
        assertEquals(listOf("wiki"), result.bold())
    }

    @Test
    fun markdown_bareAddress_isALink() {
        val result = markdown("At https://example.org/x, (http://a.example) and _http://b.example_ and xhttp://c.example")

        assertEquals("At https://example.org/x, (http://a.example) and http://b.example and xhttp://c.example", result.text)
        assertEquals(listOf("https://example.org/x", "http://a.example", "http://b.example"), result.links().map { it.second })
    }

    @Test
    fun markdown_linkInsideBrokenLink_works() {
        val result = markdown("\"[Cruise]([url](https://example.org/cruise/))\"")

        assertEquals("\"[Cruise](url)\"", result.text)
        assertEquals(listOf("url" to "https://example.org/cruise/"), result.links())
    }

    @Test
    fun markdown_otherSchemes_showOnlyTheLabel() {
        val hostile = listOf(
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            "data:text/html;base64,PHNjcmlwdD4=",
            "file:///etc/hosts",
            "intent://x#Intent;scheme=http;end",
            "mailto:name@example.org",
            "//example.org/congress/2026/hub/",
            "#top",
        )

        hostile.forEach { address ->
            val result = markdown("Click [here]($address)!")
            assertEquals("Click here!", result.text)
            assertEquals(emptyList<Pair<String, String>>(), result.links())
        }
    }

    @Test
    fun markdown_pathOfTheHub_opensTheHub() {
        val result = markdown("See [this](/congress/2026/hub/en/event/lego/) and [that](/\\example.org)")

        assertEquals("See this and that", result.text)
        assertEquals(
            listOf(
                "this" to "https://events.ccc.de/congress/2026/hub/en/event/lego/",
                "that" to "https://events.ccc.de/\\example.org",
            ),
            result.links(),
        )
    }

    @Test
    fun markdown_labelOfAnotherHost_showsTheRealAddress() {
        val real = "https://other.example/x"
        listOf(
            "https://events.ccc.de", "HTTP://events.ccc.de/hub", "events.ccc.de", "**events.ccc.de**/hub", "www.ccc.de",
            "see https://events.ccc.de", "https://other.example.events.ccc.de", "https://events.ccc.de\\@other.example",
        ).forEach { assertEquals(it, listOf(real to real), markdown("[$it]($real)").links()) }
    }

    @Test
    fun markdown_hostThatOnlyBeginsLikeTheLabel_showsTheRealAddress() {
        listOf(
            "https://events.ccc.de_x.evil.example/",
            "https://events.ccc.de%2eevil.example/",
            "https://evil.example/?from=http://events.ccc.de",
            "https://events.ccc.de\u3002evil.example/",
        ).forEach { real ->
            listOf("https://events.ccc.de", "events.ccc.de", "see events.ccc.de/hub for more", "(events.ccc.de)").forEach {
                assertEquals("$it $real", listOf(real to real), markdown("[$it]($real)").links())
            }
        }
    }

    @Test
    fun markdown_labelOfTheSameHostOrNone_stays() {
        val address = "https://www.other.example:443/x?a=b.example"
        listOf(
            "other.example", "https://other.example", "www.Other.example/y", "Slides e. V.", "Version 1.2", "and/or", "v2.0",
            "see other.example, page 2", "https://other.example/file.html", "(https://other.example).",
            "@user.example",
        ).forEach { assertEquals(it, listOf(it to address), markdown("[$it]($address)").links()) }
    }

    @Test
    fun isHubUrl_onlyTheHostOfTheHub() {
        assertTrue(isHubUrl("https://events.ccc.de/congress/2026/hub/event/lego/"))
        listOf(
            "", "http://events.ccc.de/", "https://events.ccc.de.example.org/", "https://events.ccc.de@example.org/",
            "https://example.org/https://events.ccc.de/", "https://events.ccc.de:8080/", "https://events.ccc.de/a b",
        ).forEach { assertEquals(it, false, isHubUrl(it)) }
    }

    @Test
    fun markdown_bracketsWithoutAddress_stayText() {
        listOf("[Alex](they/them)", "[ ] (todo)", "a[0]", "[x](", "[x]()", "](http://a b)").forEach {
            assertEquals(it, markdown(it).text)
        }
    }

    @Test
    fun markdown_unclosedMarkers_stayText() {
        listOf("**404: PURPOSE", "Kram* erledigen", "a ** b", "_", "*", "****", "[[[", "((", "`", "\\", "~~x~~", "<update> x").forEach {
            val result = markdown(it)
            assertEquals(it, result.text)
            assertEquals(emptyList<String>(), result.bold() + result.slanted())
        }
    }

    @Test
    fun markdown_genderStars_stayText() {
        val text = "Für Taucher*innen und Nicht-Taucher*innen"

        assertEquals(AnnotatedString(text), markdown(text))
    }

    @Test
    fun markdown_crossingMarkers_keepEveryWord() {
        val result = markdown("*a **b* c** d")

        listOf("a", "b", "c", "d").forEach { assertTrue(it in result.text) }
    }

    @Test
    fun markdown_escapedMarkers_areShown() {
        assertEquals("Architekt*innen\n[no](https:\nend", markdown("Architekt\\*innen\\\n\\[no](https:\nend").text)
    }

    @Test
    fun markdown_blankText_isEmpty() {
        assertEquals("", markdown(" \n\r\n\t").text)
    }

    @Test(timeout = 3_000)
    fun markdown_manyBrokenAddresses_isFast() {
        listOf("http:///", "http://.", "http://a", "http://a@", "http://a)", "http://a*", "[a](http://a@b ", "[](")
            .forEach { markdown(it.repeat(LONG / it.length)) }
    }

    @Test
    fun markdown_overlongAddress_staysText() {
        val text = "http://example.org/" + "a".repeat(5_000)

        assertEquals(AnnotatedString(text), markdown(text))
    }

    @Test
    fun markdown_addressWithUserName_staysText() {
        val text = "See http://example.org@example.com/a now"

        assertEquals(AnnotatedString(text), markdown(text))
        assertEquals(emptyList<Pair<String, String>>(), markdown("[here](https://example.org@example.com)").links())
    }

    @Test(timeout = 20_000)
    fun markdown_veryLongHostileText_isFast() {
        listOf("*", "_", "[", "(", "[a](", "[a](b", "**a ", "*a_b ", "a* ", "- ", "  - x\n", "#", "# ", "\\", "\n", " ", "http://", "http://a(", "1. ")
            .forEach { markdown(it.repeat(LONG / it.length)) }
        assertEquals(LONG, markdown("a".repeat(LONG)).length)
        markdown("[".repeat(LONG / 2) + "a" + "](b:c)".repeat(LONG / 6))
    }

    @Test
    fun isWebUrl_onlyHttpAndHttps_areAccepted() {
        listOf("https://example.org", "HTTP://example.org/a?b#c", "https://example.org/@name").forEach { assertTrue(it, isWebUrl(it)) }
        listOf("", "https://", "https:///x", "ftp://a", "javascript:https://a", " https://a", "https://a b", "https://a\n", "https://a@b", "https://a:b@c/d", "https://a/\u202Eb", "https://a\u2066b").forEach {
            assertTrue(it, !isWebUrl(it))
        }
    }

    @Test
    fun inLanguage_known_marksTheWholeText() {
        val marked = AnnotatedString("Hallo").inLanguage("de").spanStyles.single()

        assertEquals("de", marked.item.localeList?.single()?.language)
        assertEquals(0 to 5, marked.start to marked.end)
    }

    @Test
    fun inLanguage_unknown_changesNothing() {
        listOf(null, "", "??").forEach { assertEquals(AnnotatedString("Hallo"), AnnotatedString("Hallo").inLanguage(it)) }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-420dpi")
    fun markdown_everyBlock_looksRight() {
        val sample = """
            A paragraph that is long enough to need a second line, with **bold** and _slanted_ words.

            # What to bring
            - A laptop with enough battery for the whole workshop, because sockets are rare
            - Time
              - and more time, for which this nested item needs two lines as well
            1. First read [the wiki](https://example.org)
            2. Then come by

            A last paragraph.
        """.trimIndent()
        composeRule.setContent {
            TaktfahrplanTheme {
                Text(
                    text = markdown(sample),
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    private fun AnnotatedString.bold() = spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.texts(this)

    private fun AnnotatedString.slanted() = spanStyles.filter { it.item.fontStyle == FontStyle.Italic }.texts(this)

    private fun List<AnnotatedString.Range<*>>.texts(string: AnnotatedString) =
        sortedBy { it.start }.map { string.text.substring(it.start, it.end) }

    private fun AnnotatedString.links() = getLinkAnnotations(0, length)
        .map { text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }
}
