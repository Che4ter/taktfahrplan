package app.taktfahrplan

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.taktfahrplan.core.data.parseSharedSessions
import app.taktfahrplan.core.model.SharedSessions

/**
 * Holds what another app shared until the navigation has opened it. The activity can be created anew in between, for
 * example if the phone was turned while the other app was open.
 */
internal class ShareInbox : ViewModel() {
    var shared: SharedSessions? by mutableStateOf(null)
        private set

    fun receive(text: String) {
        shared = parseSharedSessions(text)
    }

    fun onOpened() {
        shared = null
    }
}

/** The text that this intent shares, empty if there is none that can be read, or `null` if it shares nothing. */
internal fun Intent.sharedText(): String? {
    if (action != Intent.ACTION_SEND) return null
    return try {
        getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
    } catch (_: RuntimeException) {
        // Another app wrote it, and what a value that cannot be read throws depends on its type.
        ""
    }
}

/** Whether an activity with this [savedState] is what the intent asked for, and not an earlier one that is back. */
internal fun Intent.isNewFor(savedState: Bundle?): Boolean =
    savedState == null && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

/** The same intent without extras and clip data, which both can hold the shared text. */
internal fun Intent.withoutContent(): Intent = Intent(this).replaceExtras(null as Bundle?).apply { clipData = null }
