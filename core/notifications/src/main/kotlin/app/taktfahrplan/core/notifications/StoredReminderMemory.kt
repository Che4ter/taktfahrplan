package app.taktfahrplan.core.notifications

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.io.IOException
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val dismissedKey = stringSetPreferencesKey("dismissed")
private val waysKey = stringSetPreferencesKey("ways")
private val offsetKey = intPreferencesKey("refresh_offset_seconds")
private val askedKey = booleanPreferencesKey("permission_asked")

/** Added to the five minutes, this stays below the time for which a loaded schedule counts as current. */
private val maxRefreshOffset = 4.minutes

/** Keeps it in a preferences file, and until the process ends also what that file could not take. */
internal class StoredReminderMemory(
    private val store: DataStore<Preferences>,
    private val random: Random = Random,
) : ReminderMemory {
    private val unsaved = MutableStateFlow(emptySet<String>())
    private val waysNow = MutableStateFlow<Map<String, KnownWay>?>(null)
    private val newOffset by lazy { random.nextInt(maxRefreshOffset.inWholeSeconds.toInt() + 1) }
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

    override suspend fun knownWays(): Map<String, KnownWay> =
        waysNow.value ?: preferences.first()[waysKey].orEmpty().mapNotNull { it.toWay() }.toMap()

    override suspend fun rememberWays(ways: Map<String, KnownWay>) {
        if (ways == knownWays()) return
        waysNow.value = ways
        save { it[waysKey] = ways.mapTo(HashSet()) { (appointment, way) -> way.toText(appointment) } }
    }

    override suspend fun refreshOffset(): Duration {
        preferences.first()[offsetKey]?.let { return it.seconds }
        save { it[offsetKey] = newOffset }
        return newOffset.seconds
    }

    private suspend fun save(change: (MutablePreferences) -> Unit) {
        try {
            store.edit(change)
        } catch (_: IOException) {
            // It counts until the process ends. After that a reminder at most comes once more, or without its way.
        }
    }
}

private fun KnownWay.toText(appointment: String): String =
    "${leaveAt.toEpochMilliseconds()} $isEstimate $appointment"

private fun String.toWay(): Pair<String, KnownWay>? {
    val parts = split(' ', limit = 3)
    val leaveAt = parts[0].toLongOrNull() ?: return null
    val isEstimate = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: return null
    val appointment = parts.getOrNull(2) ?: return null
    return appointment to KnownWay(Instant.fromEpochMilliseconds(leaveAt), isEstimate)
}

/** Reads the start that every [Reminder.appointment] begins with. */
private fun String.startsAfter(now: Instant): Boolean =
    substringBefore(' ').toLongOrNull()?.let { it > now.toEpochMilliseconds() } == true
