package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PlanState
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.model.PickState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** When to ask the visitor to allow notifications. That is once, as soon as there is something to remind of. */
public class PermissionRequest internal constructor(
    planRepository: PlanRepository,
    settingsRepository: SettingsRepository,
    private val memory: StoredReminderMemory,
    private val access: NotificationAccess,
) {
    /** Whether to ask now. */
    public val due: Flow<Boolean> = combine(
        planRepository.planState,
        settingsRepository.settings,
        memory.permissionAsked,
    ) { state, settings, asked ->
        val going = state is PlanState.Readable && state.plan.picks.values.any { it.state == PickState.Going }
        going && settings.reminders && !asked && !access.current().allowed
    }.distinctUntilChanged()

    /** Remembers that the visitor was asked, whatever the answer. */
    public suspend fun onAsked(): Unit = memory.rememberPermissionAsked()
}
