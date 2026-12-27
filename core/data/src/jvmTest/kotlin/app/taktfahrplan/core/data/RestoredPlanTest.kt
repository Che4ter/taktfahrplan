package app.taktfahrplan.core.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** A plan that Android has put back on a new phone. There is no schedule yet, because that is not saved. */
class RestoredPlanTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = TestDatabases()

    @AfterTest
    fun closeDatabases() = databases.close()

    private fun TestScope.open(plan: File) = with(databases) {
        LocalPlanRepository(planDatabase(plan), scheduleDatabase().dao(), Mutex(), backgroundScope)
    }

    /** Plans a session, dismisses another and adds an own entry, and leaves the database open as if the app still ran. */
    private suspend fun TestScope.writePlan(file: File): Plan {
        val schedule = with(databases) { scheduleDatabase() }.dao()
        schedule.replace(
            ScheduleRows(listOf(session("a").toEntity(position = 0)), emptyList()),
            ScheduleStateEntity(etag = null, lastSuccess = noon),
        )
        val plan = LocalPlanRepository(with(databases) { planDatabase(file) }, schedule, Mutex(), backgroundScope)
        plan.setPick(session("a").id, PickState.Going)
        plan.dismiss("lego")
        plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours))
        return plan.plan.first()
    }

    @Test
    fun plan_savedWhileTheDatabaseWasOpen_isComplete() = runTest {
        val file = folder.root.resolve("plan.db")
        val written = writePlan(file)
        val restored = folder.newFolder().resolve("plan.db")
        assertTrue(File("${file.path}-wal").length() > 0, "Nothing is in the file that the test is about")

        for (suffix in listOf("", "-wal")) File(file.path + suffix).copyTo(File(restored.path + suffix))

        assertEquals(1, written.picks.size)
        assertEquals(written, open(restored).plan.first())
    }

    @Test
    fun plan_fromANewerApp_isLeftAloneUntilTheAppIsUpdated() = runTest {
        val file = folder.root.resolve("plan.db")
        val written = writePlan(file)
        databases.close()
        val version = file.changeVersion(99)

        val restored = open(file)
        assertEquals(PlanState.FromNewerApp, restored.planState.first())
        assertEquals(emptyMap(), restored.plan.first().picks)
        assertFailsWith<StorageException> { restored.saveOwn(PlanItem.Own(0, "Breakfast", noon, noon + 1.hours)) }

        databases.close()
        file.changeVersion(version)
        assertEquals(written, open(file).plan.first())
    }

    /** Returns the version before. */
    private fun File.changeVersion(to: Int): Int = BundledSQLiteDriver().open(path).use { database ->
        val before = database.prepare("PRAGMA user_version").use {
            it.step()
            it.getInt(0)
        }
        database.execSQL("PRAGMA user_version = $to")
        before
    }
}
