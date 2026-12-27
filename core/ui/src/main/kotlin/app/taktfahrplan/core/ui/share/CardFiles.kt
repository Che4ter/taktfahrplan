package app.taktfahrplan.core.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.IOException
import java.util.UUID
import kotlin.time.Duration.Companion.days

/** An app that got a picture may read it only when its user sends it. */
private val keptFor = 1.days

/** The pictures that were shared lately. Each has a file of its own, so that a later one does not replace it elsewhere. */
internal class CardFiles(private val context: Context) {
    /** Stores [card] and deletes what is old. Returns its address, or `null` if the device has no room for it. */
    fun add(card: Bitmap, now: Long = System.currentTimeMillis()): Uri? {
        val folder = context.cacheDir.resolve("share")
        folder.mkdirs()
        folder.listFiles().orEmpty().filter { now - it.lastModified() > keptFor.inWholeMilliseconds }.forEach { it.delete() }
        val file = folder.resolve("${UUID.randomUUID()}.png")
        return try {
            file.outputStream().use { if (!card.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() }
            FileProvider.getUriForFile(context, "${context.packageName}.share", file, "40C3.png")
        } catch (_: IOException) {
            file.delete()
            null
        }
    }
}
