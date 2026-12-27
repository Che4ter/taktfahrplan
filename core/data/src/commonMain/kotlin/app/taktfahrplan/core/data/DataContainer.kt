package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.data.network.MediaFeed
import app.taktfahrplan.core.model.NaviPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex

/** What the data layer offers. The app holds one instance, because the databases and repositories must exist only once. */
public interface DataContainer {
    public val scheduleRepository: ScheduleRepository
    public val planRepository: PlanRepository
    public val settingsRepository: SettingsRepository
    public val positionRepository: PositionRepository
    public val mediaRepository: MediaRepository
    public val planNews: PlanNewsRepository
    public val recordingNews: RecordingNews
    public val scheduleSync: ScheduleSync
    public val mediaSync: MediaSync
    public val backgroundSync: BackgroundSync
    public val whatsNext: WhatsNext
}

/** Builds the data layer on databases and files. */
internal class StoredDataContainer(
    scheduleDatabase: ScheduleDatabase,
    planDatabase: PlanDatabase,
    settingsStore: DataStore<Preferences>,
    positionStore: DataStore<Preferences>,
    seenStore: DataStore<Preferences>,
    newsStore: DataStore<Preferences>,
    fetchSchedule: suspend (etag: String?) -> FeedResult,
    mediaFeed: MediaFeed,
    isMetered: () -> Boolean,
    readNavi: suspend () -> NaviPosition?,
    scope: CoroutineScope,
    clock: ScreenClock,
    /** Goes up with every update of the app. */
    appVersion: Long,
    bundledSchedule: () -> BundledSchedule?,
) : DataContainer {
    /** Held while session data is copied from the schedule to the plan. */
    private val copying = Mutex()

    private val newsMemory = PlanNewsStore(newsStore, clock)

    private val storedPlan = LocalPlanRepository(planDatabase, scheduleDatabase.dao(), copying, scope, newsMemory::forget)
    override val planRepository: PlanRepository = storedPlan

    private val newRecordings = StoredRecordingNews(newsStore, planDatabase.dao(), clock)
    override val recordingNews: RecordingNews = newRecordings

    override val mediaRepository: MediaRepository =
        CachedMediaRepository(mediaFeed, scheduleDatabase.mediaDao(), clock, newRecordings::add)

    override val scheduleRepository: ScheduleRepository = OfflineFirstScheduleRepository(
        fetch = fetchSchedule,
        scheduleDao = scheduleDatabase.dao(),
        planDao = planDatabase.dao(),
        copying = copying,
        seen = SeenSessions(seenStore, clock),
        scope = scope,
        clock = clock,
        appVersion = appVersion,
        news = newsMemory,
        onPlanUpdated = storedPlan::refresh,
        recorded = mediaRepository.media.map { it.recordings.keys },
        bundled = bundledSchedule,
    )

    override val settingsRepository: SettingsRepository = DataStoreSettingsRepository(settingsStore)

    override val positionRepository: PositionRepository =
        LocalPositionRepository(positionStore, clock, scheduleRepository.rooms, scope, readNavi)

    override val planNews: PlanNewsRepository = StoredPlanNewsRepository(
        store = newsMemory,
        scheduleDao = scheduleDatabase.dao(),
        planDao = planDatabase.dao(),
        schedule = scheduleRepository,
        plan = planRepository,
        clock = clock,
    )

    override val scheduleSync: ScheduleSync = ScheduleSync(scheduleRepository, scope, clock, isMetered)

    override val mediaSync: MediaSync = MediaSync(mediaRepository, scheduleRepository, scope, clock)

    override val backgroundSync: BackgroundSync =
        BackgroundSync(scheduleSync, scheduleRepository, planRepository, mediaRepository, clock, isMetered)

    override val whatsNext: WhatsNext =
        WhatsNext(planRepository, scheduleRepository, positionRepository, clock) { RoomPlaces.bundled.measuredWalks }
}
