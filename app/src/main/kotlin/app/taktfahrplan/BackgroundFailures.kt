package app.taktfahrplan

import android.database.SQLException
import android.util.Log
import app.taktfahrplan.core.data.StorageException
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Keeps work in the background from ending the app. Without it, a full or damaged storage would do so at every start.
 * In a debug build a mistake in the code still ends the app, so that somebody notices it.
 */
internal fun backgroundFailures(isDebug: () -> Boolean) = CoroutineExceptionHandler { _, failure ->
    if (!failure.isFromStorage() && isDebug()) throw failure
    logFailure(failure)
}

/** Without the messages, because they can contain what is in the plan. */
internal fun logFailure(failure: Throwable) {
    val types = generateSequence(failure) { it.cause }.take(5).joinToString(" caused by ") { it.javaClass.name }
    Log.w("Taktfahrplan", "Failed in the background: $types")
}

private fun Throwable.isFromStorage() = this is StorageException || this is SQLException || this is IOException
