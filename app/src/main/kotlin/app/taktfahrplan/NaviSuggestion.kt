package app.taktfahrplan

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.ui.NAVI_DOWNLOAD
import app.taktfahrplan.core.ui.hasNavi
import app.taktfahrplan.core.ui.openInBrowser
import kotlinx.coroutines.launch

/**
 * Returns what shows a way. Without Congress Navi it suggests that app before the first way, and never again. A reminder
 * does not ask, because then it is time to leave.
 */
@Composable
internal fun rememberShowWay(settings: SettingsRepository): (Way) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf<Way?>(null) }

    fun show(way: Way) = context.startActivity(wayIntent(context, way))

    waiting?.let { way ->
        fun answer(action: () -> Unit) {
            waiting = null
            scope.launch { settings.endNaviSuggestion() }
            action()
        }
        NaviSuggestionDialog(
            onDownload = { answer { if (!context.openInBrowser(NAVI_DOWNLOAD)) show(way) } },
            onDecline = { answer { show(way) } },
            onDismiss = { waiting = null },
        )
    }
    return { way -> if (settings.knownSettings.naviSuggested || context.hasNavi()) show(way) else waiting = way }
}

private suspend fun SettingsRepository.endNaviSuggestion() {
    try {
        update { it.copy(naviSuggested = true) }
    } catch (_: StorageException) {
        // It comes again next time, which does no harm.
    }
}

@Composable
internal fun NaviSuggestionDialog(onDownload: () -> Unit, onDecline: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDownload) { Text(stringResource(R.string.navi_download)) } },
        dismissButton = { TextButton(onDecline) { Text(stringResource(R.string.navi_decline)) } },
        title = { Text(stringResource(R.string.navi_title)) },
        text = { Text(stringResource(R.string.navi_reason)) },
    )
}
