package app.taktfahrplan.core.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

/** What the databases keep in their files. */
class DatabaseFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()

    @AfterTest
    fun closeDatabases() = databases.close()

    private fun TestScope.openPlan(file: File) = with(databases) { planDatabase(file) }

    private fun TestScope.openSchedule(file: File) = with(databases) { scheduleDatabase(file) }

    private fun File.setSchemaVersion(version: Int) =
        BundledSQLiteDriver().open(path).use { it.execSQL("PRAGMA user_version = $version") }

    private suspend fun TestScope.writePlan(file: File): PlanSnapshot {
        val schedule = openSchedule(folder.root.resolve("any.db")).dao()
        schedule.replace(
            ScheduleRows(listOf(session("a").toEntity(position = 0)), emptyList()),
            ScheduleStateEntity(etag = null, lastSuccess = noon),
        )
        val plan = LocalPlanRepository(openPlan(file), schedule, Mutex())
        plan.setPick(session("a").id, PickState.WatchLater)
        plan.dismiss("lego")
        plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours))
        return plan.snapshot().also { databases.close() }
    }

    @Test
    fun planDatabase_reopened_keepsPlan() = runTest {
        val file = folder.root.resolve("plan.db")
        val written = writePlan(file)

        val reopened = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex())

        assertEquals(1, written.plan.picks.size)
        assertEquals(written, reopened.snapshot())
    }

    @Test
    fun planDatabase_unknownVersion_isNotErased() = runTest {
        val file = folder.root.resolve("plan.db")
        writePlan(file)
        file.setSchemaVersion(99)

        assertFailsWith<IllegalStateException> { openPlan(file).dao().read() }

        databases.close()
        file.setSchemaVersion(1)
        assertEquals(1, openPlan(file).dao().read().picks.size)
    }

    @Test
    fun scheduleDatabase_unknownVersion_isRebuilt() = runTest {
        val file = folder.root.resolve("schedule.db")
        val rows = ScheduleRows(listOf(session("a").toEntity(position = 0)), emptyList())
        openSchedule(file).dao().replace(rows, ScheduleStateEntity(etag = "one", lastSuccess = noon))
        databases.close()
        assertNotNull(openSchedule(file).dao().state())
        databases.close()
        file.setSchemaVersion(99)

        val rebuilt = openSchedule(file).dao()

        assertEquals(emptyList(), rebuilt.read().sessions)
        assertNull(rebuilt.state())
    }
}
