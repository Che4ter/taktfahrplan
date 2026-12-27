package app.taktfahrplan.core.notifications

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.io.IOException
import kotlin.time.Instant

private val dismissedKey = stringSetPreferencesKey("dismissed")
private val askedKey = booleanPreferencesKey("permission_asked")

/** Keeps it in a preferences file, and until the process ends also what that file could not take. */
internal class StoredReminderMemory(private val store: DataStore<Preferences>) : ReminderMemory {
    private val unsaved = MutableStateFlow(emptySet<String>())
    private val askedNow = MutableStateFlow(false)

    private val preferences: Flow<Preferences> =
        store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    /** Whether the visitor was asked to allow notifications. Nobody is asked twice. */
    val permissionAsked: Flow<Boolean> =
        combine(preferences, askedNow) { stored, now -> now || stored[askedKey] == true }.distinctUntilChanged()

    suspend fun rememberPermissionAsked() {
        askedNow.value = true
        save { it[askedKey] = true }
    }

    override suspend fun dismissed(): Set<String> = unsaved.value + preferences.first()[dismissedKey].orEmpty()

    override suspend fun dismiss(reminder: Reminder, now: Instant) {
        // The system also calls it a dismissal when it takes a reminder back at the start.
        val current = (dismissed() + reminder.appointment).filterTo(HashSet()) { it.startsAfter(now) }
        unsaved.update { current }
        save { it[dismissedKey] = current }
    }

    private suspend fun save(change: (MutablePreferences) -> Unit) {
        try {
            store.edit(change)
        } catch (_: IOException) {
            // It counts until the process ends, and then the visitor sees the reminder once more.
        }
    }
}

/** Reads the start that every [Reminder.appointment] begins with. */
private fun String.startsAfter(now: Instant): Boolean =
    substringBefore(' ').toLongOrNull()?.let { it > now.toEpochMilliseconds() } == true
