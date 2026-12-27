package app.taktfahrplan.feature.event

import androidx.compose.ui.text.AnnotatedString
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.markdown

/** The long texts of a session, formatted and marked with their language. `null` if there is none. */
internal data class EventTexts(val abstract: AnnotatedString?, val description: AnnotatedString?)

/** The texts for the BCP 47 [language] of the app. Formatting long ones takes a moment, so do not call it on the main thread. */
internal fun Session.textsIn(language: String): EventTexts {
    val longText = description.resolve(language)
    // Some descriptions begin by repeating the abstract.
    val shortText = abstract.resolve(language)?.takeUnless { longText.orEmpty().trim().startsWith(it.trim()) }
    return EventTexts(shortText?.formattedFrom(abstract), longText?.formattedFrom(description))
}

private fun String.formattedFrom(source: LocalizedText) = markdown(this).inLanguage(if (this == source.de) "de" else "en")
