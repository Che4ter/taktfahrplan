package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.IOException
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val newFor = 24.hours
private const val SEPARATOR = " "

/** Every session that was ever listed on this device. */
private val known = stringSetPreferencesKey("known")

/** The time in milliseconds and the session for those that joined after the first schedule and were not opened. */
private val added = stringSetPreferencesKey("added")

/**
 * Remembers which sessions this device has had, in a file of its own. The schedule database is only a cache: built again,
 * it would take every session for a new one.
 */
internal class SeenSessions(private val store: DataStore<Preferences>, private val clock: ScreenClock) {
    /** What [ScheduleRepository.newSessions] promises. */
    val new: Flow<Set<SessionId>> = combine(
        store.data.retryStorage(emptyPreferences()).map { it.addedAt() }.distinctUntilChanged(),
        clock.everyMinute(),
    ) { addedAt, _ -> addedAt.current().keys }.distinctUntilChanged()

    /**
     * Compares the whole schedule with what there was. Without any memory of that, nothing is new. Those that were
     * [enteredAgain], from the old to the new ID, are only as new as they were before.
     */
    suspend fun record(listed: Collection<SessionId>, enteredAgain: Map<String, String> = emptyMap()): Unit = edit { preferences ->
        val before = preferences[known]
        val ids = listed.map { it.value }
        preferences[known] = before.orEmpty() + ids
        if (before != null) {
            val now = clock.now()
            val added = preferences.addedAt().current()
            val old = enteredAgain.mapNotNull { (old, new) -> added[SessionId(old)]?.let { SessionId(new) to it } }
            preferences.setAddedAt(added + (ids - before - enteredAgain.values).associate { SessionId(it) to now } + old)
        }
    }

    suspend fun markOpened(id: SessionId): Unit = edit { it.setAddedAt(it.addedAt() - id) }

    /** A new session is worth less than the schedule, so a device that cannot store this does without. */
    private suspend fun edit(transform: (MutablePreferences) -> Unit) {
        try {
            store.edit(transform)
        } catch (_: IOException) {
            // The next update compares again.
        }
    }

    private fun Map<SessionId, Instant>.current(): Map<SessionId, Instant> {
        val now = clock.now()
        // Also after the clock was set back.
        return filterValues { (now - it).absoluteValue < newFor }
    }
}

private fun Preferences.addedAt(): Map<SessionId, Instant> = this[added].orEmpty().associate {
    val (time, id) = it.split(SEPARATOR, limit = 2)
    SessionId(id) to Instant.fromEpochMilliseconds(time.toLong())
}

private fun MutablePreferences.setAddedAt(sessions: Map<SessionId, Instant>) {
    this[added] = sessions.mapTo(HashSet()) { (id, time) -> "${time.toEpochMilliseconds()}$SEPARATOR${id.value}" }
}
