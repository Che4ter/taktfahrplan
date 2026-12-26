package app.taktfahrplan.core.data.db

import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "probe")
internal data class ProbeEntity(@PrimaryKey val id: Long, val label: String)

@Dao
internal interface ProbeDao {
    @Query("SELECT * FROM probe ORDER BY id")
    fun observeAll(): Flow<List<ProbeEntity>>

    @Insert
    suspend fun insert(probe: ProbeEntity)
}

@Database(entities = [ProbeEntity::class], version = 1)
@ConstructedBy(ProbeDatabaseConstructor::class)
internal abstract class ProbeDatabase : RoomDatabase() {
    abstract fun probeDao(): ProbeDao
}

// Room generates the actual objects.
internal expect object ProbeDatabaseConstructor : RoomDatabaseConstructor<ProbeDatabase> {
    override fun initialize(): ProbeDatabase
}
