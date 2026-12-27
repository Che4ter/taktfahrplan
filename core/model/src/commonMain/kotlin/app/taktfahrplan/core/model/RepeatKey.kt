package app.taktfahrplan.core.model

/** What hosts add to a title for a while, such as `(FULL)`, `(leider ausgebucht)`, `(moved event)` or `(now on day 1)`. */
private val stateNote = Regex(
    """[(\[]\s*(?:""" +
        """(?:(?:now|already|fully|completely|unfortunately|jetzt|schon|bereits|leider)\s+)*""" +
        """(?:full|booked(?:\s+out)?|sold\s+out|voll|ausgebucht|ausverkauft|cancell?ed|postponed|abgesagt|""" +
        """(?:moved|verschoben|verlegt)(?:\s+event)?)[\s!.]*|""" +
        """(?:now|jetzt|moved|verschoben|verlegt)\s+(?:to|on|at|in|auf|nach|am|um|im)\s[^)\]]*""" +
        """)[)\]]""",
)
private val dayMarker = Regex("""\(?(?<![\p{L}\p{N}])(day|tag)\s*-?\s*\d\b\)?""")
private val numberSign = Regex("""#\d+""")
private val trailingNumber = Regex("""\s\d+\s*$""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

/**
 * The key that repetitions of a session share: the title without day markers, numbering, punctuation and the notes about
 * its state in brackets, which come and go.
 * Main stage sessions never repeat, and neither do sessions of whose title nothing remains: their key is [id].
 *
 * The plan stores the keys of dismissed sessions, so changing these rules needs a migration there.
 */
public fun repeatKeyOf(id: SessionId, kind: SessionKind, title: String): String {
    if (kind == SessionKind.MainStage) return id.value
    return title.lowercase()
        .replace(stateNote, " ")
        .replace(dayMarker, "")
        .replace(numberSign, "")
        .replace(trailingNumber, "")
        .replace(separators, " ")
        .trim()
        .ifEmpty { id.value }
}
