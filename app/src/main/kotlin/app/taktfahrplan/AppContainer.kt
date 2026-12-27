package app.taktfahrplan

import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.PlanImport
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.notifications.NotificationsContainer
import app.taktfahrplan.core.notifications.NotificationsOwner

/**
 * Wires the app by hand and holds what lives as long as its process, such as the containers of the data layer.
 * Only the navigation entries read it and pass on to each screen what that screen needs.
 */
class AppContainer(
    val data: DataContainer,
    val clock: ScreenClock,
    val notifications: NotificationsContainer,
    val updates: Updates = NoUpdates,
) {
    /** Here, because one screen imports and another one offers to undo it. */
    val planImport: PlanImport by lazy { PlanImport(data.planRepository) }
}

/** The application, as seen by what the system creates itself, such as activities and receivers. */
interface AppContainerOwner : NotificationsOwner {
    val container: AppContainer

    override val notifications: NotificationsContainer
        get() = container.notifications
}
