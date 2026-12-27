package app.taktfahrplan

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.model.mapTarget
import app.taktfahrplan.core.ui.showWay
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import app.taktfahrplan.core.ui.R as UiR

private const val EXTRA_TARGET = "app.taktfahrplan.target"
private const val EXTRA_START = "app.taktfahrplan.start"

/** Better a way without its start than one that comes late. */
private val placeLimit = 1.seconds

/** Shows the [way] in whatever app can do that. */
internal fun wayIntent(context: Context, way: Way): Intent = Intent(context, WayActivity::class.java)
    .putExtra(EXTRA_TARGET, way.target)
    .putExtra(EXTRA_START, way.start.toEpochMilliseconds())

private fun Intent.way(): Way? {
    val target = getStringExtra(EXTRA_TARGET) ?: return null
    return if (hasExtra(EXTRA_START)) Way(target, Instant.fromEpochMilliseconds(getLongExtra(EXTRA_START, 0))) else null
}

/**
 * Hands a way on to the app that shows it, and is never seen itself. A notification cannot do that alone, because nobody
 * knows before the tap whether that app is there and where the visitor is.
 */
class WayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val way = intent.way()
        if (way == null) {
            finish()
            return
        }
        lifecycleScope.launch {
            val from = withTimeoutOrNull(placeLimit) { chosenPlace() }
                // Whoever asks for the way to the room they chose is no longer there.
                ?.takeIf { it != way.target }
            if (!showWay(way, from)) Toast.makeText(this@WayActivity, UiR.string.no_app_for_link, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    /** Only a room that the visitor chose. Congress Navi knows better than this app what it has measured itself. */
    private suspend fun chosenPlace(): String? {
        val container = (application as AppContainerOwner).container
        return container.data.whatsNext.outlook.first().chosenRoomAt(container.clock.now())?.mapTarget
    }
}
