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

    /** Takes the text out of [intent] if it brings one. */
    fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        shared = parseSharedSessions(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
    }

    fun onOpened() {
        shared = null
    }
}

/** Whether an activity with this [savedState] is what the intent asked for, and not an earlier one that is back. */
internal fun Intent.isNewFor(savedState: Bundle?): Boolean =
    savedState == null && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
