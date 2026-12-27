package app.taktfahrplan.feature.settings

import android.content.res.AssetManager
import org.json.JSONArray

/** One license, the [libraries] in the app that are under it and its [text] in paragraphs. */
data class License(val name: String, val libraries: List<String>, val text: List<String>)

/** Reads what the build wrote about the libraries in this very APK. */
fun AssetManager.licenses(): List<License> = parseLicenses(open("licenses.json").reader().use { it.readText() })

internal fun parseLicenses(json: String): List<License> {
    val licenses = JSONArray(json)
    return List(licenses.length()) {
        val license = licenses.getJSONObject(it)
        License(
            name = license.getString("name"),
            libraries = license.getJSONArray("libraries").strings(),
            text = license.getJSONArray("text").strings(),
        )
    }
}

private fun JSONArray.strings(): List<String> = List(length(), ::getString)
