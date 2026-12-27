package app.taktfahrplan.core.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import app.taktfahrplan.core.model.Way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class NaviTest {
    private val application = RuntimeEnvironment.getApplication()
    private val system = shadowOf(application)
    private val way = Way("one", Instant.fromEpochSeconds(1_798_381_200))

    @Before
    fun onlyInstalledAppsAnswer() = system.checkActivities(true)

    private fun install(packageName: String, scheme: String) {
        val activity = ComponentName(packageName, "$packageName.MainActivity")
        shadowOf(application.packageManager).run {
            addActivityIfNotPresent(activity)
            addIntentFilterForActivity(
                activity,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme(scheme)
                },
            )
        }
    }

    @Test
    fun showWay_naviIsThere_opensItAndNoOther() {
        install("app.congressnavi", "congressnavi")
        install("com.example.browser", "https")

        assertTrue(application.showWay(way, from = "fork"))

        val intent = system.nextStartedActivity
        assertEquals("app.congressnavi", intent.`package`)
        assertEquals("congressnavi://to/one?from=fork&start=1798381200", intent.dataString)
        assertNull(system.nextStartedActivity)
    }

    /** Any app can claim the scheme, but only the real one learns where somebody is going. */
    @Test
    fun showWay_onlyAnotherAppWithItsScheme_opensThePlaceInTheBrowser() {
        install("com.example.copy", "congressnavi")
        install("com.example.browser", "https")

        assertTrue(application.showWay(way, from = "fork"))

        assertEquals("https://40c3.c3nav.de/l/one/", system.nextStartedActivity.dataString)
    }

    @Test
    fun showWay_neitherAppNorBrowser_saysSo() {
        assertFalse(application.showWay(way, from = null))
    }
}
