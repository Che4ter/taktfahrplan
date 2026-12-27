package app.taktfahrplan

import android.database.SQLException
import android.util.Log
import app.taktfahrplan.core.data.StorageException
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Keeps an exception in the background from ending the app. Without it, a full or damaged storage would do so at every
 * start. An [Error] still ends it, because nothing works reliably after that. In a debug build every mistake in the code
 * does too, so that somebody notices it.
 */
internal fun backgroundFailures(isDebug: () -> Boolean) = CoroutineExceptionHandler { _, failure ->
    if (failure is Error || !failure.isFromStorage() && isDebug()) throw failure
    logFailure(failure)
}

/** Without the messages, because they can contain what is in the plan. */
internal fun logFailure(failure: Throwable) {
    val types = generateSequence(failure) { it.cause }.take(5).joinToString(" caused by ") { it.javaClass.name }
    Log.w("Taktfahrplan", "Failed in the background: $types")
}

private fun Throwable.isFromStorage() = this is StorageException || this is SQLException || this is IOException
