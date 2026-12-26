package app.taktfahrplan.core.data.db

import java.io.File

internal actual fun deleteFile(path: String) {
    File(path).delete()
}
