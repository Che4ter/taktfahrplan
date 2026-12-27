package app.taktfahrplan

import android.content.Context
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.feature.widget.NextUpWidgets
import app.taktfahrplan.feature.widget.WidgetLinks
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock

/** The widgets with their links into the app. */
internal fun widgetsOf(
    context: Context,
    data: DataContainer,
    notifications: NotificationsContainer,
    clock: Clock,
    scope: CoroutineScope,
) = NextUpWidgets(
    context = context,
    whatsNext = data.whatsNext,
    settingsRepository = data.settingsRepository,
    remindersWorkedOut = notifications.remindersWorkedOut,
    clock = clock,
    scope = scope,
    links = WidgetLinks(
        event = { eventIntent(context, it) },
        plan = { planIntent(context) },
        now = { nowIntent(context) },
        schedule = { scheduleIntent(context) },
    ),
)
