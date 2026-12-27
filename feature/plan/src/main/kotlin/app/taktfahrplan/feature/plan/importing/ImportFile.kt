package app.taktfahrplan.feature.plan.importing

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Room for the longest text the parser takes, in any script. */
internal const val MAX_IMPORT_BYTES: Int = 3_000_000

/** What became of reading a file to import from. */
public sealed interface ImportFile {
    public data class Text(val text: String) : ImportFile

    public data object TooLarge : ImportFile

    /** It is not text, or nobody could or may read it. */
    public data object Unreadable : ImportFile
}

/**
 * Reads what another app serves at [uri], as UTF-8. Never more than [MAX_IMPORT_BYTES], whatever size the provider
 * states.
 */
public suspend fun Context.readImportFile(uri: Uri): ImportFile = withContext(Dispatchers.IO) {
    if (!isFromAnotherApp(uri)) return@withContext ImportFile.Unreadable
    try {
        val bytes = contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_IMPORT_BYTES + 1) }
        when {
            bytes == null -> ImportFile.Unreadable
            bytes.size > MAX_IMPORT_BYTES -> ImportFile.TooLarge
            // A new decoder reports what is not UTF-8 instead of replacing it.
            else -> ImportFile.Text(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF"))
        }
    } catch (_: IOException) {
        ImportFile.Unreadable
    } catch (_: RuntimeException) {
        // A provider of another app can throw anything through to here.
        ImportFile.Unreadable
    }
}

/** A file path or one of our own providers would give away what only this app may read. */
private fun Context.isFromAnotherApp(uri: Uri): Boolean {
    // The part before the at sign names a user of the device, and the system takes it off.
    val authority = uri.authority?.substringAfterLast('@') ?: return false
    return uri.scheme == "content" && packageManager.resolveContentProvider(authority, 0)?.packageName != packageName
}
