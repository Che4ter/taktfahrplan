package app.taktfahrplan

import android.database.sqlite.SQLiteFullException
import app.taktfahrplan.core.data.StorageException
import kotlin.coroutines.EmptyCoroutineContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class BackgroundFailuresTest {
    private val mistake = IllegalStateException("Hacking trains")

    private fun handle(failure: Throwable, isDebug: Boolean) =
        backgroundFailures { isDebug }.handleException(EmptyCoroutineContext, failure)

    @Test
    fun backgroundFailure_release_isLoggedWithoutItsMessage() {
        handle(mistake, isDebug = false)

        val logs = ShadowLog.getLogs().filter { it.tag == "Taktfahrplan" }
        assertTrue(logs.single().msg.contains("IllegalStateException"))
        assertFalse(logs.any { "Hacking" in it.msg || it.throwable != null })
    }

    @Test
    fun backgroundFailure_error_endsEveryBuild() {
        listOf(true, false).forEach { isDebug ->
            assertThrows(OutOfMemoryError::class.java) { handle(OutOfMemoryError(), isDebug) }
        }
    }

    @Test
    fun backgroundFailure_debug_onlyTheStorageMayFail() {
        handle(SQLiteFullException(), isDebug = true)
        handle(StorageException(mistake), isDebug = true)

        assertThrows(IllegalStateException::class.java) { handle(mistake, isDebug = true) }
    }
}
