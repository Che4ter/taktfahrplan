package app.taktfahrplan.core.testing

internal actual fun readFixture(path: String): String =
    checkNotNull(object {}.javaClass.classLoader?.getResource(path)) { "$path is missing" }.readText()
