package app.taktfahrplan

import app.taktfahrplan.core.data.DataContainer
import kotlin.time.Clock

/**
 * Wires the app by hand and holds what lives as long as its process, such as the containers of the data layer.
 * Only the navigation entries read it and pass on to each screen what that screen needs.
 */
class AppContainer(val data: DataContainer, val clock: Clock = Clock.System)

/** The application, as seen by what the system creates itself, such as activities. */
interface AppContainerOwner {
    val container: AppContainer
}
