package app.taktfahrplan.feature.settings

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SystemEventLinksTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val links = SystemEventLinks(context)

    @Test
    fun eventLinks_opener_isWhatTheSystemWouldStart() {
        assertEquals(LinkOpener.Other, links.current())

        val fahrplan = handleLinks("info.metadude.android.congress.schedule")
        assertEquals(LinkOpener.FahrplanApp, links.current())

        shadowOf(context.packageManager).removeActivity(fahrplan)
        handleLinks(context.packageName)
        assertEquals(LinkOpener.ThisApp, links.current())
    }

    @Test
    fun eventLinks_settings_areThoseOfTheAppToChange() {
        val pages = LinkOpener.entries.map {
            links.openSettings(it)
            shadowOf(context).nextStartedActivity.run { action to dataString }
        }

        val own = Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS to "package:${context.packageName}"
        val fahrplan = Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS to "package:info.metadude.android.congress.schedule"
        assertEquals(listOf(own, fahrplan, own), pages)
    }

    @Test
    fun eventLinks_noSuchPage_opensTheDetailsOfTheApp() {
        val details = ComponentName("com.android.settings", "Details")
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(details)
            addIntentFilterForActivity(
                details,
                IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme("package")
                },
            )
        }
        shadowOf(context).checkActivities(true)

        links.openSettings(LinkOpener.Other)

        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(context).nextStartedActivity.action)
    }

    private fun handleLinks(packageName: String) = ComponentName(packageName, "Main").also { activity ->
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(activity)
            addIntentFilterForActivity(
                activity,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addDataScheme("https")
                    addDataAuthority("events.ccc.de", null)
                },
            )
        }
    }
}
