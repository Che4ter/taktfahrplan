package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import okio.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Runs [block], which only uses a database, and turns whatever goes wrong there into a [StorageException]. Room has no
 * common type for a failed query, a missing migration and a file it cannot open.
 */
internal suspend inline fun <T> storage(block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    throw e as? StorageException ?: StorageException(e)
}

/** The preferences in [file], which must not be open twice. If it cannot be read, it starts again without any. */
internal fun preferencesStore(scope: CoroutineScope, file: () -> Path): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = file,
    )

/**
 * Reads this flow again after a failure, instead of ending its collector. [initial] stands in for the content until
 * there is any.
 */
internal fun <T> Flow<T>.retryStorage(initial: T): Flow<T> = retryStorage { initial }

/** Like the other one, for an [initial] that depends on the failure. */
internal fun <T> Flow<T>.retryStorage(initial: (Throwable) -> T): Flow<T> = flow {
    val pauses = RetryPauses()
    var empty = true
    val content = onEach {
        empty = false
        pauses.reset()
    }
    emitAll(
        content.retryWhen { cause, _ ->
            if (cause !is Exception || cause is CancellationException) return@retryWhen false
            if (empty) emit(initial(cause))
            empty = false
            delay(pauses.next())
            true
        },
    )
}

/** Doubles from a second to a minute, because a broken file does not get better by reading it often. */
internal class RetryPauses {
    private var next = first

    fun next(): Duration = next.also { next = minOf(it * 2, longest) }

    fun reset() {
        next = first
    }

    private companion object {
        val first = 1.seconds
        val longest = 1.minutes
    }
}
