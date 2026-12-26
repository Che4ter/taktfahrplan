package app.taktfahrplan.core.data

/** Reads a text file of this module from the class path. */
internal expect fun readResource(path: String): String
