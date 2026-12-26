package app.taktfahrplan.feature.settings

import android.app.LocaleManager
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SystemLanguageSettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val localeManager = context.getSystemService(LocaleManager::class.java)
    private val settings = SystemLanguageSettings(context)

    @Test
    fun systemLanguageSettings_nothingSet_followsTheSystem() {
        assertEquals(AppLanguage.System, settings.current())
    }

    @Test
    fun systemLanguageSettings_choose_setsTheLanguageOfTheApp() {
        settings.choose(AppLanguage.German)
        assertEquals("de", localeManager.applicationLocales.toLanguageTags())

        settings.choose(AppLanguage.English)
        assertEquals("en", localeManager.applicationLocales.toLanguageTags())

        settings.choose(AppLanguage.System)
        assertEquals("", localeManager.applicationLocales.toLanguageTags())
    }

    @Test
    fun systemLanguageSettings_setInTheSystemWithRegion_isThatLanguage() {
        localeManager.applicationLocales = LocaleList.forLanguageTags("de-CH")
        assertEquals(AppLanguage.German, settings.current())

        localeManager.applicationLocales = LocaleList.forLanguageTags("en-GB")
        assertEquals(AppLanguage.English, settings.current())
    }
}
