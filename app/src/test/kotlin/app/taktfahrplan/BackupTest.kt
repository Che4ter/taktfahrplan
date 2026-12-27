package app.taktfahrplan

import android.app.backup.BackupAgent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.w3c.dom.Element
import org.w3c.dom.NodeList

/** What leaves the phone with the backup of Android, and what a new phone gets. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    /**
     * Every place where the code keeps something, and whether Android saves it. A new one needs its line here, and a
     * saved one also in `data_extraction_rules.xml`. Only what the visitor has entered or chosen is worth saving.
     */
    private val storedFiles = mapOf(
        "getDatabasePath plan.db" to Saved.Yes,
        "filesDir settings.preferences_pb" to Saved.Yes,
        "filesDir update.preferences_pb" to Saved.Yes,
        // Loaded or drawn again.
        "getDatabasePath schedule.db" to Saved.No,
        "cacheDir update" to Saved.No,
        "cacheDir share" to Saved.No,
        // Where the visitor is or was is nobody else's business, and it does not count for long.
        "filesDir position.preferences_pb" to Saved.No,
        // Only true for the phone they are on.
        "filesDir reminders.preferences_pb" to Saved.No,
        "filesDir seen_sessions.preferences_pb" to Saved.No,
        "filesDir news.preferences_pb" to Saved.No,
        "noBackupFilesDir widget_preview" to Saved.No,
    )

    private enum class Saved { Yes, No }

    private val rules = read("src/main/res/xml/data_extraction_rules.xml")

    @Test
    fun storedFiles_inTheCode_areAllNamedHere() {
        assertEquals(storedFiles.keys.sorted(), placesInTheCode().sorted())
    }

    @Test
    fun cloudBackupAndDeviceTransfer_takeOnlyWhatIsSaved() {
        val expected = storedFiles.filterValues { it == Saved.Yes }.keys.flatMap { place ->
            val (folder, name) = place.split(' ')
            // The latest changes of a database can still be in the files beside it.
            if (folder == "filesDir") listOf("file $name") else listOf("", "-wal", "-journal").map { "database $name$it" }
        }.toSet()

        for (section in listOf("cloud-backup", "device-transfer")) {
            assertEquals(section, expected, rulesOf(section, "include"))
            assertEquals(section, emptySet<String>(), rulesOf(section, "exclude"))
        }
    }

    @Test
    fun cloudBackup_withoutEncryption_doesNotHappen() {
        assertEquals("true", section("cloud-backup").getAttribute("disableIfNoEncryptionCapabilities"))
    }

    @Test
    fun manifest_restore_takesAnyVersionAndKeepsTheAppClosed() {
        val info = RuntimeEnvironment.getApplication().applicationInfo

        assertTrue(info.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
        assertTrue(info.flags and ApplicationInfo.FLAG_RESTORE_ANY_VERSION != 0)
        // Else the agent would have to save the files itself.
        assertTrue(info.flags and ApplicationInfo.FLAG_FULL_BACKUP_ONLY != 0)
        assertTrue(BackupAgent::class.java.isAssignableFrom(Class.forName(info.backupAgentName)))
        // Robolectric does not know the properties of an application.
        val properties = read("src/main/AndroidManifest.xml").getElementsByTagName("property")
        val closed = properties.elements().single {
            it.getAttribute("android:name") == PackageManager.PROPERTY_USE_RESTRICTED_BACKUP_MODE
        }
        assertEquals("true", closed.getAttribute("android:value"))
    }

    private fun section(name: String) = rules.getElementsByTagName(name).item(0) as Element

    private fun rulesOf(section: String, rule: String): Set<String> =
        section(section).getElementsByTagName(rule).elements()
            .mapTo(HashSet()) { "${it.getAttribute("domain")} ${it.getAttribute("path")}" }

    private fun read(path: String): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun NodeList.elements() = (0..<length).map { item(it) as Element }

    /** The folder and the name of everything the code of the app stores. */
    private fun placesInTheCode(): Set<String> {
        val sources = File("..").walkTopDown()
            .onEnter { it.name == ".." || !it.name.startsWith(".") && it.name !in setOf("build", "build-logic") }
            .filter { it.extension == "kt" && !it.path.contains(Regex("/src/(test|\\w+Test|testGithub)/")) }
            .map { it.readText() }
            .toList()
        assertTrue(sources.size > 100)
        return sources.flatMap { source -> storage.findAll(source).map { it.groupValues } }
            .mapTo(HashSet()) { (all, folder, name) ->
                val constant = Regex("""(\w+)\.(\w+)""").matchEntire(name)?.groupValues
                val file = if (constant == null) name.trim('"') else sources.valueOf(constant[1], constant[2])
                if (name.isEmpty()) all else "$folder $file"
            }
    }

    private fun List<String>.valueOf(owner: String, constant: String): String =
        first { Regex("""class $owner\b""") in it && "const val $constant" in it }
            .substringAfter("const val $constant = \"").substringBefore('"')

    private companion object {
        const val FOLDERS = "filesDir|cacheDir|noBackupFilesDir|codeCacheDir|dataDir|obbDir|externalCacheDir|getExternalFilesDir|" +
            "getDir|getDatabasePath|openOrCreateDatabase|getSharedPreferences|openFileOutput|createDeviceProtectedStorageContext"

        /** The folder or the function, and what follows in brackets. */
        val storage = Regex("""\b($FOLDERS)\b(?:(?:\.resolve)?\(([^)]*)\))?""")
    }
}
