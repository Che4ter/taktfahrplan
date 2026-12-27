package app.taktfahrplan.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import app.taktfahrplan.core.model.Way

private const val NAVI = "app.congressnavi"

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

/** Opens Congress Navi, the other app that shows ways. Returns whether it is there. */
public fun Context.openNavi(): Boolean {
    val intent = packageManager.getLaunchIntentForPackage(NAVI) ?: return false
    return open(intent)
}
