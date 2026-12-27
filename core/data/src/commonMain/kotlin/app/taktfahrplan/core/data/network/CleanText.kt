package app.taktfahrplan.core.data.network

private const val MAX_LINE_LENGTH = 300
private const val MAX_TEXT_LENGTH = 50_000

private const val WHITESPACE = "\n\r\t"

/** They hold together emoji such as families, and words in Persian. */
private const val JOINERS = "\u200C\u200D"

/** Letters and marks that are empty by definition. Unicode does not count them as format characters. */
private const val FILLERS = "\u034F\u115F\u1160\u17B4\u17B5\u3164\uFFA0"

/** The first half of the invisible characters beyond the basic plane, such as language tags. */
private const val TAG_HALF = '\uDB40'

/** What belongs in one line, such as a title or a name. The feed does not limit it, but notifications and lists have to. */
internal fun String.cleanLine(): String = cleaned(isLine = true).shortened(MAX_LINE_LENGTH)

/** A description or abstract, which may have paragraphs. */
internal fun String.cleanText(): String = cleaned(isLine = false).shortened(MAX_TEXT_LENGTH)

/** Without characters that nobody sees or that make the others appear in another order. */
private fun String.cleaned(isLine: Boolean): String {
    // Most texts have none of them.
    if (none { it.isUnwanted(isLine) }) return this
    val source = this
    return buildString(length) {
        var isSecondHalf = false
        for (char in source) {
            when {
                isSecondHalf -> isSecondHalf = false
                char == TAG_HALF -> isSecondHalf = true
                char == '\u2028' || char == '\u2029' -> append(if (isLine) ' ' else '\n')
                isLine && char in WHITESPACE -> append(' ')
                !char.isUnwanted(isLine) -> append(char)
            }
        }
    }
}

private fun Char.isUnwanted(isLine: Boolean): Boolean = when (category) {
    CharCategory.FORMAT -> this !in JOINERS
    CharCategory.CONTROL -> isLine || this !in WHITESPACE
    CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR -> true
    else -> this == TAG_HALF || this in FILLERS
}

private fun String.shortened(maxLength: Int): String {
    if (length <= maxLength) return this
    val end = maxLength - 1
    return substring(0, if (this[end - 1].isHighSurrogate()) end - 1 else end) + "…"
}
