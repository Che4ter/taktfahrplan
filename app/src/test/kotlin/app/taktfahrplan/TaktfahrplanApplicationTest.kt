package app.taktfahrplan

import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = TaktfahrplanApplicationTest.StartedApplication::class)
class TaktfahrplanApplicationTest {
    /** The real start on fake data. */
    class StartedApplication : TaktfahrplanApplication() {
        override val container by lazy { AppContainer(FakeDataContainer(), FakeClock(), context = this) }

        override fun onCreate() {
            WorkManagerTestInitHelper.initializeTestWorkManager(this)
            super.onCreate()
        }
    }

    @Test
    fun application_start_schedulesTheBackgroundSync() {
        val workManager = WorkManager.getInstance(ApplicationProvider.getApplicationContext<StartedApplication>())

        val works = runBlocking {
            withTimeout(10.seconds) { workManager.getWorkInfosForUniqueWorkFlow("schedule-sync").first { it.isNotEmpty() } }
        }

        assertEquals(1, works.size)
    }
}
