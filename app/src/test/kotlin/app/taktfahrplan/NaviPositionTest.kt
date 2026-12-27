package app.taktfahrplan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.data.readNaviPosition
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.NaviPosition
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

/** What Congress Navi can answer, and everything that has to look as if it was not there. */
@RunWith(RobolectricTestRunner::class)
class NaviPositionTest {
    /** Stands in for the other app. */
    class NaviProvider : ContentProvider() {
        var answer: (Array<String>) -> Cursor? = { null }
        val asked = mutableListOf<Uri>()

        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? {
            asked += uri
            return answer(checkNotNull(projection))
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    }

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val time = Instant.parse("2026-12-27T13:37:00Z")
    private val row = mapOf(
        "level" to "z",
        "x" to 250.5,
        "y" to 300.25,
        "accuracy_m" to 6.0,
        "measured_at" to time.toEpochMilliseconds(),
        "source" to "steps",
        "speed_mps" to 1.2,
    )

    private fun install(answer: (Array<String>) -> Cursor?): NaviProvider {
        val info = ProviderInfo().apply { authority = "app.congressnavi.position" }
        return Robolectric.buildContentProvider(NaviProvider::class.java).create(info).get().also { it.answer = answer }
    }

    /** Like the provider of the other app, which leaves out the columns it does not know. */
    private fun cursor(columns: Array<String>, vararg rows: Map<String, Any?>): Cursor {
        val known = columns.filter { column -> rows.all { column in it } }.toTypedArray()
        return MatrixCursor(known).apply { rows.forEach { row -> addRow(known.map(row::get)) } }
    }

    private fun read(): NaviPosition? = runBlocking { application.contentResolver.readNaviPosition(Dispatchers.Unconfined) }

    @Test
    fun read_position_isTaken() {
        val navi = install { cursor(it, row) }

        assertEquals(NaviPosition(MapPoint(213, 250.5, 300.25), 6.0, time, 1.2), read())
        assertEquals(listOf("content://app.congressnavi.position/current"), navi.asked.map { it.toString() })
    }

    @Test
    fun read_withoutPace_isTakenWithoutOne() {
        install { cursor(it, row - "speed_mps") }

        assertEquals(NaviPosition(MapPoint(213, 250.5, 300.25), 6.0, time, walkingSpeed = null), read())
    }

    @Test
    fun read_appMissing_isNothing() = assertNull(read())

    @Test
    fun read_refusedEmptyOrBroken_isNothing() {
        val answers = listOf<(Array<String>) -> Cursor?>(
            { throw SecurityException("Permission Denial") },
            { throw IllegalStateException("broken") },
            { null },
            { cursor(it) },
            { MatrixCursor(emptyArray()).apply { addRow(emptyArray<Any>()) } },
            { cursor(it, row - "x") },
            { cursor(it, row + ("x" to null)) },
            { cursor(it, row + ("x" to "far away")) },
            { cursor(it, row + ("measured_at" to "yesterday")) },
            { cursor(it, row + ("level" to 7)) },
        )

        answers.forEachIndexed { index, answer ->
            install(answer)
            assertNull("Answer $index", read())
        }
    }

    @Test
    fun manifest_asksForThePosition() {
        val info = application.packageManager.getPackageInfo(application.packageName, PackageManager.GET_PERMISSIONS)

        assertTrue("app.congressnavi.permission.READ_POSITION" in checkNotNull(info.requestedPermissions))
    }

    @Test
    fun activity_comesToTheForeground_asksEachTimeButNotAfterARotation() {
        val data = FakeDataContainer()
        var asked = 0
        data.positionRepository.onRefresh = { asked++ }
        application.container = AppContainer(data, FakeClock())

        val activity = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).setup()
        assertEquals(1, asked)
        activity.pause().stop().restart()
        assertEquals(2, asked)
        activity.resume().recreate()
        assertEquals(2, asked)
    }
}
