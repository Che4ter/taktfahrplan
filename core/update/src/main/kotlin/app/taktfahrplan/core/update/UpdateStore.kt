package app.taktfahrplan.core.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.IOException

private val enabledKey = booleanPreferencesKey("enabled")
private val testVersionsKey = booleanPreferencesKey("test_versions")
private val hiddenVersionKey = intPreferencesKey("hidden_version")
private val lastCheckKey = longPreferencesKey("last_check")
private val lastFailureKey = longPreferencesKey("last_failure")
private val manifestKey = stringPreferencesKey("manifest")

/** What the app remembers about updates. */
internal data class StoredUpdates(
    val enabled: Boolean,
    /** Whether the visitor also wants versions that are not finished. */
    val testVersions: Boolean,
    /** The version the visitor does not want to be reminded of. */
    val hiddenVersion: Int?,
    /** When GitHub last answered. */
    val lastCheck: Instant?,
    /** When a search or a download last failed. */
    val lastFailure: Instant?,
    /** The newest release GitHub told of, which can be the installed one by now. */
    val release: Release?,
)

/** Keeps [StoredUpdates] in a file of its own, because the variant for stores has no use for it. */
internal class UpdateStore(private val store: DataStore<Preferences>) {
    val updates: Flow<StoredUpdates> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toStoredUpdates() }
        .distinctUntilChanged()

    suspend fun setEnabled(enabled: Boolean): Unit = edit { it[enabledKey] = enabled }

    /** Also forgets when GitHub was last asked, because that was another question. */
    suspend fun setTestVersions(wanted: Boolean): Unit = edit {
        it[testVersionsKey] = wanted
        it.remove(lastCheckKey)
        it.remove(lastFailureKey)
    }

    suspend fun hide(versionCode: Int): Unit = edit { it[hiddenVersionKey] = versionCode }

    /** Remembers that GitHub answered [at] this time, and the [manifest] if there was one. */
    suspend fun setChecked(at: Instant, manifest: String?): Unit = edit {
        it[lastCheckKey] = at.toEpochMilliseconds()
        if (manifest != null) it[manifestKey] = manifest
    }

    /** Remembers a failure [at] this time. What GitHub answered before no longer counts as current. */
    suspend fun setFailed(at: Instant): Unit = edit {
        it.remove(lastCheckKey)
        it[lastFailureKey] = at.toEpochMilliseconds()
    }

    private suspend fun edit(change: (MutablePreferences) -> Unit) {
        try {
            store.edit { change(it) }
        } catch (_: IOException) {
            // The file stays as it was, and so does everything that is shown from it.
        }
    }

    private fun Preferences.toStoredUpdates() = StoredUpdates(
        enabled = this[enabledKey] ?: true,
        testVersions = this[testVersionsKey] ?: false,
        hiddenVersion = this[hiddenVersionKey],
        lastCheck = this[lastCheckKey]?.let(Instant::fromEpochMilliseconds),
        lastFailure = this[lastFailureKey]?.let(Instant::fromEpochMilliseconds),
        release = this[manifestKey]?.let(::parseRelease),
    )
}
