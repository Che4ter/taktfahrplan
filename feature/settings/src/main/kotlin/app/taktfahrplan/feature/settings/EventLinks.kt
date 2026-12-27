package app.taktfahrplan.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ResolveInfoFlags
import android.net.Uri
import android.provider.Settings
import androidx.core.net.toUri

/** The Fahrplan app. The CCC confirms it for links to its events, so Android opens them there unless told otherwise. */
private const val FAHRPLAN_APP = "info.metadude.android.congress.schedule"

/** Any address of an event will do, because the system decides by its form. */
private const val EVENT_LINK = "https://events.ccc.de/congress/2026/hub/event/any/"

/** What opens a link to an event in the hub. */
enum class LinkOpener { ThisApp, FahrplanApp, Other }

/** Which app gets the links to events. Only the visitor can change that, in the settings of the system. */
interface EventLinks {
    fun current(): LinkOpener

    /** Opens the page where the links are taken from the Fahrplan app if [of] is that one, or given to this app. */
    fun openSettings(of: LinkOpener)
}

/** Android lets a visitor choose this app only after the links of the Fahrplan app are turned off. */
class SystemEventLinks(private val context: Context) : EventLinks {
    override fun current(): LinkOpener {
        val link = Intent(Intent.ACTION_VIEW, EVENT_LINK.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val flags = ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
        return when (context.packageManager.resolveActivity(link, flags)?.activityInfo?.packageName) {
            context.packageName -> LinkOpener.ThisApp
            FAHRPLAN_APP -> LinkOpener.FahrplanApp
            else -> LinkOpener.Other
        }
    }

    override fun openSettings(of: LinkOpener) {
        val app = Uri.fromParts("package", if (of == LinkOpener.FahrplanApp) FAHRPLAN_APP else context.packageName, null)
        // Not every device has the page for links, but the one about the app leads there.
        for (page in listOf(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) {
            try {
                context.startActivity(Intent(page, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                continue
            }
        }
    }
}
