package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How far the first schedule of this device is, or `null` as soon as there is one. Later updates do not show here. */
public fun ScheduleRepository.firstLoad(): Flow<SyncState?> =
    syncState.map { sync -> sync.takeIf { it.lastSuccess == null } }.distinctUntilChanged()
