package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import okio.IOException
import kotlin.time.Clock
import kotlin.time.Instant

private val untoldKey = stringSetPreferencesKey("recordings_untold")
private val toldAtKey = longPreferencesKey("recordings_told_at")

/** Recordings of the plan that have come out since the visitor last heard of any. */
public interface RecordingNews {
    /**
     * Returns the planned sessions that have a recording now, ordered by start, and counts them as told.
     *
     * It returns some at most once a day in Berlin, so what comes out later that day has to wait. Of several calls at
     * the same time only one gets them. It throws a [StorageException] if the device cannot store that.
     */
    public suspend fun takeUntold(): List<PlannedSession>
}

/** Collects what [add] hands over in the file of the [PlanNewsStore], next to its entries. */
internal class StoredRecordingNews(
    private val store: DataStore<Preferences>,
    private val planDao: PlanDao,
    private val clock: Clock,
) : RecordingNews {
    /** Has to be called before the recordings of [sessions] are stored, because afterwards they are no news any more. */
    suspend fun add(sessions: Set<SessionId>) {
        if (sessions.isEmpty()) return
        edit { it[untoldKey] = it[untoldKey].orEmpty() + sessions.map(SessionId::value) }
    }

    override suspend fun takeUntold(): List<PlannedSession> {
        val picks = storage { planDao.picks() }.map { it.toPlannedSession() }
        val now = clock.now()
        var told = emptyList<PlannedSession>()
        edit { preferences ->
            val untold = preferences[untoldKey].orEmpty()
            val planned = picks.filter { it.id.value in untold }.sortedWith(compareBy({ it.start }, { it.id.value }))
            val lastTold = preferences[toldAtKey]?.let(Instant::fromEpochMilliseconds)
            val isDue = planned.isNotEmpty() && lastTold?.berlinDate() != now.berlinDate()
            told = if (isDue) planned else emptyList()
            // Whoever plans a session later sees its recording right away.
            val waiting = if (isDue) emptySet() else planned.mapTo(HashSet()) { it.id.value }
            if (waiting != untold) preferences[untoldKey] = waiting
            if (isDue) preferences[toldAtKey] = now.toEpochMilliseconds()
        }
        return told
    }

    private suspend fun edit(change: (MutablePreferences) -> Unit) {
        try {
            store.edit { change(it) }
        } catch (e: IOException) {
            throw StorageException(e)
        }
    }
}

private fun Instant.berlinDate() = toLocalDateTime(TimeZoneContext.System.get("Europe/Berlin")).date
