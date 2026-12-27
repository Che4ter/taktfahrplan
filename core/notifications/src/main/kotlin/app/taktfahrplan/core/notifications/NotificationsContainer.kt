package app.taktfahrplan.core.notifications

import android.content.Context
import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.Way
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration

/** Everything about notifications. The app holds one instance, because two would show and cancel against each other. */
public class NotificationsContainer internal constructor(
    context: Context,
    data: DataContainer,
    store: DataStore<Preferences>,
    private val scope: CoroutineScope,
    clock: Clock,
    openEvent: (SessionId) -> Intent,
    showWay: (Way) -> Intent,
    openPlan: () -> Intent,
    requestSync: (currentFor: Duration) -> Unit = {},
    random: Random = Random,
) {
    private val memory = StoredReminderMemory(store, random)
    private val systemAccess = SystemNotificationAccess(context)

    private val leaveReminders = LeaveReminders(
        planRepository = data.planRepository,
        whatsNext = data.whatsNext,
        scheduleRepository = data.scheduleRepository,
        scheduleSync = data.scheduleSync,
        settingsRepository = data.settingsRepository,
        alarms = SystemReminderAlarms(context),
        notifications = SystemReminderNotifications(context, systemAccess::canPromote, openEvent, showWay),
        memory = memory,
        clock = clock,
        scope = scope,
        onShown = ::onReminded,
        requestSync = requestSync,
        refreshPosition = data.positionRepository::refresh,
    )

    public val reminders: ReminderScheduler
        get() = leaveReminders

    public val access: NotificationAccess
        get() = systemAccess

    public val permissionRequest: PermissionRequest =
        PermissionRequest(data.planRepository, data.settingsRepository, memory, systemAccess)

    public val news: PlanNewsNotifications =
        PlanNewsNotifications(context, data.planNews, data.recordingNews, data.mediaRepository, leaveReminders, openPlan)

    private val _remindersWorkedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Each time that the reminders were, also when one of their alarms has woken the app. */
    public val remindersWorkedOut: Flow<Unit> = _remindersWorkedOut.asSharedFlow()

    /** Keeps the notifications up to date as long as the process lives. */
    public fun start() {
        leaveReminders.start()
        news.start(scope)
    }

    private fun onReminded(ids: Set<SessionId>) {
        news.onReminded(ids)
        _remindersWorkedOut.tryEmit(Unit)
    }

    internal fun launch(work: suspend LeaveReminders.() -> Unit): Job = scope.launch { leaveReminders.work() }
}

/**
 * The notifications of the app that [context] belongs to.
 *
 * @param scope has to live as long as the process
 * @param openEvent an explicit intent for the screen of a session
 * @param showWay one for an activity that shows a way
 * @param requestSync has the system load a schedule that is older than `currentFor` as soon as there is a network, also
 *   without this process, and then call [ReminderScheduler.reschedule]
 * @param openPlan one for the plan
 */
public fun NotificationsContainer(
    context: Context,
    data: DataContainer,
    scope: CoroutineScope,
    clock: Clock = Clock.System,
    openEvent: (SessionId) -> Intent,
    showWay: (Way) -> Intent,
    requestSync: (currentFor: Duration) -> Unit = {},
    openPlan: () -> Intent,
): NotificationsContainer {
    val app = context.applicationContext
    return NotificationsContainer(app, data, reminderStore(app, scope + Dispatchers.IO), scope, clock, openEvent, showWay, openPlan, requestSync)
}

internal fun reminderStore(context: Context, scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
    ) { context.filesDir.resolve("reminders.preferences_pb") }

/** The application, as seen by the receivers, which the system creates itself. */
public interface NotificationsOwner {
    public val notifications: NotificationsContainer
}
