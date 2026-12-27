package app.taktfahrplan.feature.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList

/** The languages the app can be set to, by their own names. */
enum class AppLanguage(internal val tag: String?) {
    /** The app follows the language of the device. */
    System(null),
    German("de"),
    English("en"),
    Spanish("es"),
    French("fr"),
    Italian("it"),
    Dutch("nl"),
    Polish("pl"),
}

/** The language of this app as the system keeps it. The app stores no copy of its own. */
interface LanguageSettings {
    /** What applies now, also if it was changed in the system settings. */
    fun current(): AppLanguage

    fun choose(language: AppLanguage)
}

/** The per-app language of Android. A change recreates the activities. */
class SystemLanguageSettings(context: Context) : LanguageSettings {
    private val localeManager = context.getSystemService(LocaleManager::class.java)

    override fun current(): AppLanguage {
        val locales = localeManager.applicationLocales
        // The system can add a region, so only the language counts.
        val tag = if (locales.isEmpty) null else locales[0].language
        return AppLanguage.entries.find { it.tag == tag } ?: AppLanguage.System
    }

    override fun choose(language: AppLanguage) {
        localeManager.applicationLocales = language.tag?.let(LocaleList::forLanguageTags) ?: LocaleList.getEmptyLocaleList()
    }
}
