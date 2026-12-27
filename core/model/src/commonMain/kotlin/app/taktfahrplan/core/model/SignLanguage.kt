package app.taktfahrplan.core.model

/**
 * Whether its texts promise an interpretation into German Sign Language, for which the schedule has no field. A plan or a
 * hope is no promise, and an event about sign language is not interpreted because of that.
 */
public val Session.isSigned: Boolean
    get() = listOf(abstract.de, abstract.en, description.de, description.en).any { it != null && promisesSignLanguage(it) }

private fun promisesSignLanguage(text: String): Boolean = signLanguage.containsMatchIn(text) &&
    text.split(endOfSentence).any { signLanguage.containsMatchIn(it) && promise.containsMatchIn(it) && !doubt.containsMatchIn(it) }

private val endOfSentence = Regex("""(?<=[.!?])\s+|\n""")

private val signLanguage = Regex("""\bDGS\b|German Sign Language|Deutscher? Gebärdensprache""", RegexOption.IGNORE_CASE)

// Not every platform takes an umlaut for a letter, so there is a space and no word boundary before one.
private val promise = Regex(
    """\b(is|are|be) (\w+ )?(interpreted|translated)\b|\bwith (\w+ )?(interpretation|translation)\b""" +
        """|\b(wird|werden|ist)\b.* (übersetzt|gedolmetscht|verdolmetscht)\b|\bmit (\w+ )?(Übersetzung|Verdolmetschung)\b""",
    RegexOption.IGNORE_CASE,
)

private val doubt = Regex(
    """\b(likely|probably|possibly|perhaps|maybe|may|might|could|pending|planned|hope|hopefully|try|if|not|no|request|requested""" +
        """|voraussichtlich|wahrscheinlich|vielleicht|möglicherweise|eventuell|evtl|geplant|hoffentlich|hoffen|falls|wenn|noch""" +
        """|nicht|kein|keine|angefragt|Anfrage)\b""",
    RegexOption.IGNORE_CASE,
)
