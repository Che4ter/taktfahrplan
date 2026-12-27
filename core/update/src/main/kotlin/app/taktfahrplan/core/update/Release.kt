package app.taktfahrplan.core.update

import app.taktfahrplan.core.model.LocalizedText
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A published version, as `latest.json` describes it. */
internal data class Release(
    val versionCode: Int,
    val versionName: String,
    val minSdk: Int,
    val size: Long,
    /** In lower case hex. */
    val sha256: String,
    val notes: LocalizedText,
) {
    fun isUpdateFor(installedVersionCode: Long, sdk: Int): Boolean = versionCode > installedVersionCode && minSdk <= sdk
}

private const val MAX_APK_SIZE = 200L * 1024 * 1024
private const val MAX_NOTES_LENGTH = 2_000

/** The version name becomes part of an address, so nothing else may be in it. */
private val versionNamePattern = Regex("""[0-9]{1,3}(\.[0-9]{1,3}){1,3}""")
private val sha256Pattern = Regex("[0-9a-f]{64}")

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class ReleaseDto(
    val versionCode: Int,
    val versionName: String,
    val minSdk: Int,
    val size: Long,
    val sha256: String,
    val notes: NotesDto = NotesDto(),
)

@Serializable
private data class NotesDto(val de: String? = null, val en: String? = null)

/** Reads `latest.json`, or returns `null` for everything that is not a complete and sensible one. */
internal fun parseRelease(text: String): Release? {
    val dto = try {
        json.decodeFromString<ReleaseDto>(text)
    } catch (_: SerializationException) {
        return null
    }
    val isSensible = dto.versionCode > 0 &&
        versionNamePattern.matches(dto.versionName) &&
        dto.minSdk > 0 &&
        dto.size in 1..MAX_APK_SIZE &&
        sha256Pattern.matches(dto.sha256)
    if (!isSensible) return null
    return Release(
        versionCode = dto.versionCode,
        versionName = dto.versionName,
        minSdk = dto.minSdk,
        size = dto.size,
        sha256 = dto.sha256,
        notes = LocalizedText(de = dto.notes.de?.toNotes(), en = dto.notes.en?.toNotes()),
    )
}

private fun String.toNotes(): String = trim().take(MAX_NOTES_LENGTH)
