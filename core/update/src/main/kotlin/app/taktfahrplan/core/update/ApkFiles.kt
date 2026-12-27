package app.taktfahrplan.core.update

import java.io.File
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okio.IOException

/** The downloaded APKs in [folder], which holds nothing else. */
internal class ApkFiles(private val folder: File, private val io: CoroutineDispatcher) {
    /** The complete APK of [release] from an earlier try, if it is still what was announced. */
    suspend fun find(release: Release): File? = withContext(io) {
        val file = fileOf(release)
        val isAnnounced = try {
            file.length() == release.size && file.sha256() == release.sha256
        } catch (_: IOException) {
            false
        }
        file.takeIf { isAnnounced }
    }

    /** Lets [write] fill a file that becomes the APK of [release] only if there is no failure. */
    suspend fun save(release: Release, write: suspend (File) -> UpdateFailure?): SaveResult {
        val file = fileOf(release)
        val part = folder.resolve("${file.name}.part")
        withContext(io) { folder.mkdirs() }
        val failure = write(part)
        return when {
            failure != null -> SaveResult.Failed(failure)
            withContext(io) { part.renameTo(file) } -> SaveResult.Saved(file)
            else -> SaveResult.Failed(UpdateFailure.Storage)
        }
    }

    /** Deletes everything except the complete APK of [release]. */
    suspend fun keepOnly(release: Release?): Unit = withContext(io) {
        val kept = release?.let(::fileOf)
        folder.listFiles().orEmpty().filter { it != kept }.forEach(File::delete)
    }

    private fun fileOf(release: Release) = folder.resolve("${release.versionCode}.apk")

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(inputStream(), digest).use { it.copyTo(OutputStream.nullOutputStream()) }
        return digest.digest().toHexString()
    }
}

internal sealed interface SaveResult {
    data class Saved(val apk: File) : SaveResult

    data class Failed(val reason: UpdateFailure) : SaveResult
}
