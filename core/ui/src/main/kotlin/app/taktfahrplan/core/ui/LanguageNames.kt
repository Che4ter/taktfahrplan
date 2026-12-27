package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale
import java.util.Locale

/** The names of the [languages], such as `German, English`, without codes that are not well-formed. */
@Composable
public fun languageNames(languages: List<String>): String {
    val locale = LocalLocale.current.platformLocale
    return remember(languages, locale) {
        languages.map { Locale.forLanguageTag(it).getDisplayLanguage(locale) }.filter { it.isNotEmpty() }.joinToString()
    }
}
