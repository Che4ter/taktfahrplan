package app.taktfahrplan.core.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DataStoreSettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { folder.root.resolve("settings.preferences_pb") }

    private fun TestScope.store(job: Job = Job(backgroundScope.coroutineContext[Job])) =
        preferencesStore(CoroutineScope(StandardTestDispatcher(testScheduler) + job)) { file.toOkioPath() }

    @Test
    fun settings_update_isStored() = runTest {
        val firstRun = Job()
        checkSettings(DataStoreSettingsRepository(store(firstRun)))
        firstRun.cancelAndJoin()

        assertEquals(changedSettings, DataStoreSettingsRepository(store()).settings.first())
    }

    @Test
    fun settings_corruptedFile_areDefaultsAndWritable() = runTest {
        file.writeBytes(ByteArray(64) { 0x7F })
        val repository = DataStoreSettingsRepository(store())

        assertEquals(Settings(), repository.settings.first())

        repository.update { it.copy(assistant = true) }
        assertEquals(Settings(assistant = true), repository.settings.first())
    }

    @Test
    fun settings_unusableFile_areDefaultsAndUpdateThrows() = runTest {
        file.resolve("not empty").mkdirs()
        val repository = DataStoreSettingsRepository(store())

        assertEquals(Settings(), repository.settings.first())
        assertFailsWith<StorageException> { repository.update { it.copy(assistant = true) } }
    }

    @Test
    fun settings_unknownAppearance_followsTheSystem() = runTest {
        val store = store()
        store.edit { it[stringPreferencesKey("appearance")] = "Sepia" }

        assertEquals(Appearance.System, DataStoreSettingsRepository(store).settings.first().appearance)
    }

    @Test
    fun settings_unknownNames_areDefaults() = runTest {
        val store = store()
        store.edit {
            it[stringPreferencesKey("color_mode")] = "Mood"
            it[stringPreferencesKey("schedule_view")] = "Map"
        }

        assertEquals(Settings(), DataStoreSettingsRepository(store).settings.first())
    }
}
