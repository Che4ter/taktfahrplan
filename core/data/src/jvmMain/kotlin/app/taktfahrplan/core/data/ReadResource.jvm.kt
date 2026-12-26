package app.taktfahrplan.core.data

internal actual fun readResource(path: String): String =
    checkNotNull(RoomPlaces::class.java.classLoader?.getResource(path)) { "$path is missing" }.readText()
