package app.taktfahrplan

import android.os.Looper
import androidx.work.impl.WorkManagerImpl
import app.taktfahrplan.core.testing.FakeClock
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

private val uncaught = CopyOnWriteArrayList<Throwable>()

@RunWith(RobolectricTestRunner::class)
@Config(application = StorageFailureAtStartTest.BrokenStorageApplication::class)
class StorageFailureAtStartTest {
    /** The real start, but the database of the background work cannot be opened. */
    class BrokenStorageApplication : TaktfahrplanApplication() {
        private val original = Thread.getDefaultUncaughtExceptionHandler()

        override val container by lazy { AppContainer(FakeDataContainer(), FakeClock(), context = this) }

        override fun onCreate() {
            Thread.setDefaultUncaughtExceptionHandler { _, failure -> uncaught += failure }
            // An earlier test can have left its own.
            WorkManagerImpl.setDelegate(null)
            // The library deletes a database it cannot open, but no folder with content.
            noBackupFilesDir.resolve("androidx.work.workdb/content").mkdirs()
            super.onCreate()
        }

        fun reset() {
            WorkManagerImpl.setDelegate(null)
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    @After
    fun reset() {
        endProcess()
        (RuntimeEnvironment.getApplication() as BrokenStorageApplication).reset()
    }

    @Test
    fun application_brokenWorkDatabase_starts() {
        fun failures() = ShadowLog.getLogs().filter { it.tag == "Taktfahrplan" && "SQLite" in it.msg }
        val end = System.nanoTime() + 20_000_000_000
        // The library reports after three attempts on a thread of its own, and the app itself asks the database once.
        while (failures().size < 2 && uncaught.isEmpty() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }

        assertEquals(emptyList<Throwable>(), uncaught.toList())
        val logs = ShadowLog.getLogs().takeLast(20).joinToString("\n") { "${it.tag}: ${it.msg.take(200)}" }
        assertTrue(logs, failures().isNotEmpty())
    }
}
