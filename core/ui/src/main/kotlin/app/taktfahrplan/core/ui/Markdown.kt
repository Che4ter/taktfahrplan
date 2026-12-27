package app.taktfahrplan.core.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Bullet
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * Formats the part of Markdown that the schedule uses: paragraphs, headings, lists, bold, italics, links and bare
 * addresses. Everything else, broken Markdown included, stays readable as it is written.
 *
 * A single line break stays one, because authors of the schedule mean it. Only links to the web can be opened, see
 * [isWebUrl], and a path leads to the hub. Of other links only the label is left. A label that names another host than the
 * link leads to is replaced by the real address.
 */
public fun markdown(text: String): AnnotatedString = buildAnnotatedString {
    var previous: Block? = null
    blocksOf(text).forEach { block ->
        previous?.let { appendGap(if (it.level > 0 && block.level > 0) ItemGap else BlockGap) }
        val start = length
        append(InlineParser(block.text, links = true).parse())
        if (block.isHeading) addStyle(Bold, start, length)
        if (block.level > 0) {
            val indent = ListIndent * minOf(block.level, MAX_INDENTS)
            addStyle(ParagraphStyle(textIndent = TextIndent(if (block.isNumbered) indent - ListIndent else indent, indent)), start, length)
            if (!block.isNumbered) addBullet(Bullet.Default, start, length)
        }
        previous = block
    }
}

/**
 * Whether [url] is a complete `http` or `https` address, the only kind a text of the schedule may open.
 * Addresses that can pretend to lead somewhere else, with a user name or invisible characters, are not.
 */
internal fun isWebUrl(url: String): Boolean {
    val host = webSchemes.firstOrNull { url.startsWith(it, ignoreCase = true) }?.length ?: return false
    return host < url.length && (url[host].isLetterOrDigit() || url[host] == '[') &&
        '@' !in url.substring(host).substringBefore('/') &&
        // Formatting characters are the invisible ones, among them those that turn the direction of the text.
        url.none { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT }
}

/** Whether [url] is a page of the hub of the congress. */
public fun isHubUrl(url: String): Boolean = url.startsWith("$HUB/") && isWebUrl(url)

/** Marks the whole text as written in the BCP 47 [language], so that a screen reader pronounces it right. */
public fun AnnotatedString.inLanguage(language: String?): AnnotatedString {
    if (language == null || Locale.forLanguageTag(language).language.isEmpty()) return this
    return buildAnnotatedString {
        append(this@inLanguage)
        addStyle(SpanStyle(localeList = LocaleList(language)), 0, length)
    }
}

/** The [title] of an event in the first of its [languages], which is the one that it is announced in. */
public fun titleText(title: String, languages: List<String>): AnnotatedString =
    AnnotatedString(title).inLanguage(languages.firstOrNull())

private val webSchemes = listOf("https://", "http://")

private const val HUB = "https://events.ccc.de"

/** What looks like a host without any scheme. The last part of a real one has no digits, unlike that of a version. */
private val bareHost = Regex("""(?:[\p{L}\p{N}_-]+\.)+(?:\p{L}{2,}|xn--[\p{L}\p{N}-]+)""", RegexOption.IGNORE_CASE)

/** Other characters that browsers read as a dot. */
private const val OTHER_DOTS = "\u3002\uFF0E\uFF61"

/** Whether this label names the address of another host than that of [url], alone or among other words. */
private fun String.pretendsToBeOtherThan(url: String): Boolean {
    val real = url.host().withoutWww()
    // Without the characters that nobody sees.
    val visible = filter { it.category != CharCategory.FORMAT }.map { if (it.isWhitespace()) ' ' else it }.joinToString("")
    return visible.split(' ').any { word ->
        val host = word.trimStart { !it.isLetterOrDigit() }.host().trimEnd { !it.isLetterOrDigit() }
        // A name like @user.example is an account and not an address.
        val isAddress = webSchemes.any { word.contains(it, ignoreCase = true) } || !word.startsWith('@') && bareHost.matches(host)
        isAddress && !host.withoutWww().equals(real, ignoreCase = true)
    }
}

/** What is between the scheme, if there is one, and the port or path. A user name stays, because no [isWebUrl] has one. */
private fun String.host(): String {
    // The first one, because an address can contain others.
    val scheme = findAnyOf(webSchemes, ignoreCase = true)
    return substring(if (scheme == null) 0 else scheme.first + scheme.second.length)
        .takeWhile { it !in "/?#:\\" }
        .map { if (it in OTHER_DOTS) '.' else it }
        .joinToString("")
}

private fun String.withoutWww() = if (startsWith("www.", ignoreCase = true)) substring(4) else this

private val Bold = SpanStyle(fontWeight = FontWeight.Bold)
private val Italic = SpanStyle(fontStyle = FontStyle.Italic)
private val Link = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

private val ListIndent = 1.2.em
private const val MAX_INDENTS = 4
private val BlockGap = 5.sp
private val ItemGap = 2.sp

private operator fun TextUnit.minus(other: TextUnit): TextUnit = (value - other.value).em

/** A line break as a paragraph of its own. It makes two empty lines, each of them as high as [lineHeight]. */
private fun AnnotatedString.Builder.appendGap(lineHeight: TextUnit) {
    val start = length
    append('\n')
    val exact = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    addStyle(ParagraphStyle(lineHeight = lineHeight, lineHeightStyle = exact), start, length)
    addStyle(SpanStyle(fontSize = 1.sp), start, length)
}

private class Block(
    val text: String,
    val isHeading: Boolean = false,
    /** How deep a list item is nested, starting with 1, or 0 for everything else. */
    val level: Int = 0,
    val isNumbered: Boolean = false,
)

private fun blocksOf(text: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val indents = ArrayDeque<Int>()
    val open = StringBuilder()
    var level = 0
    var isNumbered = false
    fun close() {
        if (open.isNotEmpty()) blocks += Block(open.toString(), level = level, isNumbered = isNumbered)
        open.clear()
        level = 0
        isNumbered = false
    }

    for (line in text.lineSequence()) {
        val content = line.trim()
        val heading = headingOf(content)
        val marker = markerLength(content)
        when {
            content.isEmpty() -> close()
            heading != null -> {
                close()
                indents.clear()
                blocks += Block(heading, isHeading = true)
            }
            marker > 0 -> {
                close()
                val indent = line.indexOfFirst { !it.isWhitespace() }
                // One space more or less is no other level.
                while (indents.isNotEmpty() && indent < indents.last()) indents.removeLast()
                if (indents.isEmpty() || indent > indents.last() + 1) indents += indent
                level = indents.size
                isNumbered = content[0].isDigit()
                open.append(if (isNumbered) content else content.substring(marker).trimStart())
            }
            open.isNotEmpty() -> open.append('\n').append(content)
            else -> {
                indents.clear()
                open.append(content)
            }
        }
    }
    close()
    return blocks
}

private const val MAX_HEADING_LEVEL = 6
private const val MAX_NUMBER_LENGTH = 9

private fun headingOf(line: String): String? {
    val level = line.indexOfFirst { it != '#' }
    if (level !in 1..MAX_HEADING_LEVEL || !line[level].isWhitespace()) return null
    val title = line.substring(level).trim()
    val unclosed = title.trimEnd('#')
    return if (unclosed.isNotEmpty() && unclosed.last().isWhitespace()) unclosed.trimEnd() else title
}

/** The length of `-` or `12.` at the start of a list item, or 0 if [line] is none. */
private fun markerLength(line: String): Int {
    val digits = line.indexOfFirst { it !in '0'..'9' }
    val length = when {
        digits in 1..MAX_NUMBER_LENGTH && line[digits] in ".)" -> digits + 1
        digits == 0 && line[0] in "-*+" -> 1
        else -> 0
    }
    return if (length > 0 && line.getOrNull(length)?.isWhitespace() == true) length else 0
}

private sealed interface Token {
    class Plain(val text: String) : Token

    class Linked(val label: AnnotatedString, val url: String) : Token

    class Styled(val text: AnnotatedString) : Token

    /** A run of [count] asterisks or underscores. The ones without a partner are shown. */
    class Markers(val char: Char, var count: Int, val canOpen: Boolean, val canClose: Boolean) : Token
}

/** What stands between two [Token.Markers], given by their indexes. */
private class Emphasis(val opening: Int, val closing: Int, val style: SpanStyle)

private const val MAX_MARKERS = 3
private const val MAX_URL_LENGTH = 2048

/** Parses text within one block. Its running time grows in line with the length, whatever the text is. */
private class InlineParser(private val text: String, private val links: Boolean) {
    private val tokens = mutableListOf<Token>()
    private val plain = StringBuilder()
    private var position = 0

    fun parse(): AnnotatedString {
        val partners = if (links) bracketPartners() else IntArray(0)
        while (position < text.length) {
            val consumed = when (text[position]) {
                '\\' -> readEscape()
                '*', '_' -> readMarkers()
                '[' -> links && readLink(partners)
                'h', 'H' -> links && readAddress()
                else -> false
            }
            if (!consumed) plain.append(text[position++])
        }
        flush()
        return emit(findEmphasis())
    }

    private fun flush() {
        if (plain.isNotEmpty()) tokens += Token.Plain(plain.toString())
        plain.clear()
    }

    private fun readEscape(): Boolean {
        val next = text.getOrNull(position + 1) ?: return false
        if (!next.isEscapable() && next != '\n') return false
        plain.append(next)
        position += 2
        return true
    }

    private fun readMarkers(): Boolean {
        val char = text[position]
        var end = position
        while (end < text.length && text[end] == char) end++
        val count = end - position
        if (count > MAX_MARKERS) {
            plain.append(text, position, end)
        } else {
            val before = text.getOrElse(position - 1) { ' ' }
            val after = text.getOrElse(end) { ' ' }
            val touchesNext = !after.isWhitespace() && (!after.isPunctuation() || !before.isLetterOrDigit())
            val touchesPrevious = !before.isWhitespace() && (!before.isPunctuation() || !after.isLetterOrDigit())
            // These belong to the word, as in snake_case and in German forms such as Besucher*innen.
            val isWithinWord = (char == '_' || count == 1) && before.isLetterOrDigit() && after.isLetterOrDigit()
            flush()
            tokens += Token.Markers(char, count, touchesNext && !isWithinWord, touchesPrevious && !isWithinWord)
        }
        position = end
        return true
    }

    private fun readLink(partners: IntArray): Boolean {
        val labelEnd = partners[position]
        if (labelEnd < 0 || text.getOrNull(labelEnd + 1) != '(') return false
        val end = partners[labelEnd + 1]
        if (end < 0 || end - labelEnd > MAX_URL_LENGTH) return false
        val target = text.substring(labelEnd + 2, end).trim()
        val address = if (target.startsWith('/') && !target.startsWith("//")) HUB + target else target
        val isWebUrl = isWebUrl(address)
        if (!isWebUrl && !address.isOtherAddress()) return false

        val label = InlineParser(text.substring(position + 1, labelEnd), links = false).parse()
        flush()
        tokens += when {
            !isWebUrl -> Token.Styled(label)
            label.isBlank() || label.text.pretendsToBeOtherThan(address) -> Token.Linked(AnnotatedString(address), address)
            else -> Token.Linked(label, address)
        }
        position = end + 1
        return true
    }

    private fun readAddress(): Boolean {
        val scheme = webSchemes.firstOrNull { text.startsWith(it, position, ignoreCase = true) } ?: return false
        if (position > 0 && text[position - 1].isLetterOrDigit()) return false
        val host = position + scheme.length
        if (text.getOrNull(host)?.isLetterOrDigit() != true) return false
        val limit = minOf(position + MAX_URL_LENGTH, text.length)
        var end = host
        while (end < limit && !text[end].isWhitespace() && text[end] !in "<>[]\"") end++
        val isTooLong = end == limit && limit < text.length
        end = endOfAddress(position, end)
        val address = text.substring(position, end)
        if (!isTooLong && isWebUrl(address)) {
            flush()
            tokens += Token.Linked(AnnotatedString(address), address)
        } else {
            // Read as a whole all the same, because part of a rejected address is not an address either.
            plain.append(address)
        }
        position = end
        return true
    }

    /** Leaves out the punctuation after an address, but keeps brackets that belong to it. */
    private fun endOfAddress(start: Int, end: Int): Int {
        val address = text.substring(start, end)
        var unopened = address.count { it == ')' } - address.count { it == '(' }
        var last = end
        while (last > start) {
            when (text[last - 1]) {
                '.', ',', ';', ':', '!', '?', '\'', '*', '_', '\\' -> Unit
                ')' -> if (unopened > 0) unopened-- else return last
                else -> return last
            }
            last--
        }
        return last
    }

    /** For every opening bracket the index of the closing one, or -1. */
    private fun bracketPartners(): IntArray {
        val partners = IntArray(text.length) { -1 }
        val square = ArrayDeque<Int>()
        val round = ArrayDeque<Int>()
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                '\\' -> if (text.getOrNull(index + 1)?.isEscapable() == true) index++
                '[' -> square.addLast(index)
                '(' -> round.addLast(index)
                ']' -> square.removeLastOrNull()?.let { partners[it] = index }
                ')' -> round.removeLastOrNull()?.let { partners[it] = index }
            }
            index++
        }
        return partners
    }

    private fun findEmphasis(): List<Emphasis> {
        val found = mutableListOf<Emphasis>()
        val open = ArrayDeque<Int>()
        val waiting = mutableMapOf('*' to 0, '_' to 0)
        fun Token.Markers.countAs(change: Int) = waiting.merge(char, change, Int::plus)

        tokens.forEachIndexed { index, token ->
            if (token !is Token.Markers) return@forEachIndexed
            while (token.canClose && token.count > 0 && waiting.getValue(token.char) > 0) {
                val opening = tokens[open.last()] as Token.Markers
                if (opening.char == token.char) {
                    val width = if (opening.count > 1 && token.count > 1) 2 else 1
                    found += Emphasis(open.last(), index, if (width == 2) Bold else Italic)
                    opening.count -= width
                    token.count -= width
                }
                // Markers of the other kind in between have no partner any more.
                if (opening.char != token.char || opening.count == 0) {
                    open.removeLast()
                    opening.countAs(-1)
                }
            }
            if (token.canOpen && token.count > 0) {
                open.addLast(index)
                token.countAs(1)
            }
        }
        return found
    }

    private fun emit(emphasis: List<Emphasis>): AnnotatedString = buildAnnotatedString {
        val starts = IntArray(tokens.size)
        val ends = IntArray(tokens.size)
        tokens.forEachIndexed { index, token ->
            starts[index] = length
            when (token) {
                is Token.Plain -> append(token.text)
                is Token.Styled -> append(token.text)
                is Token.Linked -> withLink(LinkAnnotation.Url(token.url, Link)) { append(token.label) }
                is Token.Markers -> repeat(token.count) { append(token.char) }
            }
            ends[index] = length
        }
        emphasis.forEach { addStyle(it.style, ends[it.opening], starts[it.closing]) }
    }
}

private fun Char.isEscapable(): Boolean = this in '!'..'~' && !isLetterOrDigit()

private fun Char.isPunctuation(): Boolean = !isLetterOrDigit() && !isWhitespace()

/** Whether this leads somewhere, but not to the web, such as `mailto:` or a path. Notes in brackets do not. */
private fun String.isOtherAddress(): Boolean {
    if (any { it.isWhitespace() || it == '[' }) return false
    val scheme = substringBefore(':', missingDelimiterValue = "")
    return startsWith('/') || startsWith('#') ||
        scheme.isNotEmpty() && scheme[0].isLetter() && scheme.all { it.isLetterOrDigit() || it in "+-." }
}
