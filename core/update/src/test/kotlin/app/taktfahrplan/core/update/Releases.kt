package app.taktfahrplan.core.update

import java.security.MessageDigest

/** What the fake server delivers as an APK. Nothing in these tests parses it. */
internal val apkBytes = ByteArray(300_000) { (it * 31).toByte() }

internal fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

/** A valid `latest.json`, as text so that single fields can be anything. */
internal fun manifest(
    versionCode: String = "6",
    versionName: String = "0.0.6",
    minSdk: String = "34",
    size: String = "${apkBytes.size}",
    sha256: String = sha256(apkBytes),
    notes: String = """{ "de": "Schneller", "en": "Faster" }""",
) = """
    { "versionCode": $versionCode, "versionName": "$versionName", "minSdk": $minSdk, "size": $size,
      "sha256": "$sha256", "notes": $notes, "added": "later" }
""".trimIndent()

internal fun release(versionCode: String = "6", versionName: String = "0.0.6", minSdk: String = "34"): Release =
    checkNotNull(parseRelease(manifest(versionCode, versionName, minSdk)))

/** The answer of the API with one finished version, a draft, something else and these [tests]. */
internal fun releaseList(vararg tests: String): String = (
    listOf(
        """{ "tag_name": "v0.4.0", "draft": false, "prerelease": false, "assets": [] }""",
        """{ "tag_name": "v9.0.0-beta.1", "draft": true, "prerelease": true }""",
        """{ "tag_name": "nightly/../../x-beta.1", "draft": false, "prerelease": true }""",
        """{ "tag_name": "v8.0.0-beta.1", "draft": false, "prerelease": false }""",
    ) + tests.map { """{ "tag_name": "$it", "draft": false, "prerelease": true }""" }
).joinToString(prefix = "[", postfix = "]")
