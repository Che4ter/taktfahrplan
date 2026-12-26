package app.taktfahrplan.core.model

private val dayMarker = Regex("""\(?(?<![\p{L}\p{N}])(day|tag)\s*-?\s*\d\b\)?""")
private val numberSign = Regex("""#\d+""")
private val trailingNumber = Regex("""\s\d+\s*$""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

/**
 * The key that repetitions of a session share: the title without day markers, numbering and punctuation.
 * Main stage sessions never repeat, and neither do sessions of whose title nothing remains: their key is [id].
 *
 * The plan stores the keys of dismissed sessions, so changing these rules needs a migration there.
 */
public fun repeatKeyOf(id: SessionId, kind: SessionKind, title: String): String {
    if (kind == SessionKind.MainStage) return id.value
    return title.lowercase()
        .replace(dayMarker, "")
        .replace(numberSign, "")
        .replace(trailingNumber, "")
        .replace(separators, " ")
        .trim()
        .ifEmpty { id.value }
}
