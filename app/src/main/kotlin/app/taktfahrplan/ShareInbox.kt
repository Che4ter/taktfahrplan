package app.taktfahrplan

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.taktfahrplan.core.data.parseSharedSessions
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.feature.plan.importing.ImportFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds what another app shared until the navigation has opened it. The activity can be created anew in between, for
 * example if the phone was turned while the other app was open.
 */
internal class ShareInbox : ViewModel() {
    var shared: SharedSessions? by mutableStateOf(null)
        private set

    private var reading: Job? = null

    fun receive(text: String) {
        reading?.cancel()
        shared = parseSharedSessions(text)
    }

    /** A file takes a moment, and reading it goes on while the activity is created anew. */
    fun receive(file: suspend () -> ImportFile) {
        reading?.cancel()
        reading = viewModelScope.launch {
            shared = when (val read = file()) {
                is ImportFile.Text -> withContext(Dispatchers.Default) { parseSharedSessions(read.text) }
                ImportFile.TooLarge -> SharedSessions.TooLong
                ImportFile.Unreadable -> SharedSessions.None
            }
        }
    }

    fun onOpened() {
        shared = null
    }
}

/** The JSON file that this intent shares, or `null` if it shares none. */
internal fun Intent.sharedFile(): Uri? {
    if (action != Intent.ACTION_SEND || type != "application/json") return null
    return try {
        getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } catch (_: RuntimeException) {
        // As with the text, another app wrote it.
        null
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
