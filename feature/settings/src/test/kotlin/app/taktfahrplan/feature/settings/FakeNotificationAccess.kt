package app.taktfahrplan.feature.settings

import app.taktfahrplan.core.notifications.NotificationAccess
import app.taktfahrplan.core.notifications.NotificationPage
import app.taktfahrplan.core.notifications.NotificationState

/** Stands in for the system, which allows everything at first. */
internal class FakeNotificationAccess(var state: NotificationState = NotificationState(allowed = true, liveUpdates = true)) :
    NotificationAccess {
    val opened = mutableListOf<NotificationPage>()

    override fun current() = state

    override fun open(page: NotificationPage) {
        opened += page
    }
}
