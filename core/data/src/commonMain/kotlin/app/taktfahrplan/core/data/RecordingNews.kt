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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
     * Calls [show] with the planned sessions that have a recording now, ordered by start, if there are any.
     *
     * It does so at most once a day in Berlin, and what comes out later that day has to wait. They count as told only
     * afterwards. So if the process ends in between, they are shown twice rather than never. Of several calls at the same
     * time only one shows them. It throws a [StorageException] if the device cannot store that they were shown.
     */
    public suspend fun tellNew(show: suspend (List<PlannedSession>) -> Unit)
}

/** Collects what [add] hands over in the file of the [PlanNewsStore], next to its entries. */
internal class StoredRecordingNews(
    private val store: DataStore<Preferences>,
    private val planDao: PlanDao,
    private val clock: Clock,
) : RecordingNews {
    private val telling = Mutex()

    /** Has to be called before the recordings of [sessions] are stored, because afterwards they are no news any more. */
    suspend fun add(sessions: Set<SessionId>) {
        if (sessions.isEmpty()) return
        edit { it[untoldKey] = it[untoldKey].orEmpty() + sessions.map(SessionId::value) }
    }

    override suspend fun tellNew(show: suspend (List<PlannedSession>) -> Unit): Unit = telling.withLock {
        val picks = storage { planDao.picks() }.map { it.toPlannedSession() }
        val preferences = read()
        val untold = preferences[untoldKey].orEmpty()
        val planned = picks.filter { it.id.value in untold }.sortedWith(compareBy({ it.start }, { it.id.value }))
        val now = clock.now()
        val lastTold = preferences[toldAtKey]?.let(Instant::fromEpochMilliseconds)
        val isDue = planned.isNotEmpty() && lastTold?.berlinDate() != now.berlinDate()

        if (isDue) show(planned)
        // Whoever plans a session later sees its recording right away.
        val done = if (isDue) untold else untold - planned.mapTo(HashSet()) { it.id.value }
        if (done.isEmpty()) return@withLock
        edit {
            // Others can have come in the meantime.
            it[untoldKey] = it[untoldKey].orEmpty() - done
            if (isDue) it[toldAtKey] = now.toEpochMilliseconds()
        }
    }

    private suspend fun read(): Preferences = try {
        store.data.first()
    } catch (e: IOException) {
        throw StorageException(e)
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
