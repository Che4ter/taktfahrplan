package app.taktfahrplan.core.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.db.isNewerPlan
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.testing.setWatched
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder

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

    private suspend fun TestScope.writePlan(file: File): Plan {
        val schedule = openSchedule(folder.root.resolve("any.db")).dao()
        schedule.replace(
            ScheduleRows(listOf(session("a").toEntity(position = 0)), emptyList()),
            ScheduleStateEntity(etag = null, lastSuccess = noon),
        )
        val plan = LocalPlanRepository(openPlan(file), schedule, Mutex(), backgroundScope)
        plan.setPick(session("a").id, PickState.WatchLater)
        plan.setWatched(session("a").id, true)
        plan.dismiss("lego")
        plan.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours))
        return plan.plan.first().also { databases.close() }
    }

    @Test
    fun planDatabase_reopened_keepsPlan() = runTest {
        val file = folder.root.resolve("plan.db")
        val written = writePlan(file)

        val reopened = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex(), backgroundScope)

        assertEquals(true, written.picks.values.single().isWatched)
        assertEquals(written, reopened.plan.first())
    }

    /** The reminders have only a few seconds, and between two attempts the phone may have slept. */
    @Test
    fun planDatabase_readableAgain_isReadForTheNextReader() = runTest {
        val file = folder.root.resolve("plan.db")
        val written = writePlan(file)
        file.setSchemaVersion(99)
        val plan = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex(), backgroundScope)
        assertEquals(PlanState.FromNewerApp, plan.planState.first())

        file.setSchemaVersion(PlanDatabase.VERSION)

        assertEquals(PlanState.Readable(written), plan.planState.first())
    }

    @Test
    fun planDatabase_firstVersion_keepsPlanAndGetsRooms() = runTest {
        val file = folder.root.resolve("plan.db")
        createFirstPlanDatabase(file)

        val plan = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex(), backgroundScope)

        val talk = PlannedSession(SessionId("talk"), PickState.Going, "Lessons learned", noon, noon + 1.hours, "fork")
        val yoga = PlannedSession(SessionId("yoga"), PickState.WatchLater, "Yoga", noon + 2.hours, noon + 3.hours, place = null)
        assertEquals(mapOf(talk.id to talk, yoga.id to yoga), plan.plan.first().picks)
        val shift = PlanItem.Own(7, "Shift", noon, noon + 1.hours, roomId = null)
        assertEquals(listOf(shift), plan.plan.first().own)
        assertEquals(setOf("lego"), plan.plan.first().dismissed)
        plan.saveOwn(shift.copy(roomId = RoomId("fork")))
        assertEquals(RoomId("fork"), plan.plan.first().own.single().roomId)
    }

    /** As 0.0.5 wrote it. */
    @Test
    fun planDatabase_secondVersion_keepsEverything() = runTest {
        val file = folder.root.resolve("plan.db")
        BundledSQLiteDriver().open(file.path).use { database ->
            database.createSchema("${PlanDatabase::class.qualifiedName}/2.json")
            val (start, end) = (0..1).map { (noon + it.hours).toEpochMilliseconds() }
            database.execSQL("INSERT INTO pick VALUES ('talk', 'Going', 'Lessons learned', $start, $end, 'fork')")
            database.execSQL("INSERT INTO own_item VALUES (7, 'Shift', $start, $end, 'room-fork')")
            database.execSQL("INSERT INTO dismissed VALUES ('lego', 'Lego 2'), ('yoga full', NULL), ('talk id', 'Talk (FULL)')")
            database.execSQL("INSERT INTO dismissed VALUES ('knots full', 'Knots (FULL)'), ('knots', 'Knots'), ('ropes ausgebucht', 'Ropes [ausgebucht] 1')")
            database.execSQL("PRAGMA user_version = 2")
        }

        val repository = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex(), backgroundScope)

        val plan = repository.plan.first()
        val talk = PlannedSession(SessionId("talk"), PickState.Going, "Lessons learned", noon, noon + 1.hours, "fork", previousId = null)
        assertEquals(mapOf(talk.id to talk), plan.picks)
        assertEquals(listOf(PlanItem.Own(7, "Shift", noon, noon + 1.hours, RoomId("room-fork"))), plan.own)
        // Without the words about the state in the brackets, and as they were where nobody knows how they were made.
        assertEquals(setOf("lego", "yoga full", "talk id", "knots", "ropes"), plan.dismissed)
    }

    /** As 0.0.6 to 0.3.3 wrote it. */
    @Test
    fun planDatabase_thirdVersion_keepsEverythingAndNothingIsWatched() = runTest {
        val file = folder.root.resolve("plan.db")
        val (start, end) = (0..1).map { (noon + it.hours).toEpochMilliseconds() }
        BundledSQLiteDriver().open(file.path).use { database ->
            database.createSchema("${PlanDatabase::class.qualifiedName}/3.json")
            database.execSQL("INSERT INTO pick VALUES ('talk', 'WatchLater', 'Lessons learned', $start, $end, 'fork', 'before')")
            database.execSQL("INSERT INTO own_item VALUES (7, 'Shift', $start, $end, 'room-fork')")
            database.execSQL("INSERT INTO dismissed VALUES ('lego', 'Lego')")
            database.execSQL("PRAGMA user_version = 3")
        }

        val repository = LocalPlanRepository(openPlan(file), openSchedule(folder.root.resolve("other.db")).dao(), Mutex(), backgroundScope)

        val talk = PlannedSession(
            SessionId("talk"), PickState.WatchLater, "Lessons learned", noon, noon + 1.hours, "fork", SessionId("before"), isWatched = false,
        )
        val shift = PlanItem.Own(7, "Shift", noon, noon + 1.hours, RoomId("room-fork"))
        assertEquals(Plan(mapOf(talk.id to talk), listOf(shift), setOf("lego")), repository.plan.first())
        repository.setWatched(talk.id, true)
        assertEquals(talk.copy(isWatched = true), repository.plan.first().picks[talk.id])
    }

    /** As the first release created it, with two picks, one own entry and one dismissed title. */
    private fun createFirstPlanDatabase(file: File) = BundledSQLiteDriver().open(file.path).use { database ->
        database.createSchema("${PlanDatabase::class.qualifiedName}/1.json")
        val (start, end, laterStart, laterEnd) = (0..3).map { (noon + it.hours).toEpochMilliseconds() }
        database.execSQL("INSERT INTO pick VALUES ('talk', 'Going', 'Lessons learned', $start, $end, 'fork')")
        database.execSQL("INSERT INTO pick VALUES ('yoga', 'WatchLater', 'Yoga', $laterStart, $laterEnd, NULL)")
        database.execSQL("INSERT INTO own_item VALUES (7, 'Shift', $start, $end)")
        database.execSQL("INSERT INTO dismissed VALUES ('lego', NULL)")
        database.execSQL("PRAGMA user_version = 1")
    }

    private fun SQLiteConnection.createSchema(file: String) {
        val schema = Json.parseToJsonElement(File("schemas/$file").readText()).jsonObject.getValue("database").jsonObject
        schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
            val table = entity.getValue("tableName").jsonPrimitive.content
            execSQL(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
        }
        schema.getValue("setupQueries").jsonArray.forEach { execSQL(it.jsonPrimitive.content) }
    }

    @Test
    fun scheduleDatabase_versionBefore_keepsTheSchedule() = runTest {
        val file = folder.root.resolve("schedule.db")
        BundledSQLiteDriver().open(file.path).use { database ->
            database.createSchema("${ScheduleDatabase::class.qualifiedName}/2.json")
            database.execSQL("INSERT INTO room VALUES ('fork', 'fork', 'B7', NULL)")
            database.execSQL("INSERT INTO schedule_state (etag, lastSuccess, id) VALUES ('one', 5, 0)")
            database.execSQL("PRAGMA user_version = 2")
        }

        val dao = openSchedule(file).dao()

        assertEquals("fork", dao.rooms().single().id)
        val state = assertNotNull(dao.state())
        assertEquals("one" to null, state.etag to state.appVersion)
    }

    /** As 0.0.6 wrote it. */
    @Test
    fun scheduleDatabase_thirdVersion_keepsTheSessions() = runTest {
        val file = folder.root.resolve("schedule.db")
        val old = session("a").toEntity(position = 4)
        BundledSQLiteDriver().open(file.path).use { database ->
            database.createSchema("${ScheduleDatabase::class.qualifiedName}/3.json")
            val (start, end) = listOf(old.startTime, old.endTime).map { it.toEpochMilliseconds() }
            database.execSQL(
                """
                INSERT INTO session VALUES ('a', 4, '${old.title}', '["Ada","Grace \"Amazing\" Hopper"]', $start, $end, '${old.roomId}', NULL,
                    'Workshop', 'Science', '["de"]', '["en","fr"]', 'Kurz', NULL, 'Lang', 'Long', 1, '${old.hubUrl}', '${old.repeatKey}', 0)
                """,
            )
            database.execSQL("INSERT INTO schedule_state VALUES ('one', 5, 6, NULL, 0)")
            database.execSQL("PRAGMA user_version = 3")
        }

        val dao = openSchedule(file).dao()

        assertEquals(old, dao.read().sessions.single())
        assertNull(old.mapSlug)
        assertEquals("one" to 6L, dao.state()?.let { it.etag to it.appVersion })
    }

    @Test
    fun planDatabase_unknownVersion_isNotErased() = runTest {
        val file = folder.root.resolve("plan.db")
        writePlan(file)
        file.setSchemaVersion(99)

        val failure = assertFailsWith<Exception> { openPlan(file).dao().read() }
        assertTrue(failure.isNewerPlan())

        databases.close()
        file.setSchemaVersion(PlanDatabase.VERSION)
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
