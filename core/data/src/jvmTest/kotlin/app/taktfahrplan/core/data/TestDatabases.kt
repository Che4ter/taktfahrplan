package app.taktfahrplan.core.data

import androidx.room3.Room
import androidx.room3.RoomDatabase
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.db.buildPlanDatabase
import app.taktfahrplan.core.data.db.buildScheduleDatabase
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import java.io.File

/** Databases as in the app, except for where they are and that queries run on the dispatcher of the test. */
internal class TestDatabases : AutoCloseable {
    private val open = mutableListOf<RoomDatabase>()

    fun TestScope.scheduleDatabase(file: File? = null): ScheduleDatabase =
        builder<ScheduleDatabase>(file).setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .buildScheduleDatabase().also(open::add)

    fun TestScope.planDatabase(file: File? = null): PlanDatabase =
        builder<PlanDatabase>(file).setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .buildPlanDatabase().also(open::add)

    override fun close() {
        open.forEach { it.close() }
        open.clear()
    }

    private inline fun <reified T : RoomDatabase> builder(file: File?): RoomDatabase.Builder<T> =
        if (file == null) Room.inMemoryDatabaseBuilder<T>() else Room.databaseBuilder<T>(file.path)
}
