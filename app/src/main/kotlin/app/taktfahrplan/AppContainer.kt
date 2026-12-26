package app.taktfahrplan

import app.taktfahrplan.core.data.DataContainer

/**
 * Wires the app by hand and holds what lives as long as its process, such as the containers of the data layer.
 * Only the navigation entries read it and pass on to each screen what that screen needs.
 */
class AppContainer(val data: DataContainer)
