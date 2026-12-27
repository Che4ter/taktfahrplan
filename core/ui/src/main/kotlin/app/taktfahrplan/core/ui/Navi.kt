package app.taktfahrplan.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import app.taktfahrplan.core.model.Way

private const val NAVI = "app.congressnavi"

/** Where Congress Navi can be downloaded. */
public const val NAVI_DOWNLOAD: String = "https://github.com/Che4ter/congress-navi/releases/latest"

/**
 * Shows the [way] in Congress Navi, from the target [from] if there is one, or the place in a browser without that app.
 * Returns whether anything could show it.
 */
public fun Context.showWay(way: Way, from: String?): Boolean =
    open(Intent(Intent.ACTION_VIEW, way.naviLink(from).toUri()).setPackage(NAVI)) ||
        open(Intent(Intent.ACTION_VIEW, way.webLink.toUri()))

// The other app stays open without this one, which has nothing to do with the way any more.
private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** Opens [url] in the browser, even if this or another app takes such links. Returns whether there is a browser. */
public fun Context.openInBrowser(url: String): Boolean {
    // The selector decides which app it is, and an address without a host fits browsers only.
    val anyPage = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
    return open(Intent(Intent.ACTION_VIEW, url.toUri()).apply { selector = anyPage })
}

/** Whether Congress Navi is installed. */
public fun Context.hasNavi(): Boolean = packageManager.getLaunchIntentForPackage(NAVI) != null

/** Opens Congress Navi, the other app that shows ways. Returns whether it is there. */
public fun Context.openNavi(): Boolean {
    val intent = packageManager.getLaunchIntentForPackage(NAVI) ?: return false
    return open(intent)
}
