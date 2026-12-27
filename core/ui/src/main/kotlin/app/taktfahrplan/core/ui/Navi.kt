package app.taktfahrplan.core.ui

import android.content.ActivityNotFoundException
import android.content.Context

private const val NAVI = "app.congressnavi"

/** Opens Congress Navi, the other app that shows ways. Returns whether it is there. */
public fun Context.openNavi(): Boolean {
    val intent = packageManager.getLaunchIntentForPackage(NAVI) ?: return false
    return try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
