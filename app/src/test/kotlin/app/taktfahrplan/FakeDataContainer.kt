package app.taktfahrplan

import app.taktfahrplan.core.data.BackgroundSync
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.MediaSync
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeRecordingNews
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** The data layer in memory. */
class FakeDataContainer(
    override val scheduleRepository: FakeScheduleRepository = FakeScheduleRepository(),
    clock: FakeClock = FakeClock(),
) : DataContainer {
    override val planRepository = FakePlanRepository(scheduleRepository)
    override val settingsRepository = FakeSettingsRepository()
    override val positionRepository = FakePositionRepository()
    override val mediaRepository = FakeMediaRepository(clock = clock)
    override val planNews = FakePlanNewsRepository()
    override val recordingNews = FakeRecordingNews()
    override val scheduleSync = ScheduleSync(scheduleRepository, CoroutineScope(Dispatchers.Unconfined), clock)
    override val mediaSync = MediaSync(
        mediaRepository, scheduleRepository, CoroutineScope(Dispatchers.Unconfined), clock, mapping = Dispatchers.Unconfined,
    )
    override val backgroundSync = BackgroundSync(scheduleSync, scheduleRepository, planRepository, mediaRepository, clock)
    override val whatsNext = WhatsNext(
        planRepository, scheduleRepository, positionRepository, clock, Dispatchers.Unconfined,
    ) { MeasuredWalks(emptyMap()) }
}
