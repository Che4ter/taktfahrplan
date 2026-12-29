package app.taktfahrplan.core.update

import app.taktfahrplan.core.model.LocalizedText
import kotlinx.serialization.SerialName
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
    /** Whether it is only for those who want to try what is not finished. */
    val isTest: Boolean
        get() = TEST_MARK in versionName

    fun isUpdateFor(installedVersionCode: Long, sdk: Int): Boolean = versionCode > installedVersionCode && minSdk <= sdk
}

private const val MAX_APK_SIZE = 200L * 1024 * 1024
private const val MAX_NOTES_LENGTH = 2_000

private const val TEST_MARK = "-beta."

/** Such as `0.5.0` or `0.5.0-beta.1`. The version name becomes part of an address, so nothing else may be in it. */
private val versionNamePattern = Regex("""[0-9]{1,3}(\.[0-9]{1,3}){1,3}(-beta\.[0-9]{1,2})?""")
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

@Serializable
private data class ListedReleaseDto(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

/**
 * Reads the list of releases from the API of GitHub. Returns the name of the highest test version, or an empty one if
 * there is none, and `null` if [text] is no such list.
 */
internal fun parseNewestTest(text: String): String? {
    val releases = try {
        json.decodeFromString<List<ListedReleaseDto>>(text)
    } catch (_: SerializationException) {
        return null
    }
    return releases
        .filter { it.prerelease && !it.draft }
        .map { it.tag.removePrefix("v") }
        .filter { versionNamePattern.matches(it) && TEST_MARK in it }
        .maxWithOrNull(byVersion)
        .orEmpty()
}

/** Only for test versions, because a finished one has no last number. */
private val byVersion = Comparator<String> { a, b ->
    val (left, right) = listOf(a, b).map { name -> name.replace(TEST_MARK, ".").split('.').map(String::toInt) }
    left.zip(right).firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) } ?: 0
}

private fun String.toNotes(): String = trim().take(MAX_NOTES_LENGTH)
