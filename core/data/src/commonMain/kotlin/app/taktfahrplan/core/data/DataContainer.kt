package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.WalkingTimes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Clock

/** Builds the data layer. The app holds one instance, because the databases and repositories must exist only once. */
public class DataContainer internal constructor(
    scheduleDatabase: ScheduleDatabase,
    planDatabase: PlanDatabase,
    settingsStore: DataStore<Preferences>,
    fetchSchedule: suspend (etag: String?) -> FeedResult,
    scope: CoroutineScope,
    clock: Clock,
) {
    /** Held while session data is copied from the schedule to the plan. */
    private val copying = Mutex()

    public val scheduleRepository: ScheduleRepository = OfflineFirstScheduleRepository(
        fetch = fetchSchedule,
        scheduleDao = scheduleDatabase.dao(),
        planDao = planDatabase.dao(),
        copying = copying,
        scope = scope,
        clock = clock,
    )

    public val planRepository: PlanRepository = LocalPlanRepository(planDatabase, scheduleDatabase.dao(), copying)

    public val settingsRepository: SettingsRepository = DataStoreSettingsRepository(settingsStore)

    public val scheduleSync: ScheduleSync = ScheduleSync(scheduleRepository, scope, clock)

    /** The first access reads a file. */
    public val walkingTimes: WalkingTimes
        get() = RoomPlaces.bundled.walkingTimes
}
